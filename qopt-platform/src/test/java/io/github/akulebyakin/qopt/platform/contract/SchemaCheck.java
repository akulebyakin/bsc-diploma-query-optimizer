package io.github.akulebyakin.qopt.platform.contract;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * The subset of OpenAPI 3.1 / JSON Schema that {@code docs/api/openapi.yaml} uses, enough to check a JSON answer:
 * {@code $ref}, {@code type} (also as a list with {@code "null"}), {@code required}, {@code properties},
 * {@code items}, {@code enum}, {@code allOf} and {@code oneOf}. Formats, lengths and ranges are not checked. Test
 * code only.
 */
final class SchemaCheck {

    private final Map<String, Object> document;

    SchemaCheck(Map<String, Object> document) {
        this.document = document;
    }

    @SuppressWarnings("unchecked")
    void check(Map<String, Object> schema, Object value, String at, List<String> errors) {
        schema = resolve(schema);
        if (schema.containsKey("allOf")) {
            for (Object part : (List<Object>) schema.get("allOf")) {
                check((Map<String, Object>) part, value, at, errors);
            }
        }
        if (schema.containsKey("oneOf")) {
            int matches = 0;
            for (Object option : (List<Object>) schema.get("oneOf")) {
                List<String> optionErrors = new ArrayList<>();
                check((Map<String, Object>) option, value, at, optionErrors);
                if (optionErrors.isEmpty()) {
                    matches++;
                }
            }
            if (matches != 1) {
                errors.add(at + ": matches " + matches + " of the oneOf options, expected exactly 1");
            }
        }
        Object type = schema.get("type");
        if (type != null && !typeMatches(type, value)) {
            errors.add(at + ": expected " + type + ", got " + describe(value));
            return;
        }
        if (schema.containsKey("enum") && !((List<Object>) schema.get("enum")).contains(value)) {
            errors.add(at + ": " + value + " is not one of " + schema.get("enum"));
        }
        if (value instanceof Map<?, ?> object) {
            for (Object name : (List<Object>) schema.getOrDefault("required", List.of())) {
                if (!object.containsKey(name)) {
                    errors.add(at + ": missing required property '" + name + "'");
                }
            }
            Map<String, Object> properties = (Map<String, Object>) schema.getOrDefault("properties", Map.of());
            properties.forEach((name, sub) -> {
                if (object.containsKey(name)) {
                    check((Map<String, Object>) sub, object.get(name), at + "." + name, errors);
                }
            });
        }
        if (value instanceof List<?> array && schema.containsKey("items")) {
            for (int i = 0; i < array.size(); i++) {
                check((Map<String, Object>) schema.get("items"), array.get(i), at + "[" + i + "]", errors);
            }
        }
    }

    private static boolean typeMatches(Object type, Object value) {
        if (type instanceof List<?> types) {
            return types.stream().anyMatch(t -> typeMatches(t, value));
        }
        return switch ((String) type) {
            case "null" -> value == null;
            case "string" -> value instanceof String;
            case "boolean" -> value instanceof Boolean;
            case "integer" -> value instanceof Integer || value instanceof Long || value instanceof java.math.BigInteger;
            case "number" -> value instanceof Number;
            case "array" -> value instanceof List<?>;
            case "object" -> value instanceof Map<?, ?>;
            default -> throw new IllegalArgumentException("unsupported type " + type);
        };
    }

    private static String describe(Object value) {
        return value == null ? "null" : value instanceof List<?> ? "array" : value instanceof Map<?, ?> ? "object"
                : value.getClass().getSimpleName() + " " + value;
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> resolve(Map<String, Object> schema) {
        Object ref = schema.get("$ref");
        if (ref == null) {
            return schema;
        }
        Object target = document;
        for (String part : ((String) ref).substring(2).split("/")) {
            target = ((Map<String, Object>) target).get(part);
            if (target == null) {
                throw new IllegalArgumentException("unresolved reference " + ref);
            }
        }
        return resolve((Map<String, Object>) target);
    }
}
