package io.github.akulebyakin.qopt.protocol;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class ProtocolRecordsTest {

    @Test
    void lengthBucketBoundaries() {
        assertThat(LengthBucket.of(0)).isEqualTo(LengthBucket.EMPTY);
        assertThat(LengthBucket.of(8)).isEqualTo(LengthBucket.UP_TO_8);
        assertThat(LengthBucket.of(9)).isEqualTo(LengthBucket.UP_TO_32);
        assertThat(LengthBucket.of(255)).isEqualTo(LengthBucket.UP_TO_255);
        assertThat(LengthBucket.of(256)).isEqualTo(LengthBucket.LONGER);
        assertThatThrownBy(() -> LengthBucket.of(-1)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void batchCopiesStatementList() {
        List<StatementEvent> statements = new ArrayList<>();
        statements.add(new StatementEvent("r1", "GET /owners", 0, 1_000, "select * from owners where id = ?",
                List.of(new ParamShape(1, "INTEGER", false, LengthBucket.NOT_APPLICABLE, false, false)),
                new CodeLocation("org.example.OwnerController", "show", 42), 1, true));
        EventBatch batch = new EventBatch(Protocol.VERSION, "petclinic", "0.1.0", 0, 0, statements);
        statements.clear();
        assertThat(batch.statements()).hasSize(1);
    }

    @Test
    void rejectsInvalidValues() {
        assertThatThrownBy(() -> new ParamShape(0, "INTEGER", false, LengthBucket.NOT_APPLICABLE, false, false))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new StatementEvent(null, null, 0, 1, "select 1", List.of(), null, 0, true))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
