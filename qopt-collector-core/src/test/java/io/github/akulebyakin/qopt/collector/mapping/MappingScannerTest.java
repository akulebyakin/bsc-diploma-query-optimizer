package io.github.akulebyakin.qopt.collector.mapping;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import io.github.akulebyakin.qopt.collector.CollectorConfig;
import io.github.akulebyakin.qopt.collector.MappingScanner;
import io.github.akulebyakin.qopt.protocol.MappingReport;
import io.github.akulebyakin.qopt.protocol.MappingReport.AssociationKind;
import io.github.akulebyakin.qopt.protocol.MappingReport.AssociationMapping;
import io.github.akulebyakin.qopt.protocol.MappingReport.EntityMapping;
import io.github.akulebyakin.qopt.protocol.MappingReport.Fetch;
import io.github.akulebyakin.qopt.protocol.MappingReport.IdGeneration;
import jakarta.persistence.EntityManagerFactory;
import org.hibernate.cfg.Configuration;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** ADR 0064: the scanner on a real Hibernate session factory over H2. */
class MappingScannerTest {

    private static EntityManagerFactory emf;
    private static MappingReport report;

    @BeforeAll
    static void boot() {
        Configuration configuration = new Configuration()
                .setProperty("hibernate.connection.url", "jdbc:h2:mem:mapping;DB_CLOSE_DELAY=-1")
                .setProperty("hibernate.hbm2ddl.auto", "create-drop")
                .setProperty("hibernate.jdbc.batch_size", "20")
                .setProperty("hibernate.order_inserts", "true")
                .setProperty("hibernate.connection.password", "secret-not-reported");
        for (Class<?> type : Model.ALL) {
            configuration.addAnnotatedClass(type);
        }
        emf = configuration.buildSessionFactory();
        report = MappingScanner.scan(List.of(emf), "petclinic", true).orElseThrow();
    }

    @AfterAll
    static void close() {
        emf.close();
    }

    private static Map<String, EntityMapping> entities() {
        return report.entities().stream().collect(Collectors.toMap(e -> simple(e.name()), Function.identity()));
    }

    /** Entity names of nested classes are {@code Model$Owner}. */
    private static String simple(String entityName) {
        return entityName.substring(entityName.indexOf('$') + 1);
    }

    private static AssociationMapping association(String entity, String attribute) {
        return report.associations().stream()
                .filter(a -> simple(a.entity()).equals(entity) && a.attribute().equals(attribute))
                .findFirst().orElseThrow();
    }

    @Test
    void reportsOnlyTheAllowedSettings() {
        assertThat(report.settings()).containsEntry("hibernate.jdbc.batch_size", "20")
                .containsEntry("hibernate.order_inserts", "true");
        assertThat(report.settings().keySet()).isSubsetOf(MappingReport.SETTINGS);
        assertThat(report.settings().values()).doesNotContain("secret-not-reported");
        assertThat(report.appName()).isEqualTo("petclinic");
        assertThat(report.openInView()).isTrue();
        assertThat(report.ormVersion()).startsWith("Hibernate 6.");
    }

    @Test
    void readsTablesAndIdGenerators() {
        Map<String, EntityMapping> entities = entities();
        assertThat(entities.get("Owner").table()).isEqualTo("owners");
        assertThat(entities.get("Owner").idGeneration()).isEqualTo(IdGeneration.IDENTITY);
        assertThat(entities.get("Visit").idGeneration()).isEqualTo(IdGeneration.SEQUENCE);
        assertThat(entities.get("Visit").sequence()).isEqualTo("visit_seq");
        assertThat(entities.get("Visit").allocationSize()).isEqualTo(1);
        assertThat(entities.get("Vet").idGeneration()).isEqualTo(IdGeneration.SEQUENCE);
        assertThat(entities.get("Vet").allocationSize()).isEqualTo(50);
        assertThat(entities.get("Vet").sequence()).isEqualToIgnoringCase("vets_seq");
        assertThat(entities.get("PetType").idGeneration()).isEqualTo(IdGeneration.ASSIGNED);
    }

    @Test
    void readsEffectiveFetchOfAssociations() {
        assertThat(association("Owner", "pets")).satisfies(a -> {
            assertThat(a.kind()).isEqualTo(AssociationKind.ONE_TO_MANY);
            assertThat(a.fetch()).isEqualTo(Fetch.EAGER);
            assertThat(a.targetTable()).isEqualTo("pets");
            assertThat(a.joinTable()).isNull();
        });
        assertThat(association("Pet", "owner").fetch()).isEqualTo(Fetch.EAGER); // JPA default of @ManyToOne
        assertThat(association("Pet", "type").fetch()).isEqualTo(Fetch.LAZY);
        assertThat(association("Pet", "visits").batchSize()).isEqualTo(10);
        assertThat(association("Pet", "tags").kind()).isEqualTo(AssociationKind.ELEMENT_COLLECTION);
        assertThat(association("Pet", "tags").targetTable()).isEqualTo("pet_tags");
        assertThat(association("Vet", "specialties")).satisfies(a -> {
            assertThat(a.fetch()).isEqualTo(Fetch.EAGER);
            assertThat(a.targetTable()).isEqualTo("specialties");
            assertThat(a.joinTable()).isEqualTo("vet_specialties");
        });
    }

    /** ADR 0105: what the code asks for, the owning side and the column that a query for the association compares. */
    @Test
    void readsTheOwningSideAndTheKeyColumn() {
        assertThat(association("Owner", "passport")).satisfies(a -> {
            assertThat(a.inverseOneToOne()).isTrue();
            assertThat(a.mappedBy()).isEqualTo("owner");
            assertThat(a.declaredFetch()).isEqualTo(Fetch.LAZY);
            assertThat(a.fetch()).isEqualTo(Fetch.EAGER);
            assertThat(a.keyColumn()).isEqualTo("owner_id");
        });
        assertThat(association("Passport", "owner")).satisfies(a -> {
            assertThat(a.inverseOneToOne()).isFalse();
            assertThat(a.mappedBy()).isNull();
            assertThat(a.fetch()).isEqualTo(Fetch.LAZY);
            assertThat(a.keyColumn()).isEqualTo("id");
        });
        assertThat(association("Pet", "owner").keyColumn()).isEqualTo("id");
        assertThat(association("Owner", "pets").keyColumn()).isEqualTo("owner_id");
        assertThat(association("Owner", "pets").mappedBy()).isEqualTo("owner");
        assertThat(association("Vet", "specialties").keyColumn()).containsIgnoringCase("vet_id");
        assertThat(association("Pet", "tags").keyColumn()).containsIgnoringCase("pet_id");
    }

    /** The platform matches the report with the statements by this name (DEF-66). */
    @Test
    void withoutANameTheReportHasTheNameOfTheStatements() {
        String ofStatements = CollectorConfig.of(URI.create("http://localhost"), "token", null, List.of()).appName();
        for (String name : new String[] {null, "", " "}) {
            assertThat(MappingScanner.scan(List.of(emf), name, true).orElseThrow().appName()).isEqualTo(ofStatements);
        }
    }

    @Test
    void emptyWithoutFactories() {
        assertThat(MappingScanner.scan(List.of(), "app", false)).isEmpty();
    }
}
