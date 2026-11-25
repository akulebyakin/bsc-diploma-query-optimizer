package io.github.akulebyakin.qopt.api.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;

import java.time.Duration;
import java.util.List;
import java.util.Map;

import io.github.akulebyakin.qopt.api.ApiResponseTexts;
import io.github.akulebyakin.qopt.commons.events.Topics;
import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.PathItem;
import io.swagger.v3.oas.models.Paths;
import io.swagger.v3.oas.models.media.Content;
import io.swagger.v3.oas.models.media.IntegerSchema;
import io.swagger.v3.oas.models.media.MediaType;
import io.swagger.v3.oas.models.media.NumberSchema;
import io.swagger.v3.oas.models.media.ObjectSchema;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.media.StringSchema;
import io.swagger.v3.oas.models.parameters.Parameter;
import io.swagger.v3.oas.models.parameters.RequestBody;
import io.swagger.v3.oas.models.responses.ApiResponse;
import io.swagger.v3.oas.models.responses.ApiResponses;

import org.apache.kafka.clients.admin.NewTopic;
import org.junit.jupiter.api.Test;
import org.springframework.cache.Cache;
import org.springframework.kafka.core.KafkaTemplate;

/** The contract customizers, the topic list, the cache error handler and the property records. */
class ContractCustomizersTest {

    @Test
    void sharedSchemasAreAddedOnceAndNullableReferencesBecomeOneOf() {
        OpenAPI api = new OpenAPI().components(new Components()
                .addSchemas("Verdict", new StringSchema().description("kept"))
                .addSchemas("Holder", new ObjectSchema()
                        .addProperty("verdict", new Schema<>().$ref("#/components/schemas/NullableVerdict"))
                        .addProperty("count", new IntegerSchema())
                        .addProperty("share", new NumberSchema().format("double"))
                        .addProperty("plain", new StringSchema()))
                .addSchemas("NullableVerdict", new StringSchema()));

        ContractSchemas.customize(api);

        Map<String, Schema> schemas = api.getComponents().getSchemas();
        assertThat(schemas).containsKeys("VerificationStatus", "Verdict", "SuggestionStatus", "SuggestionKind",
                "Problem").doesNotContainKey("NullableVerdict");
        assertThat(schemas.get("Verdict").getDescription()).isEqualTo("kept");
        Schema<?> verdict = (Schema<?>) schemas.get("Holder").getProperties().get("verdict");
        assertThat(verdict.getOneOf()).hasSize(2);
        assertThat(verdict.getOneOf().get(0).get$ref()).isEqualTo("#/components/schemas/Verdict");
        assertThat(verdict.getOneOf().get(1).getTypes()).containsExactly("null");
        assertThat(((Schema<?>) schemas.get("Holder").getProperties().get("count")).getFormat()).isNull();
        assertThat(((Schema<?>) schemas.get("Holder").getProperties().get("share")).getFormat()).isNull();
        assertThat(schemas.get("Problem").getRequired()).containsExactlyInAnyOrder("status", "code");
    }

    @Test
    void theResultSuggestionIsComposedLikeTheContract() {
        ObjectSchema flat = new ObjectSchema();
        flat.addProperty("id", new IntegerSchema());
        flat.addProperty("title", new StringSchema());
        flat.addProperty("change", new StringSchema());
        flat.setRequired(List.of("id", "title", "change"));
        OpenAPI api = new OpenAPI().components(new Components()
                .addSchemas(ContractSchemas.RESULT_SUGGESTION, flat)
                .addSchemas("Result", new ObjectSchema().addProperty("suggestion",
                        new Schema<>().$ref("#/components/schemas/" + ContractSchemas.RESULT_SUGGESTION))));

        ContractSchemas.customize(api);

        Map<String, Schema> schemas = api.getComponents().getSchemas();
        assertThat(schemas).doesNotContainKey(ContractSchemas.RESULT_SUGGESTION);
        assertThat(schemas.get("SuggestionSummary").getRequired()).containsExactly("id", "title");
        Schema<?> suggestion = schemas.get("Suggestion");
        assertThat(suggestion.getAllOf()).hasSize(2);
        assertThat(suggestion.getAllOf().get(1).getRequired()).containsExactly("change");
        assertThat(((Schema<?>) schemas.get("Result").getProperties().get("suggestion")).get$ref())
                .isEqualTo("#/components/schemas/Suggestion");
    }

    @Test
    void aSuggestionOfTheSuggestionFeatureIsKept() {
        Schema<?> existing = new ObjectSchema().description("from the suggestion feature");
        OpenAPI api = new OpenAPI().components(new Components()
                .addSchemas("Suggestion", existing)
                .addSchemas(ContractSchemas.RESULT_SUGGESTION, new ObjectSchema()));

        ContractSchemas.customize(api);

        assertThat(api.getComponents().getSchemas().get("Suggestion")).isSameAs(existing);
    }

    @Test
    void pathParametersMoveToThePathItem() {
        Parameter id = new Parameter().name("id").in("path");
        Operation get = new Operation().parameters(new java.util.ArrayList<>(List.of(id,
                new Parameter().name("page").in("query").schema(new IntegerSchema()))));
        Operation patch = new Operation().parameters(new java.util.ArrayList<>(List.of(
                new Parameter().name("id").in("path"))));
        PathItem item = new PathItem().get(get).patch(patch);
        OpenAPI api = new OpenAPI().components(new Components()).paths(new Paths().addPathItem("/x/{id}", item));

        ContractSchemas.customize(api);

        assertThat(item.getParameters()).extracting(Parameter::getName).containsExactly("id");
        assertThat(get.getParameters()).extracting(Parameter::getName).containsExactly("page");
        assertThat(get.getParameters().getFirst().getSchema().getFormat()).isNull();
        assertThat(patch.getParameters()).isNull();
        ContractSchemas.customize(new OpenAPI());
    }

    @Test
    void examplesAndSharedResponsesOfTheContractAreSet() {
        ApiResponses responses = new ApiResponses()
                .addApiResponse("409", new ApiResponse().description("conflict").content(problem()))
                .addApiResponse("422", new ApiResponse().description(ApiResponseTexts.VALIDATION_FAILED)
                        .content(problem()))
                .addApiResponse("200", new ApiResponse().description("ok"));
        Operation cancel = new Operation().operationId("cancelVerification")
                .requestBody(new RequestBody().content(new Content().addMediaType("application/json",
                        new MediaType())))
                .responses(responses);
        OpenAPI api = new OpenAPI().components(new Components())
                .paths(new Paths().addPathItem("/v/{id}", new PathItem().patch(cancel)));

        ContractExamples.customize(api);

        assertThat(cancel.getRequestBody().getContent().get("application/json").getExample())
                .isEqualTo(Map.of("status", "CANCELLED"));
        assertThat(responses.get("409").getContent().get(ApiResponseTexts.PROBLEM_JSON).getExample())
                .isEqualTo(ContractExamples.RESPONSES.get("cancelVerification").get("409"));
        assertThat(responses.get("422").get$ref()).isEqualTo("#/components/responses/ValidationFailed");
        assertThat(api.getComponents().getResponses().get("ValidationFailed").getContent()
                .get(ApiResponseTexts.PROBLEM_JSON).getExample()).isEqualTo(ContractExamples.VALIDATION_FAILED);
        assertThat(responses.get("200").getDescription()).isEqualTo("ok");
        ContractExamples.customize(new OpenAPI());
        ContractExamples.customize(new Operation().operationId("other"));
    }

    private static Content problem() {
        return new Content().addMediaType(ApiResponseTexts.PROBLEM_JSON,
                new MediaType().schema(new Schema<>().$ref(ApiResponseTexts.PROBLEM_SCHEMA)));
    }

    @Test
    void theApiCreatesItsTopicsAndTheDeadLetterTopicsOfWhatItConsumes() {
        assertThat(KafkaConfig.topics(new KafkaTopicsProperties(3, (short) 1))).extracting(NewTopic::name)
                .containsExactlyInAnyOrder(Topics.VERIFICATION_REQUESTED, Topics.ANALYSIS_REQUESTED,
                        Topics.VERIFICATION_COMPLETED, Topics.ANALYSIS_COMPLETED,
                        Topics.deadLetter(Topics.VERIFICATION_COMPLETED), Topics.deadLetter(Topics.ANALYSIS_COMPLETED));
        assertThat(KafkaConfig.topics(new KafkaTopicsProperties(3, (short) 1))).allSatisfy(t ->
                assertThat(t.numPartitions()).isEqualTo(3));
        @SuppressWarnings("unchecked")
        KafkaTemplate<String, String> deadLetters = mock(KafkaTemplate.class);
        assertThat(KafkaConfig.errorHandler(deadLetters)).isNotNull();
    }

    @Test
    void propertiesAreChecked() {
        assertThatThrownBy(() -> new KafkaTopicsProperties(0, (short) 1)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new KafkaTopicsProperties(1, (short) 0)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new CacheProperties(Duration.ZERO, Duration.ofMinutes(1)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new CacheProperties(Duration.ofMinutes(1), Duration.ofSeconds(-1)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new CacheProperties(null, Duration.ofMinutes(1)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(new CacheProperties(Duration.ofMinutes(5), Duration.ofMinutes(5)).latestAnalysisTtl())
                .isEqualTo(Duration.ofMinutes(5));
    }

    @Test
    void cacheErrorsFallBackToTheDatabase() {
        var handler = new CacheConfig.LoggingCacheErrorHandler();
        Cache cache = mock(Cache.class);
        RuntimeException down = new IllegalStateException("redis down");
        handler.handleCacheGetError(down, cache, 1L);
        handler.handleCachePutError(down, cache, 1L, "v");
        handler.handleCacheEvictError(down, cache, 1L);
        handler.handleCacheClearError(down, cache);
        assertThat(new CacheConfig().errorHandler()).isInstanceOf(CacheConfig.LoggingCacheErrorHandler.class);
    }
}
