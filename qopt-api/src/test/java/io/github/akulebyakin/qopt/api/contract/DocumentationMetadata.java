package io.github.akulebyakin.qopt.api.contract;

import java.util.Collection;
import java.util.IdentityHashMap;
import java.util.Map;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.PathItem;
import io.swagger.v3.oas.models.headers.Header;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.media.Content;
import io.swagger.v3.oas.models.media.MediaType;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.parameters.Parameter;
import io.swagger.v3.oas.models.parameters.RequestBody;
import io.swagger.v3.oas.models.responses.ApiResponse;
import io.swagger.v3.oas.models.security.SecurityScheme;

/**
 * Removes documentation-only metadata from a parsed OpenAPI document before {@code OpenApiContractIT} compares it
 * (ADR 0031): titles, summaries, descriptions, examples, external documentation and {@code x-} extensions. What a
 * client depends on stays: paths, operations and their IDs, parameters, schemas with types, formats, constraints,
 * enums, required fields and defaults, request bodies, media types, status codes, headers and security.
 *
 * <p>The texts and examples are written once, in {@code docs/api/openapi.yaml}. Comparing them with the generated
 * document would need a second copy of every text in Java that adds no check of behaviour; the examples are checked
 * against real responses by {@code ApiExamplesIT} instead.
 */
final class DocumentationMetadata {

    private final Map<Object, Boolean> seen = new IdentityHashMap<>();

    private DocumentationMetadata() {
    }

    /** Strips the metadata in place and returns the same document. */
    static OpenAPI strip(OpenAPI api) {
        new DocumentationMetadata().document(api);
        return api;
    }

    private void document(OpenAPI api) {
        api.setInfo(new Info().title("").version(""));
        api.setTags(null);
        api.setExternalDocs(null);
        api.setExtensions(null);
        if (api.getServers() != null) {
            api.getServers().forEach(server -> server.setDescription(null));
        }
        if (api.getPaths() != null) {
            api.getPaths().values().forEach(this::pathItem);
            api.getPaths().setExtensions(null);
        }
        Components components = api.getComponents();
        if (components != null) {
            components.setExamples(null);
            components.setExtensions(null);
            each(components.getSchemas(), this::schema);
            each(components.getParameters(), this::parameter);
            each(components.getResponses(), this::response);
            each(components.getRequestBodies(), this::requestBody);
            each(components.getHeaders(), this::header);
            each(components.getSecuritySchemes(), this::securityScheme);
        }
    }

    private void pathItem(PathItem item) {
        item.setSummary(null);
        item.setDescription(null);
        item.setExtensions(null);
        each(item.getParameters(), this::parameter);
        item.readOperations().forEach(this::operation);
    }

    private void operation(Operation operation) {
        operation.setSummary(null);
        operation.setDescription(null);
        operation.setTags(null);
        operation.setExternalDocs(null);
        operation.setExtensions(null);
        each(operation.getParameters(), this::parameter);
        if (operation.getRequestBody() != null) {
            requestBody(operation.getRequestBody());
        }
        if (operation.getResponses() != null) {
            each(operation.getResponses(), this::response);
            operation.getResponses().setExtensions(null);
        }
    }

    private void parameter(Parameter parameter) {
        parameter.setDescription(null);
        parameter.setExample(null);
        parameter.setExamples(null);
        parameter.setExtensions(null);
        schema(parameter.getSchema());
        content(parameter.getContent());
    }

    private void requestBody(RequestBody body) {
        body.setDescription(null);
        body.setExtensions(null);
        content(body.getContent());
    }

    private void response(ApiResponse response) {
        // required by OpenAPI, so emptied rather than removed
        response.setDescription(response.get$ref() == null ? "" : null);
        response.setExtensions(null);
        response.setLinks(null);
        each(response.getHeaders(), this::header);
        content(response.getContent());
    }

    private void header(Header header) {
        header.setDescription(null);
        header.setExample(null);
        header.setExamples(null);
        header.setExtensions(null);
        schema(header.getSchema());
        content(header.getContent());
    }

    private void securityScheme(SecurityScheme scheme) {
        scheme.setDescription(null);
        scheme.setExtensions(null);
    }

    private void content(Content content) {
        if (content != null) {
            content.values().forEach(this::mediaType);
        }
    }

    private void mediaType(MediaType mediaType) {
        mediaType.setExample(null);
        mediaType.setExamples(null);
        mediaType.setExtensions(null);
        schema(mediaType.getSchema());
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private void schema(Schema schema) {
        if (schema == null || seen.put(schema, Boolean.TRUE) != null) {
            return;
        }
        schema.setTitle(null);
        schema.setDescription(null);
        schema.setExample(null);
        schema.setExamples(null);
        schema.setExternalDocs(null);
        schema.setExtensions(null);
        each((Map<String, Schema>) schema.getProperties(), this::schema);
        schema(schema.getItems());
        schema(schema.getNot());
        if (schema.getAdditionalProperties() instanceof Schema additional) {
            schema(additional);
        }
        each((Collection<Schema>) schema.getAllOf(), this::schema);
        each((Collection<Schema>) schema.getAnyOf(), this::schema);
        each((Collection<Schema>) schema.getOneOf(), this::schema);
        each((Collection<Schema>) schema.getPrefixItems(), this::schema);
    }

    private static <T> void each(Map<String, T> values, java.util.function.Consumer<T> action) {
        if (values != null) {
            values.values().forEach(action);
        }
    }

    private static <T> void each(Collection<T> values, java.util.function.Consumer<T> action) {
        if (values != null) {
            values.forEach(action);
        }
    }
}
