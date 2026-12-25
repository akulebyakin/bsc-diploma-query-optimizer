package io.github.akulebyakin.qopt.scenario;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.networknt.schema.JsonSchema;
import com.networknt.schema.JsonSchemaFactory;
import com.networknt.schema.SpecVersion;
import com.networknt.schema.ValidationMessage;
import io.github.akulebyakin.qopt.protocol.LengthBucket;
import io.github.akulebyakin.qopt.protocol.ParamShape;
import io.github.akulebyakin.qopt.replay.FocusedStatement;
import io.github.akulebyakin.qopt.replay.IndexChange;
import io.github.akulebyakin.qopt.replay.NPlusOneChange;
import io.github.akulebyakin.qopt.replay.ReplayRefusedException;
import io.github.akulebyakin.qopt.replay.measure.MeasurementConfig;
import io.github.akulebyakin.qopt.replay.params.SynthesisConfig;
import io.github.akulebyakin.qopt.replay.snapshot.ContainerSettings;
import io.github.akulebyakin.qopt.replay.workload.NPlusOneWorkload.BatchForm;
import io.github.akulebyakin.qopt.verdict.VerdictConfig;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Collectors;

/**
 * Reads a scenario document: first validated against {@code scenario.schema.json} (the schema of the repository,
 * ADR 0026), then resolved into the settings of qopt-replay and qopt-verdict, whose own checks run as well. Every
 * problem is reported as an {@link InvalidScenarioException}; nothing is replayed.
 */
public final class ScenarioReader {

    /** Classpath location of the JSON Schema; the same file is published in {@code docs/scenarios/}. */
    public static final String SCHEMA = "/scenario.schema.json";

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final long MIB = 1024L * 1024L;
    private static final JsonSchema VALIDATOR = loadSchema();

    private ScenarioReader() {
    }

    public static Scenario read(String document) throws InvalidScenarioException {
        JsonNode root;
        try {
            root = JSON.readTree(document);
        } catch (JsonProcessingException e) {
            throw new InvalidScenarioException(List.of("not JSON: " + e.getOriginalMessage()));
        }
        if (root == null || root.isMissingNode()) {
            throw new InvalidScenarioException(List.of("empty document"));
        }
        Set<ValidationMessage> messages = VALIDATOR.validate(root);
        if (!messages.isEmpty()) {
            throw new InvalidScenarioException(messages.stream().map(ValidationMessage::getMessage).sorted()
                    .collect(Collectors.toList()));
        }
        try {
            return resolve(root, sha256(document));
        } catch (IllegalArgumentException | ReplayRefusedException e) {
            // the engine's own rules (e.g. one placeholder in the child statement, zone around 1)
            throw new InvalidScenarioException(List.of(e.getMessage()));
        }
    }

    private static Scenario resolve(JsonNode root, String sha256) {
        JsonNode change = root.path("change");
        IndexChange index = null;
        NPlusOneChange nPlusOne = null;
        if ("CREATE_INDEX".equals(change.path("kind").asText())) {
            List<FocusedStatement> statements = new ArrayList<>();
            change.path("statements").forEach(s -> statements.add(statement(s)));
            index = new IndexChange(change.path("ddl").asText(), statements);
        } else {
            JsonNode key = change.path("parentKey");
            NPlusOneChange.ParentKey parentKey = key.has("label")
                    ? NPlusOneChange.ParentKey.label(key.path("label").asText())
                    : NPlusOneChange.ParentKey.foreignKey(key.path("childTable").asText(),
                    key.path("fkColumn").asText(), key.has("parentTable") ? key.path("parentTable").asText() : null);
            nPlusOne = NPlusOneChange.batchFetch(statement(change.path("parent")), parentKey,
                    change.path("childSql").asText(), BatchForm.valueOf(change.path("batchForm").asText("ANY_ARRAY")),
                    change.path("batchSize").asInt(0));
        }

        MeasurementConfig defaults = MeasurementConfig.defaults();
        JsonNode m = root.path("measurement");
        MeasurementConfig measurement = new MeasurementConfig(
                m.path("warmupRuns").asInt(defaults.warmupRuns()),
                m.path("measuredRuns").asInt(defaults.measuredRuns()),
                m.path("orderSeed").asLong(defaults.orderSeed()),
                millisToNanos(m.path("latencyMs").asDouble(defaults.latencyPerStatementNanos() / 1e6)),
                millisToNanos(m.path("minRunMs").asDouble(defaults.minRunNanos() / 1e6)),
                m.path("maxRepetitions").asInt(defaults.maxRepetitions()));

        SynthesisConfig s0 = SynthesisConfig.defaults();
        JsonNode s = root.path("synthesis");
        SynthesisConfig synthesis = new SynthesisConfig(s.path("parameterSets").asInt(s0.parameterSets()),
                s.path("seed").asLong(s0.seed()), s0.likePrefixLength(), s.path("rowLimit").asInt(s0.rowLimit()),
                s.path("rowOffset").asInt(s0.rowOffset()), s.path("arrayElements").asInt(s0.arrayElements()));

        ContainerSettings c0 = ContainerSettings.defaults();
        JsonNode c = root.path("container");
        ContainerSettings container = new ContainerSettings(c.has("image") ? c.path("image").asText() : c0.image(),
                c.path("cpus").asDouble(c0.cpus()),
                c.has("memoryMb") ? c.path("memoryMb").asLong() * MIB : c0.memoryBytes(), c0.shmBytes(),
                c0.sharedBuffers(), c0.restoreTimeout());

        VerdictConfig v0 = VerdictConfig.defaults();
        JsonNode v = root.path("verdict");
        VerdictConfig verdict = new VerdictConfig(v0.minRuns(), v0.confidence(), v.path("cvLimit").asDouble(v0.cvLimit()),
                v.path("neutralLower").asDouble(v0.neutralLower()), v.path("neutralUpper").asDouble(v0.neutralUpper()),
                v0.harmfulThreshold(), v0.bootstrapResamples(), v0.bootstrapSeed());

        return new Scenario(root.has("name") ? root.path("name").asText() : null,
                root.path("snapshot").path("file").asText(), index, nPlusOne, measurement, synthesis, container,
                verdict, sha256);
    }

    private static FocusedStatement statement(JsonNode node) {
        List<ParamShape> shapes = new ArrayList<>();
        node.path("shapes").forEach(p -> shapes.add(new ParamShape(p.path("index").asInt(),
                p.path("jdbcType").asText(), p.path("isNull").asBoolean(),
                LengthBucket.valueOf(p.path("length").asText()), p.path("leadingWildcard").asBoolean(),
                p.path("trailingWildcard").asBoolean())));
        Map<Integer, Object> fixed = new TreeMap<>();
        Iterator<Map.Entry<String, JsonNode>> values = node.path("fixedValues").fields();
        while (values.hasNext()) {
            Map.Entry<String, JsonNode> e = values.next();
            JsonNode value = e.getValue();
            fixed.put(Integer.parseInt(e.getKey()), value.isIntegralNumber() ? (Object) value.asLong()
                    : value.isNumber() ? (Object) value.asDouble() : value.isBoolean() ? (Object) value.asBoolean()
                    : value.asText());
        }
        return new FocusedStatement(node.path("sql").asText(), shapes, fixed);
    }

    private static long millisToNanos(double millis) {
        return Math.round(millis * 1_000_000d);
    }

    static String sha256(String text) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(text.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static JsonSchema loadSchema() {
        try (InputStream in = ScenarioReader.class.getResourceAsStream(SCHEMA)) {
            if (in == null) {
                throw new IllegalStateException(SCHEMA + " missing from the classpath");
            }
            return JsonSchemaFactory.getInstance(SpecVersion.VersionFlag.V202012).getSchema(JSON.readTree(in));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
