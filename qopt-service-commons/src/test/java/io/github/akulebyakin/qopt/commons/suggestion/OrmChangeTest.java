package io.github.akulebyakin.qopt.commons.suggestion;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;

import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.exc.UnrecognizedPropertyException;
import tools.jackson.databind.json.JsonMapper;

import org.junit.jupiter.api.Test;

/** The JSON form of {@code orm_fix_recommendation.orm_changes} documented in docs/database/data-dictionary.md. */
class OrmChangeTest {

    private static final JsonMapper STRICT = JsonMapper.builder()
            .enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES).build();
    private static final TypeReference<List<OrmChange>> LIST = new TypeReference<>() {
    };

    @Test
    void writesTheDocumentedFields() {
        String json = STRICT.writeValueAsString(List.of(
                new OrmChange(OrmChange.BATCH_SIZE, "pets -> visits.pet_id", "@BatchSize(size = 32)")));

        assertThat(json).isEqualTo(
                "[{\"type\":\"BATCH_SIZE\",\"target\":\"pets -> visits.pet_id\",\"snippet\":\"@BatchSize(size = 32)\"}]");
        assertThat(STRICT.readValue(json, LIST)).containsExactly(
                new OrmChange("BATCH_SIZE", "pets -> visits.pet_id", "@BatchSize(size = 32)"));
    }

    @Test
    void theFormatBeforeE2e1IsNotRead() {
        assertThatThrownBy(() -> STRICT.readValue("[{\"kind\":\"BATCH_SIZE\",\"text\":\"Annotate ...\"}]", LIST))
                .isInstanceOf(UnrecognizedPropertyException.class);
    }

    @Test
    void typeNames() {
        assertThat(List.of(OrmChange.BATCH_SIZE, OrmChange.DEFAULT_BATCH_FETCH_SIZE, OrmChange.JOIN_FETCH,
                OrmChange.ENTITY_GRAPH))
                .containsExactly("BATCH_SIZE", "DEFAULT_BATCH_FETCH_SIZE", "JOIN_FETCH", "ENTITY_GRAPH");
    }
}
