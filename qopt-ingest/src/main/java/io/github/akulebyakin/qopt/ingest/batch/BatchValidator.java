package io.github.akulebyakin.qopt.ingest.batch;

import java.util.List;

import io.github.akulebyakin.qopt.protocol.CodeLocation;
import io.github.akulebyakin.qopt.protocol.ConnectionUse;
import io.github.akulebyakin.qopt.protocol.EventBatch;
import io.github.akulebyakin.qopt.protocol.MappingReport;
import io.github.akulebyakin.qopt.protocol.ParamShape;
import io.github.akulebyakin.qopt.protocol.Protocol;
import io.github.akulebyakin.qopt.protocol.QueueLag;
import io.github.akulebyakin.qopt.protocol.RequestEvent;
import io.github.akulebyakin.qopt.protocol.StatementEvent;
import io.github.akulebyakin.qopt.protocol.VersionTestReport;

/**
 * Checks a parsed batch against the protocol version, the statement limit and what the columns of V3__ingest.sql
 * accept (lengths, no NUL characters, timestamp range), so that a valid batch cannot fail in the database.
 * The record constructors in qopt-protocol already reject nulls and negative values during parsing.
 */
public class BatchValidator {

    static final int MAX_APP_NAME = 200;
    static final int MAX_COLLECTOR_VERSION = 50;
    static final int MAX_APP_VERSION = 100;
    static final int MAX_REQUEST_ID = 100;
    static final int MAX_ENDPOINT = 500;
    static final int MAX_LOCATION_CLASS = 500;
    static final int MAX_LOCATION_METHOD = 200;
    static final int MAX_JDBC_TYPE = 64;
    static final int MAX_ORM_VERSION = 100;
    static final int MAX_MAPPING_NAME = 255;
    static final int MAX_SETTING_VALUE = 100;
    static final int MAX_ENTITIES = 5_000;
    static final int MAX_ASSOCIATIONS = 50_000;
    static final int MAX_SCENARIO = 200;
    static final int MAX_FIELD = 500;
    static final int MAX_FIELDS = 1_000;
    static final int MAX_CHANGED_STATEMENTS = 1_000;
    static final int MAX_QUEUES = 10_000;
    static final int MAX_QUEUE_NAME = 500;

    /** 9999-12-31T23:59:59.999Z; PostgreSQL timestamptz accepts later values, but none is plausible. */
    static final long MAX_EPOCH_MILLIS = 253_402_300_799_999L;

    private final int maxStatements;

    public BatchValidator(int maxStatements) {
        this.maxStatements = maxStatements;
    }

    /** @throws InvalidBatchException with a message that contains field names and limits only */
    public void validate(EventBatch batch) {
        if (batch.protocolVersion() != Protocol.VERSION) {
            throw new InvalidBatchException("unsupported protocolVersion " + batch.protocolVersion()
                    + ", expected " + Protocol.VERSION);
        }
        requireText("appName", batch.appName(), MAX_APP_NAME);
        requireText("collectorVersion", batch.collectorVersion(), MAX_COLLECTOR_VERSION);
        optionalText("appVersion", batch.appVersion(), MAX_APP_VERSION);
        epochMillis("sentAtEpochMillis", batch.sentAtEpochMillis());
        List<StatementEvent> statements = batch.statements();
        if (statements.size() > maxStatements) {
            throw new InvalidBatchException("batch has " + statements.size() + " statements, limit is " + maxStatements);
        }
        for (int i = 0; i < statements.size(); i++) {
            validate("statements[" + i + "].", statements.get(i));
        }
        List<RequestEvent> requests = batch.requests() == null ? List.of() : batch.requests();
        if (requests.size() > maxStatements) {
            throw new InvalidBatchException("batch has " + requests.size() + " requests, limit is " + maxStatements);
        }
        for (int i = 0; i < requests.size(); i++) {
            validate("requests[" + i + "].", requests.get(i));
        }
        List<QueueLag> queues = batch.queues() == null ? List.of() : batch.queues();
        atMost("queues", queues.size(), MAX_QUEUES);
        for (int i = 0; i < queues.size(); i++) {
            requireText("queues[" + i + "].group", queues.get(i).group(), MAX_QUEUE_NAME);
            requireText("queues[" + i + "].topic", queues.get(i).topic(), MAX_QUEUE_NAME);
        }
    }

    /**
     * Checks a mapping report (ADR 0064): version, lengths, counts, and that it carries no setting outside
     * {@link MappingReport#SETTINGS}, so that a collector can never send a password or URL through it.
     *
     * @throws InvalidBatchException with a message that contains field names and limits only
     */
    public void validate(MappingReport report) {
        if (report.protocolVersion() != Protocol.VERSION) {
            throw new InvalidBatchException("unsupported protocolVersion " + report.protocolVersion()
                    + ", expected " + Protocol.VERSION);
        }
        requireText("appName", report.appName(), MAX_APP_NAME);
        requireText("collectorVersion", report.collectorVersion(), MAX_COLLECTOR_VERSION);
        optionalText("ormVersion", report.ormVersion(), MAX_ORM_VERSION);
        epochMillis("sentAtEpochMillis", report.sentAtEpochMillis());
        report.settings().forEach((key, value) -> {
            if (!MappingReport.SETTINGS.contains(key)) {
                throw new InvalidBatchException("settings has a key outside MappingReport.SETTINGS");
            }
            requireText("settings." + key, value, MAX_SETTING_VALUE);
        });
        if (report.entities().size() > MAX_ENTITIES) {
            throw new InvalidBatchException("report has " + report.entities().size() + " entities, limit is "
                    + MAX_ENTITIES);
        }
        if (report.associations().size() > MAX_ASSOCIATIONS) {
            throw new InvalidBatchException("report has " + report.associations().size()
                    + " associations, limit is " + MAX_ASSOCIATIONS);
        }
        for (int i = 0; i < report.entities().size(); i++) {
            MappingReport.EntityMapping e = report.entities().get(i);
            String prefix = "entities[" + i + "].";
            requireText(prefix + "name", e.name(), MAX_MAPPING_NAME);
            optionalText(prefix + "className", e.className(), MAX_MAPPING_NAME);
            requireText(prefix + "table", e.table(), MAX_MAPPING_NAME);
            optionalText(prefix + "sequence", e.sequence(), MAX_MAPPING_NAME);
            if (e.allocationSize() < 0 || e.batchSize() < 0) {
                throw new InvalidBatchException(prefix + "allocationSize or batchSize is negative");
            }
        }
        for (int i = 0; i < report.associations().size(); i++) {
            MappingReport.AssociationMapping a = report.associations().get(i);
            String prefix = "associations[" + i + "].";
            requireText(prefix + "entity", a.entity(), MAX_MAPPING_NAME);
            requireText(prefix + "attribute", a.attribute(), MAX_MAPPING_NAME);
            requireText(prefix + "targetTable", a.targetTable(), MAX_MAPPING_NAME);
            optionalText(prefix + "joinTable", a.joinTable(), MAX_MAPPING_NAME);
            optionalText(prefix + "mappedBy", a.mappedBy(), MAX_MAPPING_NAME);
            optionalText(prefix + "keyColumn", a.keyColumn(), MAX_MAPPING_NAME);
            if (a.batchSize() < 0) {
                throw new InvalidBatchException(prefix + "batchSize is negative");
            }
        }
    }

    /**
     * Checks the result of a version test (ADR 0093): version, lengths and counts.
     *
     * @throws InvalidBatchException with a message that contains field names and limits only
     */
    public void validate(VersionTestReport report) {
        if (report.protocolVersion() != Protocol.VERSION) {
            throw new InvalidBatchException("unsupported protocolVersion " + report.protocolVersion()
                    + ", expected " + Protocol.VERSION);
        }
        requireText("beforeVersion", report.beforeVersion(), MAX_APP_VERSION);
        requireText("afterVersion", report.afterVersion(), MAX_APP_VERSION);
        optionalText("name", report.name(), MAX_SCENARIO);
        requireText("measure", report.measure(), MAX_ENDPOINT);
        epochMillis("finishedAtEpochMillis", report.finishedAtEpochMillis());
        fields("differentFields", report.differentFields());
        fields("notCompared", report.notCompared());
        atMost("changedStatements", report.changedStatements().size(), MAX_CHANGED_STATEMENTS);
        for (int i = 0; i < report.changedStatements().size(); i++) {
            requireText("changedStatements[" + i + "].sql", report.changedStatements().get(i).sql(), Integer.MAX_VALUE);
        }
    }

    private static void fields(String list, List<String> names) {
        atMost(list, names.size(), MAX_FIELDS);
        for (int i = 0; i < names.size(); i++) {
            requireText(list + "[" + i + "]", names.get(i), MAX_FIELD);
        }
    }

    private static void atMost(String list, int size, int max) {
        if (size > max) {
            throw new InvalidBatchException(list + " has " + size + " entries, limit is " + max);
        }
    }

    private static void validate(String prefix, RequestEvent r) {
        requireText(prefix + "requestId", r.requestId(), MAX_REQUEST_ID);
        requireText(prefix + "endpoint", r.endpoint(), MAX_ENDPOINT);
        epochMillis(prefix + "startedAtEpochMillis", r.startedAtEpochMillis());
        if (r.databaseNanos() > r.durationNanos()) {
            throw new InvalidBatchException(prefix + "databaseNanos is larger than durationNanos");
        }
        ConnectionUse c = r.connection();
        if (c != null) {
            epochMillis(prefix + "connection.idleSinceEpochMillis", c.idleSinceEpochMillis());
            if (c.databaseNanos() > c.heldNanos() || c.idleNanos() > c.heldNanos()) {
                throw new InvalidBatchException(prefix + "connection.databaseNanos or idleNanos is larger than"
                        + " heldNanos");
            }
        }
    }

    private static void validate(String prefix, StatementEvent s) {
        requireText(prefix + "sql", s.sql(), Integer.MAX_VALUE);
        optionalText(prefix + "requestId", s.requestId(), MAX_REQUEST_ID);
        optionalText(prefix + "endpoint", s.endpoint(), MAX_ENDPOINT);
        epochMillis(prefix + "startedAtEpochMillis", s.startedAtEpochMillis());
        CodeLocation location = s.location();
        if (location != null) {
            optionalText(prefix + "location.className", location.className(), MAX_LOCATION_CLASS);
            optionalText(prefix + "location.methodName", location.methodName(), MAX_LOCATION_METHOD);
            if (location.lineNumber() < -1) {
                throw new InvalidBatchException(prefix + "location.lineNumber is below -1");
            }
        }
        List<ParamShape> params = s.params();
        for (int j = 0; j < params.size(); j++) {
            text(prefix + "params[" + j + "].jdbcType", params.get(j).jdbcType(), MAX_JDBC_TYPE);
        }
    }

    private static void requireText(String field, String value, int max) {
        if (value.isBlank()) {
            throw new InvalidBatchException(field + " is blank");
        }
        text(field, value, max);
    }

    /**
     * Null or a non-blank value: the database stores a missing value as NULL and rejects blank strings
     * ({@code CHECK (btrim(...) <> '')} on endpoint, code location and request id).
     */
    private static void optionalText(String field, String value, int max) {
        if (value != null && value.isBlank()) {
            throw new InvalidBatchException(field + " is blank");
        }
        text(field, value, max);
    }

    /** Length limit and no NUL character, which PostgreSQL text and jsonb values cannot hold. */
    private static void text(String field, String value, int max) {
        if (value == null) {
            return;
        }
        if (value.length() > max) {
            throw new InvalidBatchException(field + " is longer than " + max + " characters");
        }
        if (value.indexOf('\u0000') >= 0) {
            throw new InvalidBatchException(field + " contains a NUL character");
        }
    }

    private static void epochMillis(String field, long value) {
        if (value < 0 || value > MAX_EPOCH_MILLIS) {
            throw new InvalidBatchException(field + " is outside 1970-01-01..9999-12-31");
        }
    }
}
