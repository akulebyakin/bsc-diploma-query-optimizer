package io.github.akulebyakin.qopt.collector;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.akulebyakin.qopt.protocol.CodeLocation;
import io.github.akulebyakin.qopt.protocol.EventBatch;
import io.github.akulebyakin.qopt.protocol.LengthBucket;
import io.github.akulebyakin.qopt.protocol.ParamShape;
import io.github.akulebyakin.qopt.protocol.Protocol;
import io.github.akulebyakin.qopt.protocol.StatementEvent;
import java.util.List;
import org.junit.jupiter.api.Test;

class JsonWriterTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    @Test
    void matchesTheProtocolExample() throws Exception {
        StatementEvent event = new StatementEvent("6f1c2a", "GET /owners", 1793567999120L, 412000,
                "select v1_0.pet_id from visits v1_0 where v1_0.pet_id=?",
                List.of(new ParamShape(1, "INTEGER", false, LengthBucket.NOT_APPLICABLE, false, false)),
                new CodeLocation("org.example.OwnerController", "processFindForm", 112), 1, true);
        EventBatch batch = new EventBatch(Protocol.VERSION, "petclinic", "0.1.0", 1793568000000L, 3, List.of(event));

        JsonNode json = MAPPER.readTree(JsonWriter.write(batch));

        assertThat(json.get("protocolVersion").asInt()).isEqualTo(1);
        assertThat(json.get("appName").asText()).isEqualTo("petclinic");
        assertThat(json.get("collectorVersion").asText()).isEqualTo("0.1.0");
        assertThat(json.get("sentAtEpochMillis").asLong()).isEqualTo(1793568000000L);
        assertThat(json.get("droppedEvents").asLong()).isEqualTo(3);
        JsonNode s = json.get("statements").get(0);
        assertThat(s.get("requestId").asText()).isEqualTo("6f1c2a");
        assertThat(s.get("endpoint").asText()).isEqualTo("GET /owners");
        assertThat(s.get("startedAtEpochMillis").asLong()).isEqualTo(1793567999120L);
        assertThat(s.get("durationNanos").asLong()).isEqualTo(412000);
        assertThat(s.get("sql").asText()).isEqualTo("select v1_0.pet_id from visits v1_0 where v1_0.pet_id=?");
        assertThat(s.get("batchSize").asInt()).isEqualTo(1);
        assertThat(s.get("success").asBoolean()).isTrue();
        JsonNode p = s.get("params").get(0);
        assertThat(p.get("index").asInt()).isEqualTo(1);
        assertThat(p.get("jdbcType").asText()).isEqualTo("INTEGER");
        assertThat(p.get("isNull").asBoolean()).isFalse();
        assertThat(p.get("length").asText()).isEqualTo("NOT_APPLICABLE");
        assertThat(p.get("leadingWildcard").asBoolean()).isFalse();
        assertThat(p.get("trailingWildcard").asBoolean()).isFalse();
        JsonNode l = s.get("location");
        assertThat(l.get("className").asText()).isEqualTo("org.example.OwnerController");
        assertThat(l.get("methodName").asText()).isEqualTo("processFindForm");
        assertThat(l.get("lineNumber").asInt()).isEqualTo(112);
    }

    @Test
    void writesNullsOutsideARequest() throws Exception {
        StatementEvent event = new StatementEvent(null, null, 0, 0, "select ?", List.of(), null, 1, false);
        JsonNode s = MAPPER.readTree(JsonWriter.write(
                new EventBatch(Protocol.VERSION, "a", "v", 0, 0, List.of(event)))).get("statements").get(0);
        assertThat(s.get("requestId").isNull()).isTrue();
        assertThat(s.get("endpoint").isNull()).isTrue();
        assertThat(s.get("location").isNull()).isTrue();
        assertThat(s.get("params").isArray()).isTrue();
        assertThat(s.get("success").asBoolean()).isFalse();
    }

    @Test
    void escapesSpecialCharacters() throws Exception {
        String tricky = "select \"a\\b\" from t\n\twhere x = ?\r\b\f\u0001\u001f\u2028 ünïcødé 😀 </script>";
        StatementEvent event = new StatementEvent(null, "GET /a\"b", 0, 0, tricky, List.of(), null, 1, true);
        String json = JsonWriter.write(new EventBatch(Protocol.VERSION, "app\"name\\", "v", 0, 0, List.of(event)));

        JsonNode root = MAPPER.readTree(json);
        assertThat(root.get("appName").asText()).isEqualTo("app\"name\\");
        assertThat(root.get("statements").get(0).get("sql").asText()).isEqualTo(tricky);
        assertThat(root.get("statements").get(0).get("endpoint").asText()).isEqualTo("GET /a\"b");
        assertThat(json).doesNotContain("\n").doesNotContain("\u0001").doesNotContain("\u2028")
                .contains("\\u0001").contains("\\u2028");
    }
}
