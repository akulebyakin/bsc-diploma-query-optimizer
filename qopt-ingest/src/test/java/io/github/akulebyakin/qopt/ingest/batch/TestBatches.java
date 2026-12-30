package io.github.akulebyakin.qopt.ingest.batch;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import io.github.akulebyakin.qopt.protocol.CodeLocation;
import io.github.akulebyakin.qopt.protocol.EventBatch;
import io.github.akulebyakin.qopt.protocol.LengthBucket;
import io.github.akulebyakin.qopt.protocol.MappingReport;
import io.github.akulebyakin.qopt.protocol.ParamShape;
import io.github.akulebyakin.qopt.protocol.Protocol;
import io.github.akulebyakin.qopt.protocol.TrafficSource;
import io.github.akulebyakin.qopt.protocol.QueueLag;
import io.github.akulebyakin.qopt.protocol.StatementEvent;
import io.github.akulebyakin.qopt.protocol.VersionTestReport;

/** Batches as the collector would send them (shapes only, no bind values). */
public final class TestBatches {

    public static final String OWNERS_SQL =
            "select o1_0.id,o1_0.last_name from owners o1_0 where o1_0.last_name like ? escape ''";
    public static final String VISITS_SQL =
            "select v1_0.pet_id,v1_0.id,v1_0.visit_date from visits v1_0 where v1_0.pet_id=?";

    private TestBatches() {
    }

    public static StatementEvent ownersStatement(String requestId) {
        return new StatementEvent(requestId, "GET /owners", 1793567999120L, 412_000L, OWNERS_SQL,
                List.of(new ParamShape(1, "VARCHAR", false, LengthBucket.UP_TO_8, false, true)),
                new CodeLocation("org.springframework.samples.petclinic.owner.OwnerController", "processFindForm", 112),
                1, true);
    }

    public static StatementEvent visitsStatement(String requestId) {
        return new StatementEvent(requestId, "GET /owners", 1793567999125L, 95_000L, VISITS_SQL,
                List.of(new ParamShape(1, "INTEGER", false, LengthBucket.NOT_APPLICABLE, false, false)),
                null, 1, true);
    }

    public static EventBatch batch(List<StatementEvent> statements) {
        return new EventBatch(Protocol.VERSION, "petclinic", "0.1.0", 1793568000000L, 3, statements);
    }

    /** A heartbeat that carries the lag of Kafka topics (ADR 0113). */
    public static EventBatch queues(List<QueueLag> queues) {
        return new EventBatch(Protocol.VERSION, "petclinic", "0.1.0", 1793568000000L, 0, List.of(),
                TrafficSource.APPLICATION, List.of(), null, queues);
    }

    public static EventBatch twoStatements() {
        return batch(List.of(ownersStatement("6f1c2a"), visitsStatement("6f1c2a")));
    }

    public static EventBatch withStatements(int count) {
        List<StatementEvent> statements = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            statements.add(visitsStatement("r" + i));
        }
        return batch(statements);
    }

    /** The example from qopt-protocol/README.md, as the collector writes it by hand. */
    public static final String README_EXAMPLE = """
            {
              "protocolVersion": 1,
              "appName": "petclinic",
              "collectorVersion": "0.1.0",
              "sentAtEpochMillis": 1793568000000,
              "droppedEvents": 0,
              "statements": [
                {
                  "requestId": "6f1c2a",
                  "endpoint": "GET /owners",
                  "startedAtEpochMillis": 1793567999120,
                  "durationNanos": 412000,
                  "sql": "select v1_0.pet_id,v1_0.id,v1_0.visit_date,v1_0.description from visits v1_0 where v1_0.pet_id=?",
                  "params": [
                    { "index": 1, "jdbcType": "INTEGER", "isNull": false, "length": "NOT_APPLICABLE",
                      "leadingWildcard": false, "trailingWildcard": false }
                  ],
                  "location": { "className": "org.springframework.samples.petclinic.owner.OwnerController",
                                "methodName": "processFindForm", "lineNumber": 112 },
                  "batchSize": 1,
                  "success": true
                }
              ]
            }
            """;

    /** A mapping report of PetClinic's shape (ADR 0064). */
    public static MappingReport mappingReport() {
        return new MappingReport(Protocol.VERSION, "petclinic", "0.1.0", 1_793_568_000_000L, "Hibernate 6.6.53.Final",
                true, Map.of("hibernate.jdbc.batch_size", "20"),
                List.of(new MappingReport.EntityMapping("Owner", "org.example.Owner", "owners",
                        MappingReport.IdGeneration.IDENTITY, null, 0, 0)),
                List.of(new MappingReport.AssociationMapping("Owner", "pets",
                        MappingReport.AssociationKind.ONE_TO_MANY, MappingReport.Fetch.EAGER, "pets", null, 0)));
    }

    public static VersionTestReport versionTest() {
        return new VersionTestReport(Protocol.VERSION, "1.4.0", "1.5.0", "Open an owner", "GET /owners/{ownerId}",
                VersionTestReport.Outcome.SLOWER, new VersionTestReport.TimeRange(1.8, 1.79, 1.81), List.of(),
                List.of("response createdAt"), new VersionTestReport.Figures(20, 5, 20, 40, 11.0),
                new VersionTestReport.Figures(20, 14, 48, 72, null),
                List.of(new VersionTestReport.ChangedStatement("select * from visits where pet_id in (?,?)", 0, 9)),
                1_793_568_000_000L);
    }
}
