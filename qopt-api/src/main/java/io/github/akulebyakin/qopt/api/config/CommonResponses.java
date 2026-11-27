package io.github.akulebyakin.qopt.api.config;

import java.util.ArrayList;
import java.util.List;

import io.github.akulebyakin.qopt.api.ApiResponseTexts;
import io.github.akulebyakin.qopt.api.security.Allowed;
import io.github.akulebyakin.qopt.api.security.OpenToGuests;
import io.github.akulebyakin.qopt.api.security.Roles;
import io.github.akulebyakin.qopt.commons.reference.PlatformRole;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.media.Content;
import io.swagger.v3.oas.models.media.MediaType;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.responses.ApiResponse;
import io.swagger.v3.oas.models.responses.ApiResponses;

import org.springdoc.core.customizers.OperationCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.method.HandlerMethod;

/**
 * Responses that the platform sends for every operation of a kind, declared on each operation of the generated
 * document as in {@code docs/api/openapi.yaml} (issue #202), and the roles of each operation:
 * <ul>
 *   <li>406 {@code NOT_ACCEPTABLE} and 500 {@code INTERNAL}: every operation ({@code ApiExceptionHandler});</li>
 *   <li>400 {@code MALFORMED_REQUEST} and 415 {@code UNSUPPORTED_MEDIA_TYPE}: operations with a request body;</li>
 *   <li>422 {@code VALIDATION_FAILED}: operations with a body or a parameter (a path id that is not a number is a
 *       {@code FORMAT} field error);</li>
 *   <li>401 {@code UNAUTHENTICATED}: every operation; also those open to guests, because a refused bearer token is
 *       answered with 401 before the guest rule applies ({@code SecurityConfig#bearerSecurity});</li>
 *   <li>403: every operation; {@code FORBIDDEN} when a role of {@link Allowed} or the CSRF token of a
 *       state-changing request is missing, {@code ACCOUNT_DEACTIVATED} for a bearer token of a deactivated account,
 *       which also applies to the operations open to guests.</li>
 * </ul>
 * A response the controller already declares is kept. The extension {@value #ROLES_EXTENSION} lists who may call the
 * operation: role codes of {@link Allowed}, {@value #GUEST} for {@link OpenToGuests} and {@value #SCRIPT_CLIENT}
 * when any token of the experiment script client is enough; {@code OpenApiContractIT} compares it with the contract.
 */
@Configuration(proxyBeanMethods = false)
public class CommonResponses {

    static final String ROLES_EXTENSION = "x-qopt-roles";
    static final String GUEST = "GUEST";
    static final String SCRIPT_CLIENT = "SCRIPT_CLIENT";

    @Bean
    OperationCustomizer commonResponsesCustomizer() {
        return CommonResponses::customize;
    }

    static Operation customize(Operation operation, HandlerMethod handler) {
        ApiResponses responses = operation.getResponses() == null ? new ApiResponses() : operation.getResponses();
        operation.setResponses(responses);
        boolean body = operation.getRequestBody() != null;
        boolean parameters = operation.getParameters() != null && !operation.getParameters().isEmpty();
        Allowed allowed = handler.getMethodAnnotation(Allowed.class);

        responses.computeIfAbsent("401", status -> problem(ApiResponseTexts.UNAUTHORIZED));
        responses.computeIfAbsent("403", status -> problem(ApiResponseTexts.FORBIDDEN));
        if (body) {
            responses.computeIfAbsent("400", status -> problem(ApiResponseTexts.MALFORMED_REQUEST));
            responses.computeIfAbsent("415", status -> problem(ApiResponseTexts.UNSUPPORTED_MEDIA_TYPE));
        }
        if (body || parameters) {
            responses.computeIfAbsent("422", status -> problem(ApiResponseTexts.VALIDATION_FAILED));
        }
        responses.computeIfAbsent("406", status -> problem(ApiResponseTexts.NOT_ACCEPTABLE));
        responses.computeIfAbsent("500", status -> problem(ApiResponseTexts.INTERNAL_ERROR));

        operation.addExtension(ROLES_EXTENSION, roles(allowed, handler.hasMethodAnnotation(OpenToGuests.class)));
        return operation;
    }

    /** Who may call an operation, in the order of {@link PlatformRole}. */
    static List<String> roles(Allowed allowed, boolean openToGuests) {
        List<String> roles = new ArrayList<>();
        if (openToGuests) {
            roles.add(GUEST);
        }
        if (allowed != null) {
            allowed.value().roles().forEach(role -> roles.add(role.name()));
            if (allowed.value().authorities().contains(Roles.SCRIPT_CLIENT)) {
                roles.add(SCRIPT_CLIENT);
            }
        }
        return roles;
    }

    private static ApiResponse problem(String description) {
        return new ApiResponse().description(description).content(new Content().addMediaType(
                ApiResponseTexts.PROBLEM_JSON,
                new MediaType().schema(new Schema<>().$ref(ApiResponseTexts.PROBLEM_SCHEMA))));
    }
}
