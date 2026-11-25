package io.github.akulebyakin.qopt.api.config;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.PathItem;
import io.swagger.v3.oas.models.media.ObjectSchema;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.parameters.Parameter;

import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;

/**
 * Brings the document springdoc generates into the notation of {@code docs/api/openapi.yaml} without changing what it
 * means, so that {@code OpenApiContractIT} compares content and not notation (ADR 0021):
 * <ul>
 *   <li>path parameters are declared on the path item, not on each operation;</li>
 *   <li>"reference or null": a property that references {@code #/components/schemas/Nullable<Name>} becomes
 *       {@code oneOf: [{$ref: <Name>}, {type: 'null'}]};</li>
 *   <li>integers and numbers carry no {@code format: int32} or {@code double} (the contract writes {@code int64} where
 *       it means it and no format otherwise), and a text default of a number becomes a number;</li>
 *   <li>{@code minLength: 0}, which {@code @Size(max = n)} adds, and {@code maxLength: 2147483647}, which
 *       {@code @Size(min = n)} adds, are dropped; they allow every string;</li>
 *   <li>a DTO that repeats all fields of another schema becomes {@code allOf} of that schema and its own fields
 *       ({@link #COMPOSITES}), the contract's notation for "summary plus details"; a missing base field is an error;
 *       </li>
 *   <li>the suggestion inside a verification result ({@value #RESULT_SUGGESTION}) is the contract's
 *       {@code Suggestion} and is referenced as such.</li>
 * </ul>
 * Runs after the customizers that add schemas.
 */
@Configuration(proxyBeanMethods = false)
public class ContractShape {

    static final String COMPONENTS = "#/components/schemas/";
    static final String NULLABLE_PREFIX = "Nullable";
    /** Generated name of the suggestion inside a verification result (DTO {@code SuggestionInfo}). */
    static final String RESULT_SUGGESTION = "VerificationResultSuggestion";

    /** Composite schema → base schema whose fields it repeats ({@code allOf} in the contract). */
    static final Map<String, String> COMPOSITES = Map.of(
            "ProblemDetail", "ProblemSummary",
            "Suggestion", "SuggestionSummary");

    @Bean
    @Order(Ordered.LOWEST_PRECEDENCE)
    OpenApiCustomizer contractShapeCustomizer() {
        return ContractShape::apply;
    }

    @SuppressWarnings("rawtypes")
    static void apply(OpenAPI openApi) {
        Map<Schema<?>, Boolean> seen = new IdentityHashMap<>();
        if (openApi.getPaths() != null) {
            openApi.getPaths().values().forEach(item -> {
                pathParametersOnPathItem(item);
                if (item.getParameters() != null) {
                    item.getParameters().forEach(p -> withoutFormats(p.getSchema(), seen));
                }
                item.readOperations().stream().filter(operation -> operation.getParameters() != null)
                        .forEach(operation -> operation.getParameters().forEach(p -> withoutFormats(p.getSchema(),
                                seen)));
            });
        }
        if (openApi.getComponents() == null || openApi.getComponents().getSchemas() == null) {
            return;
        }
        Map<String, Schema> schemas = openApi.getComponents().getSchemas();
        schemas.values().forEach(ContractShape::rewriteNullableReferences);
        schemas.keySet().removeIf(name -> name.startsWith(NULLABLE_PREFIX)
                && schemas.containsKey(name.substring(NULLABLE_PREFIX.length())));
        redirectResultSuggestion(schemas);
        schemas.values().forEach(schema -> withoutFormats(schema, seen));
        COMPOSITES.forEach((composite, base) -> compose(schemas, composite, base));
    }

    /** Moves the path parameters of the operations to the path item, once per name. */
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

    /** {@code $ref: Nullable<Name>} → {@code oneOf: [{$ref: <Name>}, {type: 'null'}]}, in the properties of a schema. */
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
            Schema nullType = new Schema<>();
            nullType.addType("null");
            Schema nullable = new Schema<>();
            nullable.setOneOf(List.of(new Schema<>().$ref(COMPONENTS + ref.substring((COMPONENTS
                    + NULLABLE_PREFIX).length())), nullType));
            return nullable;
        });
    }

    /**
     * Removes {@code format: int32} and {@code format: double} and {@code minLength: 0} from the schema and everything
     * nested in it, and turns the text default of a number ({@code @Schema(defaultValue)}) into a number.
     */
    @SuppressWarnings({"rawtypes", "unchecked"})
    static void withoutFormats(Schema<?> schema, Map<Schema<?>, Boolean> seen) {
        if (schema == null || seen.put(schema, Boolean.TRUE) != null) {
            return;
        }
        if ("int32".equals(schema.getFormat()) || "double".equals(schema.getFormat())) {
            schema.setFormat(null);
        }
        if (Integer.valueOf(0).equals(schema.getMinLength())) {
            schema.setMinLength(null);
        }
        if (Integer.valueOf(Integer.MAX_VALUE).equals(schema.getMaxLength())) {
            schema.setMaxLength(null);
        }
        if (schema.getDefault() instanceof String text && schema.getTypes() != null
                && schema.getTypes().contains("number")) {
            ((Schema) schema).setDefault(new BigDecimal(text));
        }
        if (schema.getProperties() != null) {
            ((Map<String, Schema>) (Map) schema.getProperties()).values().forEach(p -> withoutFormats(p, seen));
        }
        withoutFormats(schema.getItems(), seen);
        for (List<Schema> composed : Arrays.asList(schema.getOneOf(), schema.getAllOf(), schema.getAnyOf())) {
            if (composed != null) {
                composed.forEach(c -> withoutFormats(c, seen));
            }
        }
    }

    /** Drops {@value #RESULT_SUGGESTION} and points its references to {@code Suggestion}, if that schema exists. */
    @SuppressWarnings({"rawtypes", "unchecked"})
    static void redirectResultSuggestion(Map<String, Schema> schemas) {
        if (!schemas.containsKey("Suggestion") || schemas.remove(RESULT_SUGGESTION) == null) {
            return;
        }
        for (Schema<?> schema : schemas.values()) {
            if (schema.getProperties() != null) {
                schema.getProperties().replaceAll((name, property) ->
                        (COMPONENTS + RESULT_SUGGESTION).equals(property.get$ref())
                                ? new Schema<>().$ref(COMPONENTS + "Suggestion") : property);
            }
        }
    }

    /** Rewrites {@code composite} as {@code allOf: [{$ref: base}, {type: object, its own fields}]}. */
    @SuppressWarnings({"rawtypes", "unchecked"})
    static void compose(Map<String, Schema> schemas, String composite, String base) {
        Schema whole = schemas.get(composite);
        Schema parent = schemas.get(base);
        if (whole == null || parent == null || whole.getProperties() == null) {
            return;
        }
        Map<String, Schema> own = new LinkedHashMap<>(whole.getProperties());
        for (Object name : parent.getProperties().keySet()) {
            if (own.remove(name) == null) {
                throw new IllegalStateException(composite + " lacks the field " + name + " of " + base);
            }
        }
        List<String> required = new ArrayList<>(whole.getRequired() == null ? List.of() : whole.getRequired());
        if (parent.getRequired() != null) {
            required.removeAll(parent.getRequired());
        }
        Schema<Object> details = new ObjectSchema();
        details.setProperties(own);
        details.setRequired(required.isEmpty() ? null : required);
        Schema<Object> composed = new Schema<>();
        composed.setDescription(whole.getDescription());
        composed.setAllOf(List.of(new Schema<>().$ref(COMPONENTS + base), details));
        schemas.put(composite, composed);
    }
}
