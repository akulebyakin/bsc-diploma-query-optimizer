package io.github.akulebyakin.qopt.api.config;

import java.util.Arrays;
import java.util.List;

import io.github.akulebyakin.qopt.api.error.FieldErrorCode;
import io.github.akulebyakin.qopt.api.fixplan.service.PullRequestFailure;
import io.github.akulebyakin.qopt.api.fixplan.web.dto.PullRequest;
import io.github.akulebyakin.qopt.api.project.service.ConnectionState;
import io.github.akulebyakin.qopt.api.verification.web.dto.QueryLoadInfo;
import io.github.akulebyakin.qopt.api.verification.web.dto.RunSavingInfo;
import io.github.akulebyakin.qopt.commons.error.ErrorCode;
import io.github.akulebyakin.qopt.commons.reference.ProblemStatus;
import io.github.akulebyakin.qopt.commons.reference.ProblemType;
import io.github.akulebyakin.qopt.commons.reference.RecommendationKind;
import io.github.akulebyakin.qopt.commons.reference.RecommendationStatus;
import io.github.akulebyakin.qopt.commons.reference.VerdictCode;
import io.github.akulebyakin.qopt.commons.reference.VerificationStatus;
import io.swagger.v3.core.converter.ModelConverters;
import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.media.ArraySchema;
import io.swagger.v3.oas.models.media.DateTimeSchema;
import io.swagger.v3.oas.models.media.IntegerSchema;
import io.swagger.v3.oas.models.media.ObjectSchema;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.media.StringSchema;

import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;

/**
 * Shared schemas of {@code docs/api/openapi.yaml} that springdoc cannot derive from the DTOs and that the DTOs
 * reference by name (ADR 0021): the reference codes under their contract names ({@code ProblemType},
 * {@code ProblemStatus}, {@code Period}, {@code SuggestionKind}, {@code SuggestionStatus}, {@code Verdict},
 * {@code VerificationStatus}, {@code ConnectionState}; the Java enums of {@code qopt-service-commons} have database names, e.g.
 * {@link RecommendationKind}) and {@code Problem}, the RFC 9457 body of every error response, with the codes of
 * {@link ErrorCode} and {@link FieldErrorCode}. A schema that is already present is kept. One concern per customizer:
 * the notation is rewritten by {@link ContractShape}, shared responses are referenced by {@link SharedResponses}.
 */
@Configuration(proxyBeanMethods = false)
public class ContractSchemas {

    static final String COMPONENTS = "#/components/schemas/";

    @Bean
    @Order(Ordered.HIGHEST_PRECEDENCE)
    OpenApiCustomizer contractSchemaCustomizer() {
        return ContractSchemas::customize;
    }

    static void customize(OpenAPI openApi) {
        if (openApi.getComponents() == null) {
            openApi.setComponents(new Components());
        }
        Components components = openApi.getComponents();
        addIfAbsent(components, "ProblemType", codes(ProblemType.values()));
        addIfAbsent(components, "ProblemStatus", codes(ProblemStatus.values()));
        addIfAbsent(components, "Period", new StringSchema()._enum(List.of("24h", "7d", "30d"))._default("24h"));
        addIfAbsent(components, "SuggestionKind", codes(RecommendationKind.values()));
        addIfAbsent(components, "SuggestionStatus", codes(RecommendationStatus.values())
                .description("UNVERIFIED = \"Not tested\", VERIFIED = \"Tested\""));
        addIfAbsent(components, "Verdict", codes(VerdictCode.values()));
        addIfAbsent(components, "VerificationStatus", codes(VerificationStatus.values()));
        addIfAbsent(components, "ConnectionState", codes(ConnectionState.values()));
        addIfAbsent(components, "Problem", problem());
        // referenced as "or null" only, which springdoc does not follow
        addIfAbsent(components, "RunSaving", ModelConverters.getInstance(true).read(RunSavingInfo.class).get("RunSaving"));
        addIfAbsent(components, "QueryLoad", ModelConverters.getInstance(true).read(QueryLoadInfo.class).get("QueryLoad"));
        ModelConverters.getInstance(true).readAll(PullRequest.class)
                .forEach((name, schema) -> addIfAbsent(components, name, schema));
        addIfAbsent(components, "PullRequestFailure", codes(PullRequestFailure.values()));
    }

    /** Schema {@code Problem} of the contract. */
    @SuppressWarnings("rawtypes")
    static Schema<?> problem() {
        Schema fieldError = new ObjectSchema()
                .addProperty("field", new StringSchema())
                .addProperty("code", codes(FieldErrorCode.values()));
        fieldError.setRequired(List.of("field", "code"));
        Schema<?> problem = new ObjectSchema()
                .description("RFC 9457 Problem Details with a stable code")
                .addProperty("type", new StringSchema())
                .addProperty("title", new StringSchema())
                .addProperty("status", new IntegerSchema().format(null))
                .addProperty("code", codes(ErrorCode.values()))
                .addProperty("detail", new StringSchema())
                .addProperty("instance", new StringSchema())
                .addProperty("reference", new StringSchema()
                        .description("Reference shown on SCR-14 ERR-19, e.g. 7F3A-21C9"))
                .addProperty("fieldErrors", new ArraySchema().items(fieldError))
                .addProperty("runningVerificationId", new IntegerSchema().format("int64"))
                .addProperty("scenarioErrors", new ArraySchema().items(new StringSchema()))
                .addProperty("decidedBy", new StringSchema())
                .addProperty("maxBytes", new IntegerSchema().format("int64"))
                .addProperty("offset", new IntegerSchema().format("int64"))
                .addProperty("decidedAt", new DateTimeSchema())
                .addProperty("currentStatus", new Schema<>().$ref(COMPONENTS + "SuggestionStatus"))
                .addProperty("projectName", new StringSchema())
                .addProperty("reason", reason())
                .addProperty("retryAfterSeconds", new IntegerSchema().format("int64").minimum(java.math.BigDecimal.ONE));
        problem.setRequired(List.of("status", "code"));
        return problem;
    }

    /** {@code reason} of 422 ASSISTANT_INPUT_REFUSED (ADR 0046). */
    private static StringSchema reason() {
        StringSchema schema = new StringSchema();
        schema.setEnum(List.of("PROMPT_INJECTION")); // InputGuard.INJECTION
        return schema;
    }

    private static StringSchema codes(Enum<?>[] values) {
        StringSchema schema = new StringSchema();
        schema.setEnum(Arrays.stream(values).map(Enum::name).toList());
        return schema;
    }

    private static void addIfAbsent(Components components, String name, Schema<?> schema) {
        if (components.getSchemas() == null || !components.getSchemas().containsKey(name)) {
            components.addSchemas(name, schema);
        }
    }
}
