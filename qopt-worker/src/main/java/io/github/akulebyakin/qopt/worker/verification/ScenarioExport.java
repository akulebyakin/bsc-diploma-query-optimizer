package io.github.akulebyakin.qopt.worker.verification;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import io.github.akulebyakin.qopt.protocol.ParamShape;
import io.github.akulebyakin.qopt.replay.Evidence;
import io.github.akulebyakin.qopt.replay.FocusedStatement;
import io.github.akulebyakin.qopt.replay.NPlusOneChange;
import io.github.akulebyakin.qopt.replay.VerificationResult;
import io.github.akulebyakin.qopt.verdict.VerdictConfig;
import io.github.akulebyakin.qopt.worker.analysis.Recommendation;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/**
 * The verification as a scenario document of schema version 1 (ADR 0026, {@code qopt-scenario}): stored in the
 * evidence under {@code scenario}, it reruns the same replay headless with
 * {@code java -jar qopt-scenario-exec.jar run scenario.json --snapshots <folder of the copy>}. Only shapes and the
 * settings of the run are exported, never values (NFR4).
 */
final class ScenarioExport {

    private static final long MIB = 1024L * 1024L;
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final TypeReference<LinkedHashMap<String, Object>> OBJECT = new TypeReference<>() {
    };

    private ScenarioExport() {
    }

    static Map<String, Object> of(ReplaySpec spec, VerificationResult result) {
        if (spec.scenarioDocument() != null) {
            return stored(spec);
        }
        Evidence e = result.evidence();
        Map<String, Object> scenario = new LinkedHashMap<>();
        scenario.put("schemaVersion", 1);
        scenario.put("name", "verification " + spec.verificationId());
        scenario.put("snapshot", Map.of("file", spec.snapshotFile()));
        scenario.put("change", Recommendation.N_PLUS_ONE_FIX.equals(spec.kind()) ? nPlusOne(spec) : index(spec));
        Map<String, Object> measurement = new LinkedHashMap<>();
        measurement.put("warmupRuns", e.measurement().warmupRuns());
        measurement.put("measuredRuns", e.measurement().measuredRuns());
        measurement.put("orderSeed", e.measurement().orderSeed());
        measurement.put("latencyMs", e.measurement().latencyPerStatementNanos() / 1e6);
        measurement.put("minRunMs", e.measurement().minRunNanos() / 1e6);
        measurement.put("maxRepetitions", e.measurement().maxRepetitions());
        scenario.put("measurement", measurement);
        scenario.put("synthesis", Map.of("seed", e.synthesis().seed(), "parameterSets", e.synthesis().parameterSets(),
                "rowLimit", e.synthesis().rowLimit(), "rowOffset", e.synthesis().rowOffset(),
                "arrayElements", e.synthesis().arrayElements()));
        scenario.put("container", Map.of("image", e.snapshot().imageReference(), "cpus", e.snapshot().cpusRequested(),
                "memoryMb", e.snapshot().memoryRequested() / MIB));
        VerdictConfig v = result.verdict().config();
        scenario.put("verdict", Map.of("neutralLower", v.neutralLower(), "neutralUpper", v.neutralUpper(),
                "cvLimit", v.cvLimit()));
        return scenario;
    }

    /**
     * A job that ran a stored version (ADR 0042) ran that document, with the copy of the request in place of its
     * {@code snapshot.file}; the version's own name is kept.
     */
    private static Map<String, Object> stored(ReplaySpec spec) {
        Map<String, Object> scenario = JSON.readValue(spec.scenarioDocument(), OBJECT);
        scenario.put("snapshot", Map.of("file", spec.snapshotFile()));
        scenario.putIfAbsent("name", "verification " + spec.verificationId() + ", scenario version "
                + spec.scenarioVersionId());
        return scenario;
    }

    private static Map<String, Object> index(ReplaySpec spec) {
        Map<String, Object> change = new LinkedHashMap<>();
        change.put("kind", Recommendation.CREATE_INDEX);
        change.put("ddl", spec.indexDdl());
        change.put("statements", List.of(statement(new FocusedStatement(spec.beforeSql(), spec.shapes()))));
        return change;
    }

    private static Map<String, Object> nPlusOne(ReplaySpec spec) {
        NPlusOneChange fix = SnapshotReplayRunner.nPlusOneChange(spec);
        Map<String, Object> change = new LinkedHashMap<>();
        change.put("kind", Recommendation.N_PLUS_ONE_FIX);
        change.put("parent", statement(fix.parent()));
        change.put("childSql", fix.childSql());
        NPlusOneChange.ParentKey key = fix.parentKey();
        Map<String, Object> parentKey = new LinkedHashMap<>();
        if (key.label() != null) {
            parentKey.put("label", key.label());
        } else {
            parentKey.put("childTable", key.childTable());
            parentKey.put("fkColumn", key.fkColumn());
            if (key.parentTable() != null) {
                parentKey.put("parentTable", key.parentTable());
            }
        }
        change.put("parentKey", parentKey);
        change.put("batchForm", fix.batchForm().name());
        change.put("batchSize", fix.batchSize());
        return change;
    }

    private static Map<String, Object> statement(FocusedStatement statement) {
        List<Map<String, Object>> shapes = new ArrayList<>();
        for (ParamShape p : statement.shapes()) {
            Map<String, Object> shape = new LinkedHashMap<>();
            shape.put("index", p.index());
            shape.put("jdbcType", p.jdbcType());
            shape.put("isNull", p.isNull());
            shape.put("length", p.length().name());
            shape.put("leadingWildcard", p.leadingWildcard());
            shape.put("trailingWildcard", p.trailingWildcard());
            shapes.add(shape);
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("sql", statement.sql());
        out.put("shapes", shapes);
        return out;
    }
}
