package io.github.akulebyakin.qopt.collector;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.akulebyakin.qopt.protocol.CodeLocation;
import io.github.akulebyakin.qopt.protocol.ConnectionUse;
import io.github.akulebyakin.qopt.protocol.EventBatch;
import io.github.akulebyakin.qopt.protocol.LengthBucket;
import io.github.akulebyakin.qopt.protocol.MappingReport;
import io.github.akulebyakin.qopt.protocol.ParamShape;
import io.github.akulebyakin.qopt.protocol.Protocol;
import io.github.akulebyakin.qopt.protocol.QueueLag;
import io.github.akulebyakin.qopt.protocol.RequestEvent;
import io.github.akulebyakin.qopt.protocol.RunOutcome;
import io.github.akulebyakin.qopt.protocol.StatementEvent;
import io.github.akulebyakin.qopt.protocol.TrafficSource;
import java.util.List;
import java.util.Map;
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
    void writesRequestsAndSource() throws Exception {
        EventBatch batch = new EventBatch(Protocol.VERSION, "petclinic", "0.1.0", 5, 0, List.of(), TrafficSource.TESTS,
                List.of(new RequestEvent("6f1c2a", "GET /owners", 1793567999120L, 1_000_000, 412_000, 3,
                                new ConnectionUse(900_000, 412_000, 300_000, 1793567999121L, false)),
                        new RequestEvent("6f1c2b", "GET /a\"b", 1793567999121L, 5, 0, 0)
                                .withOutcome(new RunOutcome(true, 503, null, null)),
                        new RequestEvent("6f1c2c", "ACTIVITY Order/Ship", 1793567999121L, 5, 0, 0)
                                .withOutcome(new RunOutcome(false, null, 3, 7L))),
                null, List.of(new QueueLag("g", "a.\"b\"", 0), new QueueLag("g", "c", 9)));

        assertThat(MAPPER.readValue(JsonWriter.write(batch), EventBatch.class)).isEqualTo(batch);
    }

    @Test
    void writesTheApplicationVersion() throws Exception {
        EventBatch batch = new EventBatch(Protocol.VERSION, "petclinic", "0.1.0", 5, 0, List.of(), TrafficSource.TESTS,
                List.of(), "1.5.0-\"rc\"");

        assertThat(MAPPER.readValue(JsonWriter.write(batch), EventBatch.class)).isEqualTo(batch);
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

    @Test
    void writesTheMappingReport() throws Exception {
        MappingReport report = new MappingReport(Protocol.VERSION, "petclinic", "0.1.0", 5L, "Hibernate 6.6.53.Final",
                true, Map.of("hibernate.jdbc.batch_size", "20"),
                List.of(new MappingReport.EntityMapping("Owner", "org.example.Owner", "owners",
                        MappingReport.IdGeneration.IDENTITY, null, 0, 0)),
                List.of(new MappingReport.AssociationMapping("Owner", "pets", MappingReport.AssociationKind.ONE_TO_MANY,
                        MappingReport.Fetch.EAGER, "pets", null, 10, "owner", MappingReport.Fetch.LAZY,
                        "owner_id")));

        JsonNode json = MAPPER.readTree(JsonWriter.write(report));

        assertThat(json.get("ormVersion").asText()).isEqualTo("Hibernate 6.6.53.Final");
        assertThat(json.get("openInView").asBoolean()).isTrue();
        assertThat(json.get("settings").get("hibernate.jdbc.batch_size").asText()).isEqualTo("20");
        JsonNode e = json.get("entities").get(0);
        assertThat(e.get("table").asText()).isEqualTo("owners");
        assertThat(e.get("idGeneration").asText()).isEqualTo("IDENTITY");
        assertThat(e.get("sequence").isNull()).isTrue();
        JsonNode a = json.get("associations").get(0);
        assertThat(a.get("kind").asText()).isEqualTo("ONE_TO_MANY");
        assertThat(a.get("fetch").asText()).isEqualTo("EAGER");
        assertThat(a.get("joinTable").isNull()).isTrue();
        assertThat(a.get("batchSize").asInt()).isEqualTo(10);
        assertThat(a.get("mappedBy").asText()).isEqualTo("owner");
        assertThat(a.get("declaredFetch").asText()).isEqualTo("LAZY");
        assertThat(a.get("keyColumn").asText()).isEqualTo("owner_id");
        assertThat(MAPPER.treeToValue(json, MappingReport.class)).isEqualTo(report);
    }
}
