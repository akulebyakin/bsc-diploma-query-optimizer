package io.github.akulebyakin.qopt.api.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import io.github.akulebyakin.qopt.api.agent.persistence.AgentKeyEntity;
import io.github.akulebyakin.qopt.api.analysis.persistence.AnalysisRunEntity;
import io.github.akulebyakin.qopt.api.problem.persistence.FullScanEvidenceEntity;
import io.github.akulebyakin.qopt.api.problem.persistence.NPlusOneEvidenceEntity;
import io.github.akulebyakin.qopt.api.problem.persistence.ProblemDetectionEntity;
import io.github.akulebyakin.qopt.api.problem.persistence.ProblemEntity;
import io.github.akulebyakin.qopt.api.problem.persistence.ProblemListView;
import io.github.akulebyakin.qopt.api.endpoint.persistence.EndpointEntity;
import io.github.akulebyakin.qopt.api.project.persistence.ProjectEntity;
import io.github.akulebyakin.qopt.api.role.persistence.RoleEntity;
import io.github.akulebyakin.qopt.api.snapshot.persistence.SnapshotEntity;
import io.github.akulebyakin.qopt.api.suggestion.persistence.BatchWriteRecommendation;
import io.github.akulebyakin.qopt.api.suggestion.persistence.IndexRecommendation;
import io.github.akulebyakin.qopt.api.suggestion.persistence.OrmFixRecommendation;
import io.github.akulebyakin.qopt.api.suggestion.persistence.RecommendationEntity;
import io.github.akulebyakin.qopt.api.suggestion.persistence.RecommendationOverviewView;
import io.github.akulebyakin.qopt.api.suggestion.persistence.RecommendationProblemEntity;
import io.github.akulebyakin.qopt.api.suggestion.persistence.RecommendationStatusEntity;
import io.github.akulebyakin.qopt.api.suggestion.persistence.RewriteRecommendation;
import io.github.akulebyakin.qopt.api.suggestion.persistence.StatusHistoryEntity;
import io.github.akulebyakin.qopt.api.testsupport.AbstractApiIT;
import io.github.akulebyakin.qopt.api.testsupport.ApiDatabase;
import io.github.akulebyakin.qopt.api.testsupport.ProblemFixtures;
import io.github.akulebyakin.qopt.api.testsupport.ProblemFixtures.Project;
import io.github.akulebyakin.qopt.api.user.persistence.UserAccountEntity;
import io.github.akulebyakin.qopt.api.user.persistence.UserAccountMaskedView;
import io.github.akulebyakin.qopt.api.verification.persistence.ScenarioVersionEntity;
import io.github.akulebyakin.qopt.api.verification.persistence.VerificationMeasurementEntity;
import io.github.akulebyakin.qopt.api.verification.persistence.VerificationRunEntity;
import io.github.akulebyakin.qopt.api.verification.persistence.VerificationSummaryView;
import io.github.akulebyakin.qopt.api.verification.persistence.VerificationVerdictEntity;
import io.github.akulebyakin.qopt.commons.reference.RecommendationKind;
import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import jakarta.persistence.metamodel.EntityType;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.orm.jpa.EntityManagerFactoryUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * The entities of architecture section 5 against the migrated schema with the synthetic test data. The context starts
 * only if {@code ddl-auto=validate} accepts every mapped table and view; these tests also read rows of every entity, so
 * that type mappings (enums, {@code char}, JSONB, arrays, inheritance) are exercised, not only declared.
 */
class EntityMappingIT extends AbstractApiIT {

    /** Every entity of architecture section 5, the views included, and the read-only {@code endpoint} of B8. */
    static final Set<Class<?>> ENTITIES = Set.of(ProjectEntity.class, EndpointEntity.class, SnapshotEntity.class,
            UserAccountEntity.class, UserAccountMaskedView.class, ProblemEntity.class, ProblemDetectionEntity.class,
            ProblemListView.class,
            RecommendationEntity.class, IndexRecommendation.class, OrmFixRecommendation.class,
            RewriteRecommendation.class, StatusHistoryEntity.class, RecommendationOverviewView.class,
            VerificationRunEntity.class, VerificationVerdictEntity.class, VerificationSummaryView.class,
            RoleEntity.class, VerificationMeasurementEntity.class, AnalysisRunEntity.class,
            // step B9: evidence of the problem detail, the status row that a decision locks
            NPlusOneEvidenceEntity.class, FullScanEvidenceEntity.class, RecommendationStatusEntity.class,
            // ADR 0034: further problems of an index suggestion
            RecommendationProblemEntity.class,
            // ADR 0042: stored scenario versions (no rows in the test data; written and read by ScenarioApiIT)
            ScenarioVersionEntity.class,
            // ADR 0063: keys of AI agents (no rows in the test data; written and read by AgentMcpIT)
            AgentKeyEntity.class,
            // ADR 0066: batch write suggestions (no rows in the demo data)
            BatchWriteRecommendation.class);

    /**
     * The demo data have one full scan per project, so no index suggestion there addresses a further problem; this
     * project has one, so that {@link RecommendationProblemEntity} has a row whatever the order of the test classes.
     */
    @BeforeAll
    static void linkedProblem() {
        ProblemFixtures fixtures = new ProblemFixtures();
        Project project = fixtures.project("DONE");
        long list = fixtures.fullScanProblem(project, "select o.id from owners o where o.last_name like ?", "owners",
                100010, 3000, 0.4);
        long count = fixtures.fullScanProblem(project, "select count(o.id) from owners o where o.last_name like ?",
                "owners", 100010, 2000, 0.3);
        long suggestion = fixtures.indexSuggestion(project, list, "Add an index on owners.last_name");
        fixtures.jdbc().update("INSERT INTO recommendation_problem (recommendation_id, problem_id, project_id)"
                + " VALUES (?, ?, ?)", suggestion, count, project.id());
    }

    @Autowired
    EntityManagerFactory entityManagerFactory;

    @Autowired
    PlatformTransactionManager transactionManager;

    @Value("${spring.jpa.hibernate.ddl-auto}")
    String ddlAuto;

    @Value("${spring.jpa.open-in-view}")
    boolean openInView;

    @Value("${spring.jpa.properties.hibernate.default_batch_fetch_size}")
    int batchFetchSize;

    @Test
    void hibernateValidatesTheSchemaAndDoesNotChangeIt() {
        assertThat(ddlAuto).isEqualTo("validate");
        assertThat(openInView).isFalse();
        assertThat(batchFetchSize).isEqualTo(50);
    }

    @Test
    void exactlyTheEntitiesOfArchitectureSection5AreMapped() {
        Set<Class<?>> mapped = entityManagerFactory.getMetamodel().getEntities().stream()
                .map(EntityType::getJavaType).collect(Collectors.toSet());
        assertThat(mapped).containsExactlyInAnyOrderElementsOf(ENTITIES);
    }

    @ParameterizedTest
    @ValueSource(classes = {ProjectEntity.class, EndpointEntity.class, SnapshotEntity.class, UserAccountEntity.class,
            UserAccountMaskedView.class, ProblemEntity.class, ProblemDetectionEntity.class, ProblemListView.class,
            IndexRecommendation.class, OrmFixRecommendation.class, RewriteRecommendation.class,
            StatusHistoryEntity.class, RecommendationOverviewView.class, VerificationRunEntity.class,
            VerificationVerdictEntity.class, VerificationSummaryView.class, RoleEntity.class,
            VerificationMeasurementEntity.class, AnalysisRunEntity.class,
            NPlusOneEvidenceEntity.class, FullScanEvidenceEntity.class, RecommendationStatusEntity.class,
            RecommendationProblemEntity.class})
    void everyEntityReadsItsRowsAndEveryGetterWorks(Class<?> entity) {
        int read = inTransaction(em -> {
            List<?> rows = em.createQuery("SELECT e FROM " + entity.getSimpleName() + " e", entity).getResultList();
            for (Object row : rows) {
                callAllGetters(row);
            }
            return rows.size();
        });
        assertThat(read).as("rows of %s in the test data", entity.getSimpleName()).isPositive();
    }

    @Test
    void recommendationKindsUseJoinedInheritance() {
        long recommendations = ApiDatabase.adminJdbc().queryForObject("SELECT count(*) FROM recommendation", Long.class);
        inTransaction(em -> {
            List<RecommendationEntity> all = em.createQuery("SELECT r FROM RecommendationEntity r",
                    RecommendationEntity.class).getResultList();
            assertThat(all).hasSize((int) recommendations);
            for (RecommendationEntity r : all) {
                RecommendationKind expected = switch (r) {
                    case IndexRecommendation i -> RecommendationKind.CREATE_INDEX;
                    case OrmFixRecommendation o -> RecommendationKind.N_PLUS_ONE_FIX;
                    case RewriteRecommendation w -> RecommendationKind.QUERY_REWRITE;
                    default -> throw new AssertionError("unexpected subtype " + r.getClass());
                };
                assertThat(r.getKind()).isEqualTo(expected);
            }
            return null;
        });
    }

    @Test
    void jsonColumnsAreReadAsJavaValues() {
        inTransaction(em -> {
            OrmFixRecommendation fix = em.createQuery("SELECT o FROM OrmFixRecommendation o", OrmFixRecommendation.class)
                    .setMaxResults(1).getSingleResult();
            String json = ApiDatabase.adminJdbc().queryForObject(
                    "SELECT orm_changes::text FROM orm_fix_recommendation WHERE recommendation_id = ?", String.class,
                    fix.getId());
            assertThat(fix.getOrmChanges()).isNotNull();
            fix.getOrmChanges().forEach(change -> assertThat(json).contains(change.type()));
            VerificationRunEntity run = em.createQuery("SELECT v FROM VerificationRunEntity v", VerificationRunEntity.class)
                    .setMaxResults(1).getSingleResult();
            assertThat(run.getEvidence()).isNotNull();
            return null;
        });
    }

    @Test
    void maskedViewHidesNamesAndListsRoles() {
        inTransaction(em -> {
            UserAccountMaskedView admin = em.createQuery("SELECT u FROM UserAccountMaskedView u WHERE u.id = ?1",
                    UserAccountMaskedView.class).setParameter(1, adminId()).getSingleResult();
            assertThat(admin.getFullNameMasked()).isNotEqualTo("Olga Administrator").isNotBlank();
            assertThat(admin.getEmailMasked()).isNotEqualTo("olga.admin@example.org").isNotBlank();
            assertThat(admin.getRoles()).contains("ADMINISTRATOR");
            UserAccountEntity account = em.find(UserAccountEntity.class, adminId());
            assertThat(account.getRoles()).extracting(Enum::name).contains("ADMINISTRATOR");
            return null;
        });
    }

    /**
     * Every service connects with its own role (ADR 0017), never as a superuser or the owner (moved from the retired
     * platform's DatabaseAccountIT in step B11).
     */
    @Test
    void serviceConnectsAsItsOwnRoleWithoutSuperuserRights() {
        Object[] row = inTransaction(em -> (Object[]) em.createNativeQuery("""
                SELECT current_user::text, r.rolsuper OR r.rolcreaterole OR r.rolcreatedb OR r.rolbypassrls,
                       has_schema_privilege('public', 'CREATE')
                FROM pg_roles r WHERE r.rolname = current_user""").getSingleResult());
        assertThat(row[0]).isEqualTo(ApiDatabase.API_USER);
        assertThat(row[1]).isEqualTo(false);
        assertThat(row[2]).as("may create tables").isEqualTo(false);
    }

    private static long adminId() {
        return ApiDatabase.adminJdbc().queryForObject(
                "SELECT id FROM user_account WHERE email = 'olga.admin@example.org'", Long.class);
    }

    private <T> T inTransaction(java.util.function.Function<EntityManager, T> work) {
        TransactionTemplate template = new TransactionTemplate(transactionManager);
        template.setReadOnly(true);
        return template.execute(status -> work.apply(
                EntityManagerFactoryUtils.getTransactionalEntityManager(entityManagerFactory)));
    }

    private static void callAllGetters(Object row) {
        for (Method method : row.getClass().getMethods()) {
            boolean getter = (method.getName().startsWith("get") || method.getName().startsWith("is"))
                    && method.getParameterCount() == 0 && !Modifier.isStatic(method.getModifiers())
                    && method.getDeclaringClass() != Object.class;
            if (getter) {
                try {
                    Object value = method.invoke(row);
                    if (value instanceof java.util.Collection<?> c) {
                        c.size();
                    }
                } catch (ReflectiveOperationException e) {
                    throw new AssertionError(method + " failed", e);
                }
            }
        }
    }
}
