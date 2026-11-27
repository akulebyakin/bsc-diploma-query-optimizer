package io.github.akulebyakin.qopt.api.contract;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;
import com.networknt.schema.JsonSchema;
import com.networknt.schema.JsonSchemaFactory;
import com.networknt.schema.SpecVersion;
import com.networknt.schema.ValidationMessage;

/**
 * {@code docs/api/openapi.yaml} as a JSON tree, for checking real responses against the schemas of the contract
 * (ADR 0031). Two checks per response: JSON Schema 2020-12 validation (types, required fields, nullability, enums,
 * limits) and a walk that reports properties the schema does not declare. Together they close the gap of openapi-diff,
 * which does not compare array item schemas of OpenAPI 3.1 documents.
 */
final class ContractDocument {

    static final Path FILE = Path.of("..", "docs", "api", "openapi.yaml");
    static final ObjectMapper YAML = new ObjectMapper(new YAMLFactory());

    private static final JsonSchemaFactory SCHEMAS = JsonSchemaFactory.getInstance(SpecVersion.VersionFlag.V202012);

    private final JsonNode root;
    private final Map<String, String> operations;

    private ContractDocument(JsonNode root) {
        this.root = root;
        this.operations = new java.util.HashMap<>();
        root.path("paths").fields().forEachRemaining(path -> path.getValue().fields().forEachRemaining(method -> {
            if (method.getValue().has("operationId")) {
                operations.put(method.getValue().get("operationId").asText(), path.getKey() + " " + method.getKey());
            }
        }));
    }

    static ContractDocument read() {
        try {
            return new ContractDocument(YAML.readTree(FILE.toFile()));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    JsonNode root() {
        return root;
    }

    /** The response object of an operation and status, with a shared response resolved. */
    JsonNode response(String operationId, String status) {
        String[] pathAndMethod = operations.get(operationId).split(" ");
        JsonNode response = root.path("paths").path(pathAndMethod[0]).path(pathAndMethod[1]).path("responses")
                .path(status);
        if (response.isMissingNode()) {
            throw new AssertionError(operationId + " does not document status " + status);
        }
        return resolve(response);
    }

    /** Problems of a body against the schema of the operation's response: validation messages and undeclared fields. */
    List<String> check(String operationId, String status, String mediaType, JsonNode body) {
        JsonNode content = response(operationId, status).path("content");
        if (body == null) {
            return content.isMissingNode() ? List.of() : List.of("the contract declares a body, the response has none");
        }
        JsonNode schema = content.path(mediaType).path("schema");
        if (schema.isMissingNode()) {
            return List.of("the contract declares no " + mediaType + " body for " + operationId + " " + status);
        }
        ObjectNode document = schema.deepCopy();
        document.put("$schema", "https://json-schema.org/draft/2020-12/schema");
        document.set("components", root.path("components").deepCopy());
        JsonSchema validator = SCHEMAS.getSchema(document);
        List<String> problems = new ArrayList<>();
        for (ValidationMessage message : validator.validate(body)) {
            problems.add(message.getMessage());
        }
        undeclared(schema, body, "$", problems);
        return problems;
    }

    private JsonNode resolve(JsonNode node) {
        JsonNode current = node;
        while (current.has("$ref")) {
            String ref = current.get("$ref").asText();
            if (!ref.startsWith("#/")) {
                throw new AssertionError("only local references can be resolved: " + ref);
            }
            current = root.at(ref.substring(1));
        }
        return current;
    }

    /** Reports properties of {@code value} that {@code schema} does not declare (also through allOf and oneOf). */
    private void undeclared(JsonNode schema, JsonNode value, String path, List<String> problems) {
        if (value == null || value.isNull()) {
            return;
        }
        if (value.isArray()) {
            JsonNode items = items(schema);
            if (items != null) {
                for (int i = 0; i < value.size(); i++) {
                    undeclared(items, value.get(i), path + "[" + i + "]", problems);
                }
            }
            return;
        }
        if (!value.isObject()) {
            return;
        }
        Map<String, JsonNode> properties = new java.util.LinkedHashMap<>();
        collectProperties(schema, properties);
        if (properties.isEmpty()) {
            return; // a free-form object
        }
        Iterator<Map.Entry<String, JsonNode>> fields = value.fields();
        while (fields.hasNext()) {
            Map.Entry<String, JsonNode> field = fields.next();
            JsonNode declared = properties.get(field.getKey());
            if (declared == null) {
                problems.add(path + "." + field.getKey() + ": not declared by the contract");
            } else {
                undeclared(declared, field.getValue(), path + "." + field.getKey(), problems);
            }
        }
    }

    private JsonNode items(JsonNode schema) {
        JsonNode resolved = resolve(schema);
        if (resolved.has("items")) {
            return resolved.get("items");
        }
        for (JsonNode variant : variants(resolved)) {
            JsonNode items = items(variant);
            if (items != null) {
                return items;
            }
        }
        return null;
    }

    private void collectProperties(JsonNode schema, Map<String, JsonNode> properties) {
        JsonNode resolved = resolve(schema);
        resolved.path("properties").fields().forEachRemaining(p -> properties.putIfAbsent(p.getKey(), p.getValue()));
        for (JsonNode variant : variants(resolved)) {
            collectProperties(variant, properties);
        }
    }

    private static Set<JsonNode> variants(JsonNode schema) {
        Set<JsonNode> variants = new LinkedHashSet<>();
        for (String keyword : List.of("allOf", "oneOf", "anyOf")) {
            schema.path(keyword).forEach(variants::add);
        }
        return variants;
    }
}
