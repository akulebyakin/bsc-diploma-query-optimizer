package io.github.akulebyakin.qopt.compare;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.networknt.schema.JsonSchema;
import com.networknt.schema.JsonSchemaFactory;
import com.networknt.schema.SpecVersion;
import com.networknt.schema.ValidationMessage;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Reads a comparison document: validated against {@code comparison.schema.json}, then resolved with its defaults. */
public final class ComparisonReader {

    /** Classpath location of the JSON Schema. */
    public static final String SCHEMA = "/comparison.schema.json";

    static final long DEFAULT_SEED = 20261226L;
    private static final long MIB = 1024L * 1024L;
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final JsonSchema VALIDATOR = loadSchema();

    private ComparisonReader() {
    }

    public static Comparison read(String document) throws InvalidComparisonException {
        return read(document, null, null);
    }

    /**
     * @param beforeImage image of the old version instead of the one in the document; null keeps it
     * @param afterImage  the same for the new version
     */
    public static Comparison read(String document, String beforeImage, String afterImage)
            throws InvalidComparisonException {
        JsonNode root;
        try {
            root = JSON.readTree(document);
        } catch (JsonProcessingException e) {
            throw new InvalidComparisonException(List.of("not JSON: " + e.getOriginalMessage()));
        }
        if (root == null || root.isMissingNode()) {
            throw new InvalidComparisonException(List.of("empty document"));
        }
        Set<ValidationMessage> messages = VALIDATOR.validate(root);
        if (!messages.isEmpty()) {
            throw new InvalidComparisonException(messages.stream().map(ValidationMessage::getMessage).sorted().toList());
        }
        try {
            return resolve(root, beforeImage, afterImage, Digests.sha256(document.getBytes(StandardCharsets.UTF_8)));
        } catch (IllegalArgumentException e) {
            throw new InvalidComparisonException(List.of(e.getMessage()));
        }
    }

    private static Comparison resolve(JsonNode root, String beforeImage, String afterImage, String sha256) {
        int measured = root.path("measuredRuns").asInt(30);
        JsonNode kafka = root.path("kafka");
        return new Comparison(text(root, "name"),
                beforeImage == null ? root.path("before").path("image").asText() : beforeImage,
                afterImage == null ? root.path("after").path("image").asText() : afterImage, root.path("snapshotFile").asText(),
                trigger(root.path("trigger")), root.path("measure").asText(), root.path("warmupRuns").asInt(10), measured,
                root.path("minRunMs").asInt(500),
                root.path("checkedRuns").asInt(3), root.path("resetDatabase").asBoolean(true),
                strings(root.path("ignoreFields")), root.path("orderSeed").asLong(DEFAULT_SEED),
                Duration.ofSeconds(root.path("timeoutSeconds").asLong(60)), application(root.path("application")),
                services(root.path("services")),
                kafka.isMissingNode() ? null : new Comparison.Kafka(strings(kafka.path("outgoingTopics"))),
                containers(root.path("containers")), sha256);
    }

    private static Trigger trigger(JsonNode t) {
        return switch (t.path("type").asText()) {
            case "command" -> new Trigger.Command(strings(t.path("command")));
            case "http" -> new Trigger.Http(t.path("method").asText("GET"), t.path("path").asText(),
                    map(t.path("headers")), json(t.path("body")));
            case "message" -> new Trigger.Message(t.path("topic").asText(), text(t, "key"), json(t.path("value")));
            default -> new Trigger.Schedule();
        };
    }

    private static Comparison.Application application(JsonNode a) {
        return new Comparison.Application(a.path("port").asInt(8080), a.path("readyPath").asText("/actuator/health"),
                Duration.ofSeconds(a.path("startupSeconds").asLong(180)), a.path("cpus").asDouble(1),
                a.path("memoryMb").asLong(1024) * MIB, map(a.path("environment")));
    }

    private static List<Comparison.FakeService> services(JsonNode node) {
        List<Comparison.FakeService> services = new ArrayList<>();
        node.forEach(s -> services.add(new Comparison.FakeService(text(s, "method"), s.path("path").asText(),
                s.path("status").asInt(200), json(s.path("body")), Duration.ofMillis(s.path("delayMs").asLong(20)))));
        return services;
    }

    private static List<Comparison.Support> containers(JsonNode node) {
        List<Comparison.Support> containers = new ArrayList<>();
        node.forEach(c -> containers.add(new Comparison.Support(c.path("name").asText(), c.path("image").asText(),
                strings(c.path("command")), map(c.path("environment")))));
        return containers;
    }

    private static String text(JsonNode node, String member) {
        return node.has(member) ? node.path(member).asText() : null;
    }

    private static String json(JsonNode node) {
        return node.isMissingNode() ? null : node.toString();
    }

    private static List<String> strings(JsonNode node) {
        List<String> values = new ArrayList<>();
        node.forEach(v -> values.add(v.asText()));
        return values;
    }

    private static Map<String, String> map(JsonNode node) {
        Map<String, String> values = new LinkedHashMap<>();
        node.fields().forEachRemaining(e -> values.put(e.getKey(), e.getValue().asText()));
        return values;
    }

    private static JsonSchema loadSchema() {
        try (InputStream in = ComparisonReader.class.getResourceAsStream(SCHEMA)) {
            if (in == null) {
                throw new IllegalStateException(SCHEMA + " missing from the classpath");
            }
            return JsonSchemaFactory.getInstance(SpecVersion.VersionFlag.V202012).getSchema(JSON.readTree(in));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
