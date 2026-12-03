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
        ContractShape.apply(api);

        Map<String, Schema> schemas = api.getComponents().getSchemas();
        assertThat(schemas).containsKeys("VerificationStatus", "Verdict", "SuggestionStatus", "SuggestionKind",
                "ProblemType", "ProblemStatus", "Period", "Problem").doesNotContainKey("NullableVerdict");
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
    void theResultSuggestionIsTheSuggestionOfTheSuggestionFeature() {
        Schema<?> existing = new ObjectSchema().description("from the suggestion feature");
        OpenAPI api = new OpenAPI().components(new Components()
                .addSchemas("Suggestion", existing)
                .addSchemas(ContractShape.RESULT_SUGGESTION, new ObjectSchema())
                .addSchemas("Result", new ObjectSchema().addProperty("suggestion",
                        new Schema<>().$ref("#/components/schemas/" + ContractShape.RESULT_SUGGESTION))));

        ContractShape.apply(api);

        Map<String, Schema> schemas = api.getComponents().getSchemas();
        assertThat(schemas).doesNotContainKey(ContractShape.RESULT_SUGGESTION);
        assertThat(schemas.get("Suggestion")).isSameAs(existing);
        assertThat(((Schema<?>) schemas.get("Result").getProperties().get("suggestion")).get$ref())
                .isEqualTo("#/components/schemas/Suggestion");
    }

    @Test
    void withoutASuggestionSchemaTheResultSuggestionStays() {
        OpenAPI api = new OpenAPI().components(new Components()
                .addSchemas(ContractShape.RESULT_SUGGESTION, new ObjectSchema()));

        ContractShape.apply(api);

        assertThat(api.getComponents().getSchemas()).containsKey(ContractShape.RESULT_SUGGESTION);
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

        ContractShape.apply(api);

        assertThat(item.getParameters()).extracting(Parameter::getName).containsExactly("id");
        assertThat(get.getParameters()).extracting(Parameter::getName).containsExactly("page");
        assertThat(get.getParameters().getFirst().getSchema().getFormat()).isNull();
        assertThat(patch.getParameters()).isNull();
        ContractShape.apply(new OpenAPI());
        ContractSchemas.customize(new OpenAPI());
    }

    @Test
    void sharedResponsesOfTheContractAreReferenced() {
        ApiResponses responses = new ApiResponses()
                .addApiResponse("409", new ApiResponse().description("conflict").content(problem()))
                .addApiResponse("422", new ApiResponse().description(ApiResponseTexts.VALIDATION_FAILED)
                        .content(problem()))
                .addApiResponse("200", new ApiResponse().description("ok"));
        Operation cancel = new Operation().operationId("cancelVerification").responses(responses);
        OpenAPI api = new OpenAPI().components(new Components())
                .paths(new Paths().addPathItem("/v/{id}", new PathItem().patch(cancel)));

        SharedResponses.customize(api);

        assertThat(responses.get("409").get$ref()).isNull();
        assertThat(responses.get("422").get$ref()).isEqualTo("#/components/responses/ValidationFailed");
        assertThat(api.getComponents().getResponses()).containsOnlyKeys("ValidationFailed");
        assertThat(responses.get("200").getDescription()).isEqualTo("ok");
        SharedResponses.customize(new OpenAPI());
        SharedResponses.shareResponses(api, new Operation().operationId("other"));
    }

    static class Handlers {
        @io.github.akulebyakin.qopt.api.security.Allowed(io.github.akulebyakin.qopt.api.security.Action.START_ANALYSIS)
        void protectedWithBody() {
        }

        @io.github.akulebyakin.qopt.api.security.OpenToGuests
        void open() {
        }
    }

    @Test
    void commonResponsesAndRolesFollowTheKindOfOperation() throws Exception {
        Operation withBody = new Operation()
                .requestBody(new io.swagger.v3.oas.models.parameters.RequestBody().content(new Content()))
                .responses(new ApiResponses().addApiResponse("422", new ApiResponse().description("own text")));
        CommonResponses.customize(withBody, new org.springframework.web.method.HandlerMethod(new Handlers(),
                Handlers.class.getDeclaredMethod("protectedWithBody")));

        assertThat(withBody.getResponses()).containsOnlyKeys("400", "401", "403", "406", "415", "422", "500");
        assertThat(withBody.getResponses().get("422").getDescription()).isEqualTo("own text");
        assertThat(withBody.getResponses().get("415").getDescription())
                .isEqualTo(ApiResponseTexts.UNSUPPORTED_MEDIA_TYPE);
        assertThat(withBody.getExtensions().get(CommonResponses.ROLES_EXTENSION))
                .isEqualTo(java.util.List.of("ADMINISTRATOR", "SCRIPT_CLIENT"));

        Operation open = new Operation();
        CommonResponses.customize(open, new org.springframework.web.method.HandlerMethod(new Handlers(),
                Handlers.class.getDeclaredMethod("open")));

        assertThat(open.getResponses()).containsOnlyKeys("401", "403", "406", "500");
        assertThat(open.getExtensions().get(CommonResponses.ROLES_EXTENSION)).isEqualTo(java.util.List.of("GUEST"));
    }

    private static Content problem() {
        return new Content().addMediaType(ApiResponseTexts.PROBLEM_JSON,
                new MediaType().schema(new Schema<>().$ref(ApiResponseTexts.PROBLEM_SCHEMA)));
    }

    @Test
    void theApiCreatesItsTopicsAndTheDeadLetterTopicsOfWhatItConsumes() {
        assertThat(KafkaConfig.topics(new KafkaTopicsProperties(3, (short) 1))).extracting(NewTopic::name)
                .containsExactlyInAnyOrder(Topics.VERIFICATION_REQUESTED, Topics.ANALYSIS_REQUESTED,
                        Topics.PROJECT_KEY_ROTATED, Topics.VERIFICATION_COMPLETED, Topics.ANALYSIS_COMPLETED,
                        Topics.deadLetter(Topics.VERIFICATION_COMPLETED), Topics.deadLetter(Topics.ANALYSIS_COMPLETED),
                        Topics.INGEST_BATCH_RECEIVED);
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
        assertThatThrownBy(() -> new CacheProperties(Duration.ZERO, Duration.ofMinutes(1), Duration.ofHours(1)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new CacheProperties(Duration.ofMinutes(1), Duration.ofSeconds(-1), Duration.ofHours(1)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new CacheProperties(null, Duration.ofMinutes(1), Duration.ofHours(1)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new CacheProperties(Duration.ofMinutes(1), Duration.ofMinutes(1), Duration.ZERO))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(new CacheProperties(Duration.ofMinutes(5), Duration.ofMinutes(5), Duration.ofHours(1)).latestAnalysisTtl())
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
