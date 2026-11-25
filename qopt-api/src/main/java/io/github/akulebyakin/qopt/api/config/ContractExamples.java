package io.github.akulebyakin.qopt.api.config;

import java.util.List;
import java.util.Map;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.media.Content;
import io.swagger.v3.oas.models.media.MediaType;
import io.swagger.v3.oas.models.responses.ApiResponse;

import io.github.akulebyakin.qopt.api.ApiResponseTexts;

import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * The examples and shared responses of {@code docs/api/openapi.yaml} on the generated document (ADR 0021):
 * openapi-diff compares media type examples, and springdoc annotations can only produce named {@code examples}.
 * Request examples are set per operation ID. A response whose description is that of a shared response of the
 * contract ({@code Unauthorized}, {@code Forbidden}, {@code NotFound}, {@code ValidationFailed}) becomes a reference
 * to that response in {@code components/responses}, as in the contract.
 */
@Configuration(proxyBeanMethods = false)
public class ContractExamples {

    static final Map<String, Object> VALIDATION_FAILED = Map.of("type", "about:blank",
            "title", "Unprocessable Content", "status", 422, "code", "VALIDATION_FAILED",
            "fieldErrors", List.of(Map.of("field", "name", "code", "REQUIRED")));

    /** Request body example per operation ID. */
    static final Map<String, Object> REQUESTS = Map.of(
            "startVerification", Map.of("snapshotId", 1, "workloadId", "GET /owners|24h", "repetitions", 10),
            "cancelVerification", Map.of("status", "CANCELLED"),
            "decide", Map.of("decision", "REJECT", "reason", "Batch size 20 loads too many rows on the vets page.",
                    "expectedStatus", "VERIFIED"));

    /** Response example per operation ID and status. */
    static final Map<String, Map<String, Object>> RESPONSES = Map.of(
            "cancelVerification", Map.of("409", Map.of("type", "about:blank", "title", "Conflict", "status", 409,
                    "code", "VERIFICATION_NOT_CANCELLABLE")),
            "decide", Map.of("409", Map.of("type", "about:blank", "title", "Conflict", "status", 409,
                    "code", "DECISION_CONFLICT", "decidedBy", "A. P.", "decidedAt", "2026-11-24T10:41:00Z",
                    "currentStatus", "ACCEPTED")));

    /** Shared responses of the contract by name, identified by their description. */
    static final Map<String, String> SHARED = Map.of(
            "Unauthorized", ApiResponseTexts.UNAUTHORIZED,
            "Forbidden", ApiResponseTexts.FORBIDDEN,
            "NotFound", ApiResponseTexts.NOT_FOUND,
            "ValidationFailed", ApiResponseTexts.VALIDATION_FAILED);

    @Bean
    OpenApiCustomizer contractExampleCustomizer() {
        return ContractExamples::customize;
    }

    static void customize(OpenAPI openApi) {
        if (openApi.getPaths() == null) {
            return;
        }
        openApi.getPaths().values().forEach(item -> item.readOperations().forEach(ContractExamples::customize));
        openApi.getPaths().values().forEach(item -> item.readOperations().forEach(operation ->
                shareResponses(openApi, operation)));
    }

    /** Replaces responses with a shared description by a reference to the shared response. */
    static void shareResponses(OpenAPI openApi, Operation operation) {
        if (operation.getResponses() == null) {
            return;
        }
        operation.getResponses().replaceAll((status, response) -> {
            for (Map.Entry<String, String> shared : SHARED.entrySet()) {
                if (shared.getValue().equals(response.getDescription())) {
                    if (openApi.getComponents().getResponses() == null
                            || !openApi.getComponents().getResponses().containsKey(shared.getKey())) {
                        openApi.getComponents().addResponses(shared.getKey(), response);
                    }
                    return new ApiResponse().$ref("#/components/responses/" + shared.getKey());
                }
            }
            return response;
        });
    }

    static void customize(Operation operation) {
        Object request = REQUESTS.get(operation.getOperationId());
        if (request != null && operation.getRequestBody() != null) {
            setExample(operation.getRequestBody().getContent(), request);
        }
        if (operation.getResponses() == null) {
            return;
        }
        Map<String, Object> responses = RESPONSES.getOrDefault(operation.getOperationId(), Map.of());
        operation.getResponses().forEach((status, response) -> {
            if (responses.containsKey(status)) {
                setExample(response.getContent(), responses.get(status));
            } else if (isValidationFailed(response)) {
                setExample(response.getContent(), VALIDATION_FAILED);
            }
        });
    }

    private static boolean isValidationFailed(ApiResponse response) {
        return ApiResponseTexts.VALIDATION_FAILED.equals(response.getDescription());
    }

    private static void setExample(Content content, Object example) {
        if (content != null) {
            content.values().forEach((MediaType mediaType) -> mediaType.setExample(example));
        }
    }
}
