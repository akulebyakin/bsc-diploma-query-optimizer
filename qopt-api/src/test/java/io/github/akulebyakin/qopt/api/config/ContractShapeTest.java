package io.github.akulebyakin.qopt.api.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.Paths;
import io.swagger.v3.oas.models.media.IntegerSchema;
import io.swagger.v3.oas.models.media.NumberSchema;
import io.swagger.v3.oas.models.media.ObjectSchema;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.media.StringSchema;

import org.junit.jupiter.api.Test;

/** The notation changes of {@link ContractShape} keep the meaning of the generated document. */
class ContractShapeTest {

    @Test
    @SuppressWarnings("rawtypes")
    void zeroMinLengthGoesAndOtherConstraintsStay() {
        Schema<?> reason = new StringSchema().minLength(0).maxLength(500);
        Schema<?> name = new StringSchema().minLength(1).maxLength(Integer.MAX_VALUE);
        Map<String, Schema> schemas = new LinkedHashMap<>();
        schemas.put("Dto", new ObjectSchema().addProperty("reason", reason).addProperty("name", name));
        OpenAPI api = new OpenAPI().components(new Components().schemas(schemas));

        ContractShape.apply(api);

        assertThat(reason.getMinLength()).isNull();
        assertThat(reason.getMaxLength()).isEqualTo(500);
        assertThat(name.getMinLength()).isEqualTo(1);
        assertThat(name.getMaxLength()).as("@Size(min = n) alone").isNull();
    }

    @Test
    @SuppressWarnings("rawtypes")
    void aNumberDefaultGivenAsTextBecomesANumber() {
        Schema<?> limit = new NumberSchema();
        limit.setDefault("0.1");
        Map<String, Schema> schemas = new LinkedHashMap<>();
        schemas.put("Dto", new ObjectSchema().addProperty("limit", limit));

        ContractShape.apply(new OpenAPI().components(new Components().schemas(schemas)));

        assertThat(limit.getDefault()).isEqualTo(new BigDecimal("0.1"));
    }

    @Test
    @SuppressWarnings("rawtypes")
    void aDtoThatRepeatsTheSummaryBecomesAllOf() {
        Map<String, Schema> schemas = new LinkedHashMap<>();
        schemas.put("SuggestionSummary", new ObjectSchema().addProperty("id", new IntegerSchema())
                .required(List.of("id")));
        schemas.put("Suggestion", new ObjectSchema().addProperty("id", new IntegerSchema())
                .addProperty("change", new StringSchema()).required(List.of("id", "change")));

        ContractShape.compose(schemas, "Suggestion", "SuggestionSummary");

        Schema composed = schemas.get("Suggestion");
        assertThat(((Schema) composed.getAllOf().get(0)).get$ref()).isEqualTo("#/components/schemas/SuggestionSummary");
        Schema own = (Schema) composed.getAllOf().get(1);
        assertThat(own.getProperties()).containsOnlyKeys("change");
        assertThat(own.getRequired()).containsExactly("change");
    }

    @Test
    @SuppressWarnings("rawtypes")
    void aDtoThatLacksAFieldOfItsBaseIsAnError() {
        Map<String, Schema> schemas = new LinkedHashMap<>();
        schemas.put("SuggestionSummary", new ObjectSchema().addProperty("id", new IntegerSchema()));
        schemas.put("Suggestion", new ObjectSchema().addProperty("change", new StringSchema()));

        assertThatThrownBy(() -> ContractShape.compose(schemas, "Suggestion", "SuggestionSummary"))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("id");
    }

    @Test
    void documentWithoutPathsOrComponentsIsLeftAlone() {
        OpenAPI api = new OpenAPI().paths(new Paths());
        ContractShape.apply(api);
        assertThat(api.getComponents()).isNull();
    }

    @Test
    @SuppressWarnings("rawtypes")
    void compositesWithoutTheirBaseAreLeftAlone() {
        Map<String, Schema> schemas = new LinkedHashMap<>();
        Schema<?> suggestion = new ObjectSchema().addProperty("change", new StringSchema());
        schemas.put("Suggestion", suggestion);

        ContractShape.compose(schemas, "Suggestion", "SuggestionSummary");

        assertThat(schemas.get("Suggestion")).isSameAs(suggestion);
    }
}
