package io.github.akulebyakin.qopt.api.config;

import java.util.Map;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.responses.ApiResponse;

import io.github.akulebyakin.qopt.api.ApiResponseTexts;

import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * The shared responses of {@code docs/api/openapi.yaml} on the generated document (ADR 0021): a response whose
 * description is that of a shared response of the contract ({@link #SHARED}) becomes a reference to that response in {@code components/responses},
 * as in the contract. Examples and texts are written only in the contract file (ADR 0031); the description serves
 * here as a marker.
 */
@Configuration(proxyBeanMethods = false)
public class SharedResponses {

    /** Shared responses of the contract by name, identified by their description. */
    static final Map<String, String> SHARED = Map.of(
            "Unauthorized", ApiResponseTexts.UNAUTHORIZED,
            "Forbidden", ApiResponseTexts.FORBIDDEN,
            "NotFound", ApiResponseTexts.NOT_FOUND,
            "ValidationFailed", ApiResponseTexts.VALIDATION_FAILED,
            "MalformedRequest", ApiResponseTexts.MALFORMED_REQUEST,
            "NotAcceptable", ApiResponseTexts.NOT_ACCEPTABLE,
            "UnsupportedMediaType", ApiResponseTexts.UNSUPPORTED_MEDIA_TYPE,
            "InternalError", ApiResponseTexts.INTERNAL_ERROR);

    @Bean
    OpenApiCustomizer sharedResponsesCustomizer() {
        return SharedResponses::customize;
    }

    static void customize(OpenAPI openApi) {
        if (openApi.getPaths() == null) {
            return;
        }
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
}
