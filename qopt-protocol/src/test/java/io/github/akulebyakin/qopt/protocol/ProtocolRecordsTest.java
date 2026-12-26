package io.github.akulebyakin.qopt.protocol;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class ProtocolRecordsTest {

    @Test
    void lengthBucketBoundaries() {
        assertThat(LengthBucket.of(0)).isEqualTo(LengthBucket.EMPTY);
        assertThat(LengthBucket.of(8)).isEqualTo(LengthBucket.UP_TO_8);
        assertThat(LengthBucket.of(9)).isEqualTo(LengthBucket.UP_TO_32);
        assertThat(LengthBucket.of(255)).isEqualTo(LengthBucket.UP_TO_255);
        assertThat(LengthBucket.of(256)).isEqualTo(LengthBucket.LONGER);
        assertThatThrownBy(() -> LengthBucket.of(-1)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void batchCopiesStatementList() {
        List<StatementEvent> statements = new ArrayList<>();
        statements.add(new StatementEvent("r1", "GET /owners", 0, 1_000, "select * from owners where id = ?",
                List.of(new ParamShape(1, "INTEGER", false, LengthBucket.NOT_APPLICABLE, false, false)),
                new CodeLocation("org.example.OwnerController", "show", 42), 1, true));
        EventBatch batch = new EventBatch(Protocol.VERSION, "petclinic", "0.1.0", 0, 0, statements);
        statements.clear();
        assertThat(batch.statements()).hasSize(1);
    }

    @Test
    void rejectsInvalidValues() {
        assertThatThrownBy(() -> new ParamShape(0, "INTEGER", false, LengthBucket.NOT_APPLICABLE, false, false))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new StatementEvent(null, null, 0, 1, "select 1", List.of(), null, 0, true))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void versionTestReportCopiesItsListsAndRefusesImpossibleFigures() {
        List<String> fields = new ArrayList<>(List.of("response total"));
        VersionTestReport.Figures figures = new VersionTestReport.Figures(20, 1, 2, 3, null);
        VersionTestReport report = new VersionTestReport(Protocol.VERSION, "1", "2", null, "GET /orders",
                VersionTestReport.Outcome.DIFFERENT_RESULT, new VersionTestReport.TimeRange(0.5, 0.4, 0.6), fields,
                List.of(), figures, figures, List.of(new VersionTestReport.ChangedStatement("select 1", 0, 1)), 0);
        fields.clear();
        assertThat(report.differentFields()).containsExactly("response total");
        assertThatThrownBy(() -> new VersionTestReport.TimeRange(Double.NaN, 0.4, 0.6))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new VersionTestReport.TimeRange(1, 1.2, 0.6))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new VersionTestReport.Figures(0, 1, 1, 1, null))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new VersionTestReport.Figures(1, 1, 1, 1, Double.NaN))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new VersionTestReport.ChangedStatement("select 1", -1, 1))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void mappingReportCopiesItsCollectionsAndChecksNames() {
        Map<String, String> settings = new HashMap<>(Map.of("hibernate.jdbc.batch_size", "20"));
        MappingReport report = new MappingReport(Protocol.VERSION, "app", "v", 0, null, false, settings,
                List.of(new MappingReport.EntityMapping("Owner", "o.Owner", "owners",
                        MappingReport.IdGeneration.SEQUENCE, "owner_seq", 50, 0)),
                List.of(new MappingReport.AssociationMapping("Owner", "pets",
                        MappingReport.AssociationKind.ONE_TO_MANY, MappingReport.Fetch.LAZY, "pets", null, 0)));
        settings.clear();
        assertThat(report.settings()).hasSize(1);
        assertThat(report.associations().get(0).collection()).isTrue();
        assertThat(new MappingReport.AssociationMapping("Pet", "owner", MappingReport.AssociationKind.MANY_TO_ONE,
                MappingReport.Fetch.EAGER, "owners", null, 0).collection()).isFalse();
        assertThat(MappingReport.SETTINGS).contains("hibernate.jdbc.batch_size")
                .noneMatch(key -> key.contains("password") || key.contains("url"));
        assertThatThrownBy(() -> new MappingReport(1, null, "v", 0, null, false, Map.of(), List.of(),
                List.of())).isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> new MappingReport.EntityMapping("E", "c", null, MappingReport.IdGeneration.OTHER,
                null, 0, 0)).isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> new MappingReport.AssociationMapping("E", "a",
                MappingReport.AssociationKind.MANY_TO_MANY, null, "t", null, 0))
                .isInstanceOf(NullPointerException.class);
        assertThat(MappingReport.IdGeneration.values()).hasSize(6);
    }
}
