package io.github.akulebyakin.qopt.api.assistant.service.settings;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.Instant;

import org.junit.jupiter.api.Test;

class ModelSettingRowsTest {

    private static final Instant AT = Instant.parse("2026-12-21T10:00:00Z");

    private static ModelSettingRows.Row row(byte[] key, String model) {
        return new ModelSettingRows.Row(ModelSlot.PRIMARY, ModelProvider.OPENAI, "https://api.openai.com/v1", model, key,
                "9876", "low", new BigDecimal("0.40"), new BigDecimal("1.60"), 1L, AT);
    }

    @Test
    void rowsWithTheSameKeyBytesAreEqual() {
        ModelSettingRows.Row a = row(new byte[] {1, 2, 3}, "gpt-5-mini");
        ModelSettingRows.Row b = row(new byte[] {1, 2, 3}, "gpt-5-mini");
        assertThat(a).isEqualTo(b).hasSameHashCodeAs(b);
    }

    @Test
    void anotherKeyOrModelMakesRowsDifferent() {
        ModelSettingRows.Row a = row(new byte[] {1, 2, 3}, "gpt-5-mini");
        assertThat(a).isNotEqualTo(row(new byte[] {1, 2, 4}, "gpt-5-mini"))
                .isNotEqualTo(row(new byte[] {1, 2, 3}, "gpt-5"))
                .isNotEqualTo("not a row");
    }

    @Test
    void theKeyIsNeverPrinted() {
        assertThat(row(new byte[] {1, 2, 3}, "gpt-5-mini").toString()).doesNotContain("[B@").contains("gpt-5-mini");
    }
}
