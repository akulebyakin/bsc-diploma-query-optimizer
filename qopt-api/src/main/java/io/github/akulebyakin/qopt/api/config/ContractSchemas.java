package io.github.akulebyakin.qopt.api.config;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import io.github.akulebyakin.qopt.api.error.FieldErrorCode;
import io.github.akulebyakin.qopt.commons.error.ErrorCode;
import io.github.akulebyakin.qopt.commons.reference.RecommendationKind;
import io.github.akulebyakin.qopt.commons.reference.RecommendationStatus;
import io.github.akulebyakin.qopt.commons.reference.VerdictCode;
import io.github.akulebyakin.qopt.commons.reference.VerificationStatus;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.PathItem;
import io.swagger.v3.oas.models.media.ArraySchema;
import io.swagger.v3.oas.models.media.DateTimeSchema;
import io.swagger.v3.oas.models.media.IntegerSchema;
import io.swagger.v3.oas.models.media.ObjectSchema;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.media.StringSchema;
import io.swagger.v3.oas.models.parameters.Parameter;

import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Shared schemas of {@code docs/api/openapi.yaml} that springdoc cannot derive from the DTOs (ADR 0021):
 * <ul>
 *   <li>the reference enums {@code VerificationStatus}, {@code Verdict}, {@code SuggestionStatus} and
 *       {@code SuggestionKind} (codes of the {@code qopt-service-commons} enums), referenced by name from the DTOs;</li>
 *   <li>{@code Problem}, the RFC 9457 body of every error response, with the codes of {@link ErrorCode} and
 *       {@link FieldErrorCode};</li>
 *   <li>the contract's style: path parameters on the path item, not on each operation, and integers and numbers
 *       without {@code format: int32} or {@code double} (the contract writes {@code int64} where it means it and no
 *       format otherwise);</li>
 *   <li>schema {@code Suggestion} as the contract composes it: {@code allOf} of {@code SuggestionSummary} and the
 *       detail properties ({@link #composeSuggestion});</li>
 *   <li>"reference or null": a DTO property that references {@code #/components/schemas/Nullable<Name>} becomes
 *       {@code oneOf: [{$ref: <Name>}, {type: 'null'}]}, as the contract writes a nullable enum.</li>
 * </ul>
 * Schemas already present (added by another feature) are kept.
 */
@Configuration(proxyBeanMethods = false)
public class ContractSchemas {

    static final String COMPONENTS = "#/components/schemas/";
    static final String NULLABLE_PREFIX = "Nullable";

    @Bean
    OpenApiCustomizer contractSchemaCustomizer() {
        return ContractSchemas::customize;
    }

    static void customize(OpenAPI openApi) {
        if (openApi.getComponents() == null) {
            return;
        }
        addEnum(openApi, "VerificationStatus", VerificationStatus.values());
        addEnum(openApi, "Verdict", VerdictCode.values());
        addEnum(openApi, "SuggestionStatus", RecommendationStatus.values());
        openApi.getComponents().getSchemas().get("SuggestionStatus")
                .setDescription("UNVERIFIED = \"Not tested\", VERIFIED = \"Tested\"");
        addEnum(openApi, "SuggestionKind", RecommendationKind.values());
        if (!openApi.getComponents().getSchemas().containsKey("Problem")) {
            openApi.getComponents().addSchemas("Problem", problem());
        }
        Map<String, Schema> schemas = openApi.getComponents().getSchemas();
        if (schemas == null) {
            return;
        }
        for (Schema<?> schema : schemas.values()) {
            rewriteNullableReferences(schema);
        }
        composeSuggestion(openApi);
        Map<Schema<?>, Boolean> seen = new IdentityHashMap<>();
        schemas.values().forEach(schema -> withoutInt32(schema, seen));
        if (openApi.getPaths() != null) {
            openApi.getPaths().values().forEach(item -> {
                pathParametersOnPathItem(item);
                if (item.getParameters() != null) {
                    item.getParameters().forEach(p -> withoutInt32(p.getSchema(), seen));
                }
                item.readOperations().forEach(operation -> {
                    if (operation.getParameters() != null) {
                        operation.getParameters().forEach(p -> withoutInt32(p.getSchema(), seen));
                    }
                });
            });
        }
        schemas.keySet().removeIf(name -> name.startsWith(NULLABLE_PREFIX)
                && Set.of("Verdict", "SuggestionStatus").contains(name.substring(NULLABLE_PREFIX.length())));
    }

    /** Schema {@code Problem} of the contract. */
    @SuppressWarnings("rawtypes")
    static Schema<?> problem() {
        Schema fieldError = new ObjectSchema()
                .addProperty("field", new StringSchema())
                .addProperty("code", new StringSchema()._enum(names(FieldErrorCode.values())));
        fieldError.setRequired(List.of("field", "code"));
        Schema<?> problem = new ObjectSchema()
                .description("RFC 9457 Problem Details with a stable code")
                .addProperty("type", new StringSchema())
                .addProperty("title", new StringSchema())
                .addProperty("status", new IntegerSchema().format(null))
                .addProperty("code", new StringSchema()._enum(names(ErrorCode.values())))
                .addProperty("detail", new StringSchema())
                .addProperty("reference", new StringSchema()
                        .description("Reference shown on SCR-14 ERR-19, e.g. 7F3A-21C9"))
                .addProperty("fieldErrors", new ArraySchema().items(fieldError))
                .addProperty("runningVerificationId", new IntegerSchema().format("int64"))
                .addProperty("decidedBy", new StringSchema())
                .addProperty("decidedAt", new DateTimeSchema())
                .addProperty("currentStatus", new Schema<>().$ref(COMPONENTS + "SuggestionStatus"))
                .addProperty("projectName", new StringSchema());
        problem.setRequired(List.of("status", "code"));
        return problem;
    }

    private static List<String> names(Enum<?>[] values) {
        return Arrays.stream(values).map(Enum::name).toList();
    }

    private static void addEnum(OpenAPI openApi, String name, Enum<?>[] values) {
        if (openApi.getComponents().getSchemas() == null || !openApi.getComponents().getSchemas().containsKey(name)) {
            openApi.getComponents().addSchemas(name,
                    new StringSchema()._enum(names(values)));
        }
    }

    /** Generated name of the suggestion inside a verification result ({@code SuggestionInfo}). */
    static final String RESULT_SUGGESTION = "VerificationResultSuggestion";
    static final List<String> SUMMARY_PROPERTIES = List.of("id", "problemId", "problemTitle", "kind", "status", "title",
            "verdict", "speedup", "lastVerificationId", "lastTestedAt");

    /**
     * Replaces the flat {@value #RESULT_SUGGESTION} by the contract's {@code Suggestion}: {@code allOf} of
     * {@code SuggestionSummary} (the first properties) and an object with the detail properties. A {@code Suggestion}
     * or {@code SuggestionSummary} generated by the suggestion feature is kept and referenced instead.
     */
    @SuppressWarnings({"rawtypes", "unchecked"})
    static void composeSuggestion(OpenAPI openApi) {
        Map<String, Schema> schemas = openApi.getComponents().getSchemas();
        Schema<?> flat = schemas.remove(RESULT_SUGGESTION);
        if (flat == null) {
            return;
        }
        if (!schemas.containsKey("Suggestion")) {
            List<String> required = flat.getRequired() == null ? List.of() : flat.getRequired();
            Schema summary = new ObjectSchema();
            Schema detail = new ObjectSchema();
            flat.getProperties().forEach((name, property) ->
                    (SUMMARY_PROPERTIES.contains(name) ? summary : detail).addProperty(name, property));
            summary.setRequired(required.stream().filter(SUMMARY_PROPERTIES::contains).toList());
            detail.setRequired(required.stream().filter(r -> !SUMMARY_PROPERTIES.contains(r)).toList());
            schemas.putIfAbsent("SuggestionSummary", summary);
            Schema suggestion = new Schema<>();
            suggestion.setAllOf(List.of(new Schema<>().$ref(COMPONENTS + "SuggestionSummary"), detail));
            schemas.put("Suggestion", suggestion);
        }
        for (Schema<?> schema : schemas.values()) {
            if (schema.getProperties() != null) {
                schema.getProperties().replaceAll((name, property) ->
                        (COMPONENTS + RESULT_SUGGESTION).equals(property.get$ref())
                                ? new Schema<>().$ref(COMPONENTS + "Suggestion") : property);
            }
        }
    }

    /** Moves the path parameters of the operations to the path item, once per name (contract style). */
    static void pathParametersOnPathItem(PathItem item) {
        List<Parameter> shared = new ArrayList<>(item.getParameters() == null ? List.of() : item.getParameters());
        for (Operation operation : item.readOperations()) {
            if (operation.getParameters() == null) {
                continue;
            }
            List<Parameter> own = new ArrayList<>();
            for (Parameter parameter : operation.getParameters()) {
                if ("path".equals(parameter.getIn())) {
                    if (shared.stream().noneMatch(p -> p.getName().equals(parameter.getName()))) {
                        shared.add(parameter);
                    }
                } else {
                    own.add(parameter);
                }
            }
            operation.setParameters(own.isEmpty() ? null : own);
        }
        item.setParameters(shared.isEmpty() ? null : shared);
    }

    /**
     * Removes {@code format: int32} and {@code format: double} from the schema and everything nested in it, and turns
     * the text default of a number ({@code @Schema(defaultValue)}) into a number.
     */
    @SuppressWarnings({"rawtypes", "unchecked"})
    static void withoutInt32(Schema<?> schema, Map<Schema<?>, Boolean> seen) {
        if (schema == null || seen.put(schema, Boolean.TRUE) != null) {
            return;
        }
        if ("int32".equals(schema.getFormat()) || "double".equals(schema.getFormat())) {
            schema.setFormat(null);
        }
        if (schema.getDefault() instanceof String text && schema.getTypes() != null
                && schema.getTypes().contains("number")) {
            ((Schema) schema).setDefault(new java.math.BigDecimal(text));
        }
        if (schema.getProperties() != null) {
            ((Map<String, Schema>) (Map) schema.getProperties()).values().forEach(p -> withoutInt32(p, seen));
        }
        withoutInt32(schema.getItems(), seen);
        for (List<Schema> composed : Arrays.asList(schema.getOneOf(), schema.getAllOf(), schema.getAnyOf())) {
            if (composed != null) {
                composed.forEach(c -> withoutInt32(c, seen));
            }
        }
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    static void rewriteNullableReferences(Schema<?> schema) {
        Map<String, Schema> properties = schema.getProperties();
        if (properties == null) {
            return;
        }
        properties.replaceAll((name, property) -> {
            String ref = property.get$ref();
            if (ref == null || !ref.startsWith(COMPONENTS + NULLABLE_PREFIX)) {
                return property;
            }
            String target = ref.substring((COMPONENTS + NULLABLE_PREFIX).length());
            Schema nullType = new Schema<>();
            nullType.addType("null");
            Schema nullable = new Schema<>();
            nullable.setOneOf(List.of(new Schema<>().$ref(COMPONENTS + target), nullType));
            return nullable;
        });
    }
}
