package io.github.akulebyakin.qopt.scenario;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.akulebyakin.qopt.replay.NPlusOneChange;
import io.github.akulebyakin.qopt.replay.measure.MeasurementConfig;
import io.github.akulebyakin.qopt.replay.params.SynthesisConfig;
import io.github.akulebyakin.qopt.replay.snapshot.ContainerSettings;
import io.github.akulebyakin.qopt.replay.workload.NPlusOneWorkload.BatchForm;
import io.github.akulebyakin.qopt.verdict.VerdictConfig;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import org.junit.jupiter.api.Test;

/** Schema validation and resolution of scenario documents (ADR 0026); no Docker. */
class ScenarioReaderTest {

    static final Path EXAMPLES = Path.of("..", "docs", "scenarios", "examples");

    static final String MINIMAL = """
            {"schemaVersion": 1, "snapshot": {"file": "shop.dump"},
             "change": {"kind": "CREATE_INDEX", "ddl": "create index i on owners (city)",
                        "statements": [{"sql": "select id from owners where city = ?",
                                        "shapes": [{"index": 1, "jdbcType": "VARCHAR", "isNull": false,
                                                    "length": "UP_TO_8", "leadingWildcard": false,
                                                    "trailingWildcard": false}]}]}}""";

    @Test
    void aMinimalScenarioGetsTheDefaultsOfTheVerificationJob() throws Exception {
        Scenario s = ScenarioReader.read(MINIMAL);

        assertThat(s.kind()).isEqualTo("CREATE_INDEX");
        assertThat(s.snapshotFile()).isEqualTo("shop.dump");
        assertThat(s.index().ddl()).isEqualTo("create index i on owners (city)");
        assertThat(s.index().statements()).singleElement().satisfies(st -> {
            assertThat(st.shapes()).hasSize(1);
            assertThat(st.fixedValues()).isEmpty();
        });
        assertThat(s.measurement()).isEqualTo(MeasurementConfig.defaults());
        assertThat(s.synthesis()).isEqualTo(SynthesisConfig.defaults());
        assertThat(s.container()).isEqualTo(ContainerSettings.defaults());
        assertThat(s.verdict()).isEqualTo(VerdictConfig.defaults());
        assertThat(s.sha256()).hasSize(64).isEqualTo(ScenarioReader.sha256(MINIMAL));
        assertThat(s.name()).isNull();
    }

    @Test
    void everyMemberOverridesItsDefault() throws Exception {
        Scenario s = ScenarioReader.read("""
                {"schemaVersion": 1, "name": "all", "snapshot": {"file": "a.dump"},
                 "change": {"kind": "CREATE_INDEX", "ddl": "CREATE UNIQUE INDEX i ON t (c)",
                            "statements": [{"sql": "SELECT c FROM t WHERE c = ? LIMIT ?", "shapes": [],
                                            "fixedValues": {"2": 50}}]},
                 "measurement": {"warmupRuns": 1, "measuredRuns": 30, "orderSeed": 5, "latencyMs": 0.25,
                                 "minRunMs": 20, "maxRepetitions": 7},
                 "synthesis": {"seed": 9, "parameterSets": 4, "rowLimit": 3, "rowOffset": 2, "arrayElements": 8},
                 "container": {"cpus": 1.5, "memoryMb": 1024},
                 "verdict": {"neutralLower": 0.9, "neutralUpper": 1.1, "cvLimit": 0.2}}""");

        assertThat(s.name()).isEqualTo("all");
        assertThat(s.index().statements().get(0).fixedValues()).isEqualTo(Map.of(2, 50L));
        assertThat(s.measurement()).isEqualTo(new MeasurementConfig(1, 30, 5, 250_000, 20_000_000, 7));
        assertThat(s.synthesis()).isEqualTo(new SynthesisConfig(4, 9, SynthesisConfig.defaults().likePrefixLength(),
                3, 2, 8));
        assertThat(s.container().cpus()).isEqualTo(1.5);
        assertThat(s.container().memoryBytes()).isEqualTo(1024L * 1024 * 1024);
        assertThat(s.verdict().neutralLower()).isEqualTo(0.9);
        assertThat(s.verdict().neutralUpper()).isEqualTo(1.1);
        assertThat(s.verdict().cvLimit()).isEqualTo(0.2);
        assertThat(s.verdict().minRuns()).isEqualTo(VerdictConfig.defaults().minRuns());
    }

    @Test
    void theExamplesOfTheDocumentationAreValid() throws Exception {
        Scenario index = ScenarioReader.read(Files.readString(EXAMPLES.resolve("petclinic-owner-prefix-index.json")));
        assertThat(index.kind()).isEqualTo("CREATE_INDEX");
        assertThat(index.measurement().measuredRuns()).isEqualTo(20);

        Scenario n = ScenarioReader.read(Files.readString(EXAMPLES.resolve("petclinic-visits-batch-fetch.json")));
        assertThat(n.kind()).isEqualTo("N_PLUS_ONE_FIX");
        assertThat(n.nPlusOne().parentKey()).isEqualTo(NPlusOneChange.ParentKey.foreignKey("visits", "pet_id", "pets"));
        assertThat(n.nPlusOne().batchForm()).isEqualTo(BatchForm.ANY_ARRAY);
        assertThat(n.nPlusOne().batchSize()).isEqualTo(32);
        assertThat(n.nPlusOne().batchSqlTemplate()).contains("= any (?)");
        assertThat(n.measurement().latencyPerStatementNanos()).isEqualTo(200_000L);
    }

    @Test
    void aLabelCanNameTheParentKeyAndTheInListFormIsAccepted() throws Exception {
        Scenario s = ScenarioReader.read("""
                {"schemaVersion": 1, "snapshot": {"file": "a.dump"},
                 "change": {"kind": "N_PLUS_ONE_FIX", "parent": {"sql": "select p.id from pets p where p.owner_id = ?",
                                                                 "shapes": []},
                            "childSql": "select v.id from visits v where v.pet_id = ?", "parentKey": {"label": "id"},
                            "batchForm": "IN_LIST"}}""");
        assertThat(s.nPlusOne().parentKey()).isEqualTo(NPlusOneChange.ParentKey.label("id"));
        assertThat(s.nPlusOne().batchSqlTemplate()).contains("in (?)");
        assertThat(s.nPlusOne().batchSize()).isZero();
    }

    @Test
    void theSchemaRefusesWhatTheEngineCannotReplayOrReproduce() {
        assertInvalid("{}", "schemaVersion");
        assertInvalid(MINIMAL.replace("\"schemaVersion\": 1", "\"schemaVersion\": 2"), "schemaVersion");
        assertInvalid(MINIMAL.replace("shop.dump", "../etc/shop.dump"), "file");
        assertInvalid(MINIMAL.replace("select id from owners", "delete from owners"), "sql");
        assertInvalid(MINIMAL.replace("create index", "drop index"), "ddl");
        assertInvalid(MINIMAL.replace("\"snapshot\"", "\"surprise\": 1, \"snapshot\""), "surprise");
        assertInvalid(with("\"measurement\": {\"measuredRuns\": 5}"), "measuredRuns");
        assertInvalid(with("\"container\": {\"image\": \"postgres:18\"}"), "image");
        assertInvalid(with("\"verdict\": {\"neutralUpper\": 0.99}"), "neutralUpper");
        assertInvalid(MINIMAL.replace("\"UP_TO_8\"", "\"SEVEN\""), "length");
        assertInvalid("not json", "not JSON");
    }

    @Test
    void theEnginesOwnRulesAreReportedToo() {
        // a child statement with two placeholders passes the schema, the replay refuses it
        assertInvalid("""
                {"schemaVersion": 1, "snapshot": {"file": "a.dump"},
                 "change": {"kind": "N_PLUS_ONE_FIX", "parent": {"sql": "select p.id from pets p", "shapes": []},
                            "childSql": "select v.id from visits v where v.pet_id = ? and v.id = ?",
                            "parentKey": {"label": "id"}}}""", "exactly one");
    }

    /** The minimal scenario with one more top-level member. */
    private static String with(String member) {
        return MINIMAL.substring(0, MINIMAL.lastIndexOf('}')) + ", " + member + "}";
    }

    private static void assertInvalid(String document, String mentioned) {
        assertThatThrownBy(() -> ScenarioReader.read(document)).isInstanceOf(InvalidScenarioException.class)
                .satisfies(e -> assertThat(((InvalidScenarioException) e).problems())
                        .anySatisfy(p -> assertThat(p).contains(mentioned)));
    }
}
