package io.github.akulebyakin.qopt.compare;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * A JSON text as field names with a digest of their values, e.g. {@code types[].name}. Values of a list keep their
 * order, because a changed order can be a defect; the values themselves are not kept (privacy, ADR 0091).
 */
final class JsonFields {

    private static final ObjectMapper JSON = new ObjectMapper();

    private JsonFields() {
    }

    /** Fields of several texts of one kind, e.g. of all calls to one address; each name starts with {@code prefix}. */
    static Map<String, String> digests(String prefix, List<String> texts, IgnoredFields ignored) {
        Map<String, StringBuilder> values = new LinkedHashMap<>();
        for (String text : texts) {
            JsonNode node = parse(text);
            if (node == null) {
                append(values, prefix, "text", text);
            } else {
                collect(prefix, node, ignored, values);
            }
        }
        Map<String, String> digests = new TreeMap<>();
        values.forEach((name, all) -> digests.put(name,
                Digests.sha256(all.toString().getBytes(StandardCharsets.UTF_8))));
        return digests;
    }

    private static void collect(String path, JsonNode node, IgnoredFields ignored, Map<String, StringBuilder> values) {
        if (node.isObject()) {
            // an empty object still counts as a value
            append(values, path, "object", "");
            node.fields().forEachRemaining(e -> {
                if (!ignored.contains(e.getKey())) {
                    collect(path.endsWith(" ") || path.isEmpty() ? path + e.getKey() : path + "." + e.getKey(),
                            e.getValue(), ignored, values);
                }
            });
        } else if (node.isArray()) {
            // the size tells [] from an absent member and two lists of one element from one list of two
            append(values, path + "[]", "size", Integer.toString(node.size()));
            node.forEach(item -> collect(path + "[]", item, ignored, values));
        } else {
            append(values, path, node.getNodeType().name(), node.asText());
        }
    }

    private static void append(Map<String, StringBuilder> values, String name, String kind, String value) {
        values.computeIfAbsent(name, n -> new StringBuilder())
                .append(kind).append(':').append(value.length()).append(':').append(value).append('\n');
    }

    private static JsonNode parse(String text) {
        try {
            JsonNode node = JSON.readTree(text);
            return node == null || node.isMissingNode() ? null : node;
        } catch (JsonProcessingException e) {
            return null;
        }
    }
}
