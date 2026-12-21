package io.github.akulebyakin.qopt.replay.params;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.Test;

/** Recognition of the single-row INSERT that method W replays (ADR 0066). */
class InsertShapeTest {

    @Test
    void theInsertHibernateSendsMapsEachPlaceholderToItsColumn() {
        assertThat(InsertShape.of("insert into visits (description,pet_id,visit_date) values (?,?,?)"))
                .contains(new InsertShape(null, "visits", List.of("description", "pet_id", "visit_date")));
        assertThat(InsertShape.of("INSERT INTO public.\"Visits\" (\"Pet_Id\", note) VALUES (?, ?);"))
                .contains(new InsertShape("public", "Visits", List.of("Pet_Id", "note")));
    }

    @Test
    void otherShapesAreNotRecognised() {
        assertThat(InsertShape.of("insert into visits (pet_id, note) values (?, 'x')")).isEmpty();
        assertThat(InsertShape.of("insert into visits (pet_id) values (?), (?)")).isEmpty();
        assertThat(InsertShape.of("insert into visits (pet_id) values (?) returning id")).isEmpty();
        assertThat(InsertShape.of("insert into visits (pet_id, note) values (?)")).isEmpty();
        assertThat(InsertShape.of("insert into visits select * from old_visits")).isEmpty();
        assertThat(InsertShape.of("update visits set note = ? where id = ?")).isEmpty();
    }

    @Test
    void theSampleReadsTheWrittenColumnsOfExistingRows() {
        assertThat(new InsertShape("public", "visits", List.of("pet_id", "note")).sampleSql())
                .isEqualTo("select \"pet_id\", \"note\" from \"public\".\"visits\" limit ?");
    }
}
