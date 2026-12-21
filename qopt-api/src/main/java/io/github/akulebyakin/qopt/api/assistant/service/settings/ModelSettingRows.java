package io.github.akulebyakin.qopt.api.assistant.service.settings;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/** Table {@code assistant_model_setting} (V25, ADR 0054), read and written by qopt-api only. */
@Repository
public class ModelSettingRows {

    /** One row; {@code apiKeyEncrypted} never leaves the settings package. */
    public record Row(ModelSlot slot, ModelProvider provider, String baseUrl, String model, byte[] apiKeyEncrypted,
            String apiKeyHint, String reasoningEffort, BigDecimal inputUsdPerMillion,
            BigDecimal outputUsdPerMillion, Long updatedByUserId, Instant updatedAt) {

        /** Compares the key by its bytes, not by the array reference (Sonar java:S6218). */
        @Override
        public boolean equals(Object other) {
            return other instanceof Row that && slot == that.slot && provider == that.provider
                    && Objects.equals(baseUrl, that.baseUrl) && Objects.equals(model, that.model)
                    && Arrays.equals(apiKeyEncrypted, that.apiKeyEncrypted)
                    && Objects.equals(apiKeyHint, that.apiKeyHint)
                    && Objects.equals(reasoningEffort, that.reasoningEffort)
                    && Objects.equals(inputUsdPerMillion, that.inputUsdPerMillion)
                    && Objects.equals(outputUsdPerMillion, that.outputUsdPerMillion)
                    && Objects.equals(updatedByUserId, that.updatedByUserId)
                    && Objects.equals(updatedAt, that.updatedAt);
        }

        @Override
        public int hashCode() {
            return 31 * Objects.hash(slot, provider, baseUrl, model, apiKeyHint, reasoningEffort, inputUsdPerMillion,
                    outputUsdPerMillion, updatedByUserId, updatedAt) + Arrays.hashCode(apiKeyEncrypted);
        }

        @Override
        public String toString() {
            // never print the key
            return "Row[slot=" + slot + ", provider=" + provider + ", model=" + model + "]";
        }
    }

    private static final String COLUMNS = """
            slot, provider, base_url, model, api_key_encrypted, api_key_hint, reasoning_effort,
            input_usd_per_million, output_usd_per_million, updated_by_user_id, updated_at""";

    private final JdbcClient jdbc;

    public ModelSettingRows(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** Every saved slot, primary first. */
    @Transactional(readOnly = true)
    public List<Row> all() {
        return jdbc.sql("SELECT " + COLUMNS + " FROM assistant_model_setting ORDER BY slot DESC")
                .query(ModelSettingRows::row).list();
    }

    /** Inserts or replaces the row of the slot; {@code updated_at} is the database clock. */
    @Transactional
    public void save(Row row) {
        jdbc.sql("""
                INSERT INTO assistant_model_setting (slot, provider, base_url, model, api_key_encrypted, api_key_hint,
                    reasoning_effort, input_usd_per_million, output_usd_per_million, updated_by_user_id, updated_at)
                VALUES (:slot, :provider, :baseUrl, :model, :key, :hint, :effort, :input, :output, :user, now())
                ON CONFLICT (slot) DO UPDATE SET provider = EXCLUDED.provider, base_url = EXCLUDED.base_url,
                    model = EXCLUDED.model, api_key_encrypted = EXCLUDED.api_key_encrypted,
                    api_key_hint = EXCLUDED.api_key_hint, reasoning_effort = EXCLUDED.reasoning_effort,
                    input_usd_per_million = EXCLUDED.input_usd_per_million,
                    output_usd_per_million = EXCLUDED.output_usd_per_million,
                    updated_by_user_id = EXCLUDED.updated_by_user_id, updated_at = now()
                """)
                .param("slot", row.slot().name())
                .param("provider", row.provider().name())
                .param("baseUrl", row.baseUrl())
                .param("model", row.model())
                .param("key", row.apiKeyEncrypted(), java.sql.Types.BINARY)
                .param("hint", row.apiKeyHint())
                .param("effort", row.reasoningEffort())
                .param("input", row.inputUsdPerMillion())
                .param("output", row.outputUsdPerMillion())
                .param("user", row.updatedByUserId(), java.sql.Types.BIGINT)
                .update();
    }

    /** @return true when the slot had a row */
    @Transactional
    public boolean delete(ModelSlot slot) {
        return jdbc.sql("DELETE FROM assistant_model_setting WHERE slot = :slot").param("slot", slot.name())
                .update() > 0;
    }

    private static Row row(ResultSet rs, int rowNum) throws SQLException {
        return new Row(ModelSlot.valueOf(rs.getString("slot")), ModelProvider.valueOf(rs.getString("provider")),
                rs.getString("base_url"), rs.getString("model"), rs.getBytes("api_key_encrypted"),
                rs.getString("api_key_hint"), rs.getString("reasoning_effort"),
                rs.getBigDecimal("input_usd_per_million"), rs.getBigDecimal("output_usd_per_million"),
                rs.getObject("updated_by_user_id", Long.class), rs.getObject("updated_at", OffsetDateTime.class).toInstant());
    }
}
