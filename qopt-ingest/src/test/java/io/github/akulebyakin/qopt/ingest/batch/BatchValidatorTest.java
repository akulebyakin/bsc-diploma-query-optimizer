package io.github.akulebyakin.qopt.ingest.batch;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Collections;
import java.util.List;
import java.util.Map;

import io.github.akulebyakin.qopt.protocol.CodeLocation;
import io.github.akulebyakin.qopt.protocol.ConnectionUse;
import io.github.akulebyakin.qopt.protocol.EventBatch;
import io.github.akulebyakin.qopt.protocol.LengthBucket;
import io.github.akulebyakin.qopt.protocol.MappingReport;
import io.github.akulebyakin.qopt.protocol.MappingReport.AssociationKind;
import io.github.akulebyakin.qopt.protocol.MappingReport.AssociationMapping;
import io.github.akulebyakin.qopt.protocol.MappingReport.EntityMapping;
import io.github.akulebyakin.qopt.protocol.MappingReport.Fetch;
import io.github.akulebyakin.qopt.protocol.MappingReport.IdGeneration;
import io.github.akulebyakin.qopt.protocol.ParamShape;
import io.github.akulebyakin.qopt.protocol.Protocol;
import io.github.akulebyakin.qopt.protocol.QueueLag;
import io.github.akulebyakin.qopt.protocol.RequestEvent;
import io.github.akulebyakin.qopt.protocol.StatementEvent;
import io.github.akulebyakin.qopt.protocol.TrafficSource;
import io.github.akulebyakin.qopt.protocol.VersionTestReport;

import org.junit.jupiter.api.Test;

class BatchValidatorTest {

    private final BatchValidator validator = new BatchValidator(10);

    @Test
    void acceptsValidBatchAndEmptyBatch() {
        assertThatCode(() -> validator.validate(TestBatches.twoStatements())).doesNotThrowAnyException();
        assertThatCode(() -> validator.validate(TestBatches.batch(List.of()))).doesNotThrowAnyException();
    }

    @Test
    void rejectsUnknownProtocolVersion() {
        EventBatch b = TestBatches.twoStatements();
        EventBatch v2 = new EventBatch(2, b.appName(), b.collectorVersion(), b.sentAtEpochMillis(), 0, b.statements());
        assertThatThrownBy(() -> validator.validate(v2)).isInstanceOf(InvalidBatchException.class)
                .hasMessageContaining("protocolVersion");
    }

    @Test
    void rejectsTooManyStatements() {
        assertThatCode(() -> validator.validate(TestBatches.withStatements(10))).doesNotThrowAnyException();
        assertThatThrownBy(() -> validator.validate(TestBatches.withStatements(11)))
                .isInstanceOf(InvalidBatchException.class).hasMessageContaining("limit is 10");
    }

    @Test
    void rejectsBlankOptionalValuesThatTheDatabaseWouldReject() {
        StatementEvent ok = new StatementEvent("r1", "GET /owners", 0, 1, "select 1", List.of(),
                new CodeLocation("a.B", "m", 1), 1, true);
        assertThatCode(() -> validator.validate(TestBatches.batch(List.of(ok)))).doesNotThrowAnyException();
        List<StatementEvent> blanks = List.of(
                new StatementEvent(" ", ok.endpoint(), 0, 1, ok.sql(), List.of(), ok.location(), 1, true),
                new StatementEvent(ok.requestId(), "", 0, 1, ok.sql(), List.of(), ok.location(), 1, true),
                new StatementEvent(ok.requestId(), ok.endpoint(), 0, 1, ok.sql(), List.of(),
                        new CodeLocation(" ", "m", 1), 1, true),
                new StatementEvent(ok.requestId(), ok.endpoint(), 0, 1, ok.sql(), List.of(),
                        new CodeLocation("a.B", "", 1), 1, true));
        for (StatementEvent blank : blanks) {
            assertThatThrownBy(() -> validator.validate(TestBatches.batch(List.of(blank))))
                    .isInstanceOf(InvalidBatchException.class).hasMessageContaining("is blank");
        }
    }

    @Test
    void rejectsBlankAppName() {
        EventBatch b = new EventBatch(1, " ", "0.1.0", 0, 0, List.of());
        assertThatThrownBy(() -> validator.validate(b)).hasMessageContaining("appName");
    }

    @Test
    void rejectsFieldsLongerThanTheirColumnWithoutQuotingThem() {
        String longEndpoint = "GET /" + "x".repeat(BatchValidator.MAX_ENDPOINT);
        StatementEvent s = new StatementEvent("r", longEndpoint, 0, 0, "select 1", List.of(), null, 1, true);
        assertThatThrownBy(() -> validator.validate(TestBatches.batch(List.of(s))))
                .hasMessage("statements[0].endpoint is longer than 500 characters");

        StatementEvent loc = new StatementEvent("r", "GET /", 0, 0, "select 1", List.of(),
                new CodeLocation("C".repeat(BatchValidator.MAX_LOCATION_CLASS + 1), "m", 1), 1, true);
        assertThatThrownBy(() -> validator.validate(TestBatches.batch(List.of(loc))))
                .hasMessageContaining("location.className");
    }

    @Test
    void checksTheApplicationVersion() {
        assertThatCode(() -> validator.validate(version("1.5.0"))).doesNotThrowAnyException();
        assertThatThrownBy(() -> validator.validate(version(" "))).hasMessage("appVersion is blank");
        assertThatThrownBy(() -> validator.validate(version("x".repeat(101))))
                .hasMessage("appVersion is longer than 100 characters");
    }

    private static EventBatch version(String version) {
        return new EventBatch(Protocol.VERSION, "petclinic", "0.1.0", 1793568000000L, 0, List.of(),
                TrafficSource.TESTS, List.of(), version);
    }

    private static EventBatch requests(RequestEvent... requests) {
        return new EventBatch(Protocol.VERSION, "petclinic", "0.1.0", 1793568000000L, 0, List.of(),
                TrafficSource.TESTS, List.of(requests));
    }

    @Test
    void checksRequestsLikeStatements() {
        BatchValidator one = new BatchValidator(1);
        RequestEvent valid = new RequestEvent("r1", "GET /vets", 1793568000000L, 5, 5, 1);
        assertThatCode(() -> one.validate(requests(valid))).doesNotThrowAnyException();
        assertThatThrownBy(() -> one.validate(requests(valid, valid)))
                .isInstanceOf(InvalidBatchException.class).hasMessage("batch has 2 requests, limit is 1");
        assertThatThrownBy(() -> one.validate(requests(new RequestEvent(" ", "GET /vets", 0, 5, 5, 1))))
                .isInstanceOf(InvalidBatchException.class).hasMessage("requests[0].requestId is blank");
        assertThatThrownBy(() -> one.validate(requests(new RequestEvent("r1", "x".repeat(501), 0, 5, 5, 1))))
                .isInstanceOf(InvalidBatchException.class).hasMessageContaining("requests[0].endpoint is longer");
        assertThatThrownBy(() -> one.validate(requests(new RequestEvent("r1", "GET /vets", -1, 5, 5, 1))))
                .isInstanceOf(InvalidBatchException.class).hasMessageContaining("requests[0].startedAtEpochMillis");
        assertThatThrownBy(() -> one.validate(requests(new RequestEvent("r1", "GET /vets", 0, 5, 6, 1))))
                .isInstanceOf(InvalidBatchException.class)
                .hasMessage("requests[0].databaseNanos is larger than durationNanos");
        assertThatThrownBy(() -> one.validate(requests(new RequestEvent("r1", "GET /vets", 0, 5, 5, 1,
                new ConnectionUse(5, 1, 6, 0)))))
                .isInstanceOf(InvalidBatchException.class)
                .hasMessage("requests[0].connection.databaseNanos or idleNanos is larger than heldNanos");
    }

    @Test
    void checksTheNamesOfQueues() {
        assertThatCode(() -> validator.validate(TestBatches.queues(List.of(new QueueLag("billing", "orders", 3)))))
                .doesNotThrowAnyException();
        assertThatThrownBy(() -> validator.validate(TestBatches.queues(List.of(new QueueLag(" ", "orders", 3)))))
                .isInstanceOf(InvalidBatchException.class).hasMessage("queues[0].group is blank");
        assertThatThrownBy(() -> validator.validate(TestBatches.queues(
                List.of(new QueueLag("billing", "x".repeat(501), 3)))))
                .isInstanceOf(InvalidBatchException.class).hasMessageContaining("queues[0].topic is longer");
        assertThatThrownBy(() -> validator.validate(TestBatches.queues(
                Collections.nCopies(10_001, new QueueLag("billing", "orders", 3)))))
                .isInstanceOf(InvalidBatchException.class).hasMessage("queues has 10001 entries, limit is 10000");
    }

    @Test
    void rejectsBlankSql() {
        StatementEvent s = new StatementEvent(null, null, 0, 0, " ", List.of(), null, 1, true);
        assertThatThrownBy(() -> validator.validate(TestBatches.batch(List.of(s)))).hasMessageContaining("sql");
    }

    @Test
    void rejectsNulCharactersInEveryStringWithoutQuotingThem() {
        StatementEvent ok = TestBatches.ownersStatement("r");
        List<StatementEvent> bad = List.of(
                new StatementEvent("r", "GET /", 0, 0, "select\u0000 1", List.of(), null, 1, true),
                new StatementEvent("r\u0000", "GET /", 0, 0, "select 1", List.of(), null, 1, true),
                new StatementEvent("r", "GET /\u0000", 0, 0, "select 1", List.of(), null, 1, true),
                new StatementEvent("r", "GET /", 0, 0, "select 1", List.of(),
                        new CodeLocation("C\u0000", "m", 1), 1, true),
                new StatementEvent("r", "GET /", 0, 0, "select 1", List.of(),
                        new CodeLocation("C", "m\u0000", 1), 1, true),
                new StatementEvent("r", "GET /", 0, 0, "select ?",
                        List.of(new ParamShape(1, "VAR\u0000CHAR", false, LengthBucket.UP_TO_8, false, false)),
                        null, 1, true));
        for (StatementEvent s : bad) {
            assertThatThrownBy(() -> validator.validate(TestBatches.batch(List.of(ok, s))))
                    .isInstanceOf(InvalidBatchException.class)
                    .hasMessageStartingWith("statements[1].")
                    .hasMessageEndingWith("contains a NUL character");
        }
        assertThatThrownBy(() -> validator.validate(new EventBatch(1, "pet\u0000clinic", "0.1.0", 0, 0, List.of())))
                .hasMessage("appName contains a NUL character");
        assertThatThrownBy(() -> validator.validate(new EventBatch(1, "petclinic", "0.1\u0000", 0, 0, List.of())))
                .hasMessage("collectorVersion contains a NUL character");
    }

    @Test
    void rejectsLongJdbcType() {
        StatementEvent s = new StatementEvent("r", "GET /", 0, 0, "select ?",
                List.of(new ParamShape(1, "X".repeat(BatchValidator.MAX_JDBC_TYPE + 1), false,
                        LengthBucket.NOT_APPLICABLE, false, false)), null, 1, true);
        assertThatThrownBy(() -> validator.validate(TestBatches.batch(List.of(s))))
                .hasMessage("statements[0].params[0].jdbcType is longer than 64 characters");
    }

    @Test
    void rejectsTimestampsOutsideTheSupportedRange() {
        assertThatThrownBy(() -> validator.validate(new EventBatch(1, "a", "b", Long.MAX_VALUE, 0, List.of())))
                .hasMessage("sentAtEpochMillis is outside 1970-01-01..9999-12-31");
        assertThatThrownBy(() -> validator.validate(new EventBatch(1, "a", "b", -1, 0, List.of())))
                .hasMessageContaining("sentAtEpochMillis");
        assertThatCode(() -> validator.validate(
                new EventBatch(1, "a", "b", BatchValidator.MAX_EPOCH_MILLIS, 0, List.of()))).doesNotThrowAnyException();
        StatementEvent s = new StatementEvent("r", "GET /", Long.MAX_VALUE, 0, "select 1", List.of(), null, 1, true);
        assertThatThrownBy(() -> validator.validate(TestBatches.batch(List.of(s))))
                .hasMessage("statements[0].startedAtEpochMillis is outside 1970-01-01..9999-12-31");
    }

    @Test
    void rejectsLineNumberBelowMinusOne() {
        StatementEvent unknownLine = new StatementEvent("r", "GET /", 0, 0, "select 1", List.of(),
                new CodeLocation("C", "m", -1), 1, true);
        assertThatCode(() -> validator.validate(TestBatches.batch(List.of(unknownLine)))).doesNotThrowAnyException();
        StatementEvent s = new StatementEvent("r", "GET /", 0, 0, "select 1", List.of(),
                new CodeLocation("C", "m", -2), 1, true);
        assertThatThrownBy(() -> validator.validate(TestBatches.batch(List.of(s))))
                .hasMessage("statements[0].location.lineNumber is below -1");
    }

    private static final EntityMapping OWNER = new EntityMapping("Owner", null, "owners", IdGeneration.IDENTITY,
            null, 0, 0);
    private static final AssociationMapping PETS = new AssociationMapping("Owner", "pets", AssociationKind.ONE_TO_MANY,
            Fetch.EAGER, "pets", null, 0);

    private static MappingReport report(int version, Map<String, String> settings, List<EntityMapping> entities,
                                        List<AssociationMapping> associations) {
        return new MappingReport(version, "petclinic", "0.1.0", 0, null, false, settings, entities, associations);
    }

    @Test
    void mappingReportWithinTheContractPasses() {
        assertThatCode(() -> validator.validate(TestBatches.mappingReport())).doesNotThrowAnyException();
    }

    @Test
    void mappingReportOutsideTheContractIsRejected() {
        assertThatThrownBy(() -> validator.validate(report(2, Map.of(), List.of(OWNER), List.of())))
                .isInstanceOf(InvalidBatchException.class).hasMessageContaining("protocolVersion");
        assertThatThrownBy(() -> validator.validate(report(1, Map.of("spring.datasource.password", "x"),
                List.of(OWNER), List.of()))).hasMessage("settings has a key outside MappingReport.SETTINGS");
        assertThatThrownBy(() -> validator.validate(report(1, Map.of("hibernate.jdbc.batch_size", " "),
                List.of(OWNER), List.of()))).hasMessageContaining("is blank");
        assertThatThrownBy(() -> validator.validate(report(1, Map.of(),
                Collections.nCopies(BatchValidator.MAX_ENTITIES + 1, OWNER), List.of())))
                .hasMessageContaining("entities, limit is");
        assertThatThrownBy(() -> validator.validate(report(1, Map.of(), List.of(OWNER),
                Collections.nCopies(BatchValidator.MAX_ASSOCIATIONS + 1, PETS))))
                .hasMessageContaining("associations, limit is");
        assertThatThrownBy(() -> validator.validate(report(1, Map.of(), List.of(new EntityMapping("Owner", null,
                "x".repeat(256), IdGeneration.IDENTITY, null, 0, 0)), List.of())))
                .hasMessageContaining("entities[0].table is longer than 255");
        assertThatThrownBy(() -> validator.validate(report(1, Map.of(), List.of(new EntityMapping("Owner", null,
                "owners", IdGeneration.SEQUENCE, "s", -1, 0)), List.of()))).hasMessageContaining("negative");
        assertThatThrownBy(() -> validator.validate(report(1, Map.of(), List.of(OWNER), List.of(
                new AssociationMapping("Owner", "pets", AssociationKind.ONE_TO_MANY, Fetch.LAZY, "pets", "", 0)))))
                .hasMessageContaining("associations[0].joinTable is blank");
        assertThatThrownBy(() -> validator.validate(report(1, Map.of(), List.of(OWNER), List.of(
                new AssociationMapping("Owner", "pets", AssociationKind.ONE_TO_MANY, Fetch.LAZY, "pets", null, -2)))))
                .hasMessageContaining("batchSize is negative");
    }

    private static VersionTestReport versionTest(int version, String measure, List<String> fields,
                                                 List<VersionTestReport.ChangedStatement> statements) {
        VersionTestReport r = TestBatches.versionTest();
        return new VersionTestReport(version, r.beforeVersion(), r.afterVersion(), r.name(), measure, r.outcome(),
                r.time(), fields, r.notCompared(), r.before(), r.after(), statements, r.finishedAtEpochMillis());
    }

    @Test
    void versionTestOutsideTheContractIsRejected() {
        assertThatCode(() -> validator.validate(TestBatches.versionTest())).doesNotThrowAnyException();
        assertThatThrownBy(() -> validator.validate(versionTest(2, "GET /", List.of(), List.of())))
                .isInstanceOf(InvalidBatchException.class).hasMessageContaining("protocolVersion");
        assertThatThrownBy(() -> validator.validate(versionTest(1, " ", List.of(), List.of())))
                .hasMessage("measure is blank");
        assertThatThrownBy(() -> validator.validate(versionTest(1, "GET /", List.of("a\u0000"), List.of())))
                .hasMessage("differentFields[0] contains a NUL character");
        assertThatThrownBy(() -> validator.validate(versionTest(1, "GET /",
                Collections.nCopies(BatchValidator.MAX_FIELDS + 1, "a"), List.of())))
                .hasMessage("differentFields has 1001 entries, limit is 1000");
        assertThatThrownBy(() -> validator.validate(versionTest(1, "GET /", List.of(),
                List.of(new VersionTestReport.ChangedStatement("", 1, 0)))))
                .hasMessage("changedStatements[0].sql is blank");
    }
}
