package io.github.akulebyakin.qopt.api.contract;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.node.TextNode;

/**
 * The example files of {@code docs/api/examples/<operationId>/<name>.json}: OpenAPI Example Objects
 * ({@code summary}, {@code value}) that {@code docs/api/openapi.yaml} references.
 *
 * <p>Normally each captured value is compared with its file and a difference fails the test, so an example cannot
 * drift from what the service returns. With {@code -Dqopt.examples.record=true} the files are written instead.
 * Values that differ on every run are compared by form, not by value: instants (the demo data is moved to the anchor
 * day, but times written during the test are "now"), the error {@code reference}, UUIDs, and the assistant's
 * {@code latencyMs}, {@code traceId} and {@code retryAfterSeconds}. A new access key is replaced by
 * {@link #EXAMPLE_KEY} before it is written or compared, so no real key is ever committed. The address of the GitHub
 * stand-in, whose port is random, becomes github.com, and the random end of the GitHub App's name becomes zeros.
 */
final class ExampleFiles {

    static final Path ROOT = Path.of("..", "docs", "api", "examples");
    static final boolean RECORD = Boolean.getBoolean("qopt.examples.record");
    /** Stands in for a newly issued access key: 43 characters like a real one, and obviously not one. */
    static final String EXAMPLE_KEY = "EXAMPLE-not-a-real-access-key-0000000000000";
    /** An agent key (ADR 0063) has the same form: {@code qak_} and 43 characters. */
    static final String EXAMPLE_AGENT_KEY = "qak_EXAMPLE-not-a-real-agent-key-00000000000";

    private static final Pattern UUID = Pattern.compile(
            "[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}");
    private static final java.util.List<String> VOLATILE = java.util.List.of("latencyMs", "traceId",
            "retryAfterSeconds");
    private static final Pattern INSTANT = Pattern.compile("\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}(\\.\\d+)?Z");
    /** Not the {@code 127.0.0.1:9} of the assistant's settings, which is fixed. */
    private static final Pattern GITHUB_STUB = Pattern.compile("http://127\\.0\\.0\\.1:\\d{4,5}(?=/)");
    private static final Pattern APP_NAME = Pattern.compile("Query Optimizer [0-9a-f]{6}(?![0-9a-z])");
    private static final ObjectMapper JSON = new ObjectMapper().enable(SerializationFeature.INDENT_OUTPUT);

    private final Set<String> touched = new TreeSet<>();

    /** Compares (or records) the example {@code name} of an operation. */
    void check(String operationId, String name, String summary, JsonNode value) {
        Path file = ROOT.resolve(operationId).resolve(name + ".json");
        touched.add(operationId + "/" + name + ".json");
        JsonNode masked = maskGitHub(maskKeys(value == null ? null : value.deepCopy()));
        ObjectNode example = JsonNodeFactory.instance.objectNode();
        example.put("summary", summary);
        example.set("value", masked);
        try {
            if (RECORD) {
                Files.createDirectories(file.getParent());
                Files.writeString(file, JSON.writeValueAsString(example) + "\n");
                return;
            }
            if (!Files.exists(file)) {
                throw new AssertionError(file + " is missing; record it with -Dqopt.examples.record=true");
            }
            JsonNode stored = JSON.readTree(file.toFile());
            if (!summary.equals(stored.path("summary").asText())) {
                throw new AssertionError(file + ": summary is \"" + stored.path("summary").asText() + "\", expected \""
                        + summary + "\"");
            }
            JsonNode expected = normalize(stored.get("value").deepCopy());
            JsonNode actual = normalize(masked == null ? null : masked.deepCopy());
            if (!expected.equals(actual)) {
                throw new AssertionError(file + " differs from the real response (re-record with "
                        + "-Dqopt.examples.record=true if the change is intended)\nexpected: " + expected
                        + "\nactual:   " + actual);
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** Example files on disk, as {@code operationId/name.json}. */
    static Set<String> onDisk() {
        Set<String> files = new TreeSet<>();
        try (var walk = Files.walk(ROOT)) {
            walk.filter(Files::isRegularFile).filter(f -> f.toString().endsWith(".json"))
                    .forEach(f -> files.add(ROOT.relativize(f).toString().replace('\\', '/')));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return files;
    }

    Set<String> touched() {
        return touched;
    }

    static JsonNode maskKeys(JsonNode node) {
        if (node instanceof ObjectNode object) {
            if (object.has("accessKey")) {
                object.put("accessKey", EXAMPLE_KEY);
            }
            if (object.has("agentKey")) {
                object.put("agentKey", EXAMPLE_AGENT_KEY);
            }
            if (object.has("hint") && object.has("scope")) {
                // the last characters of a random agent key
                object.put("hint", "0000");
            }
            Iterator<Map.Entry<String, JsonNode>> fields = object.fields();
            while (fields.hasNext()) {
                maskKeys(fields.next().getValue());
            }
        } else if (node instanceof ArrayNode array) {
            for (int i = 0; i < array.size(); i++) {
                JsonNode item = array.get(i);
                if (item.isTextual() && item.asText().startsWith("qopt.token=")) {
                    array.set(i, TextNode.valueOf("qopt.token=" + EXAMPLE_KEY));
                } else {
                    maskKeys(item);
                }
            }
        }
        return node;
    }

    private static JsonNode maskGitHub(JsonNode node) {
        if (node == null) {
            return null;
        }
        String text = node.toString();
        String masked = APP_NAME.matcher(GITHUB_STUB.matcher(text).replaceAll("https://github.com"))
                .replaceAll("Query Optimizer 000000");
        try {
            return masked.equals(text) ? node : JSON.readTree(masked);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    static JsonNode normalize(JsonNode node) {
        if (node == null) {
            return JsonNodeFactory.instance.nullNode();
        }
        if (node instanceof ObjectNode object) {
            if (object.has("reference")) {
                object.put("reference", "<reference>");
            }
            // assistant answers (ADR 0046): wall time, trace and the seconds to the next minute differ on every run
            for (String volatileMember : VOLATILE) {
                if (object.has(volatileMember)) {
                    object.put(volatileMember, "<" + volatileMember + ">");
                }
            }
            Iterator<Map.Entry<String, JsonNode>> fields = object.fields();
            while (fields.hasNext()) {
                Map.Entry<String, JsonNode> field = fields.next();
                field.setValue(normalize(field.getValue()));
            }
            return object;
        }
        if (node instanceof ArrayNode array) {
            for (int i = 0; i < array.size(); i++) {
                array.set(i, normalize(array.get(i)));
            }
            return array;
        }
        if (node.isIntegralNumber()) {
            return com.fasterxml.jackson.databind.node.LongNode.valueOf(node.asLong());
        }
        if (node.isFloatingPointNumber()) {
            return com.fasterxml.jackson.databind.node.DoubleNode.valueOf(node.asDouble());
        }
        if (node.isTextual() && INSTANT.matcher(node.asText()).matches()) {
            return TextNode.valueOf("<instant>");
        }
        if (node.isTextual() && UUID.matcher(node.asText()).find()) {
            // a UUID alone (ids) or inside a path (the instance of a problem)
            return TextNode.valueOf(UUID.matcher(node.asText()).replaceAll("<uuid>"));
        }
        return node;
    }
}
