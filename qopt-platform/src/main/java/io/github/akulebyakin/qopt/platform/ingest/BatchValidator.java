package io.github.akulebyakin.qopt.platform.ingest;

import java.util.List;

import io.github.akulebyakin.qopt.protocol.CodeLocation;
import io.github.akulebyakin.qopt.protocol.EventBatch;
import io.github.akulebyakin.qopt.protocol.ParamShape;
import io.github.akulebyakin.qopt.protocol.Protocol;
import io.github.akulebyakin.qopt.protocol.StatementEvent;

/**
 * Checks a parsed batch against the protocol version, the statement limit and what the columns of V3__ingest.sql
 * accept (lengths, no NUL characters, timestamp range), so that a valid batch cannot fail in the database.
 * The record constructors in qopt-protocol already reject nulls and negative values during parsing.
 */
public class BatchValidator {

    static final int MAX_APP_NAME = 200;
    static final int MAX_COLLECTOR_VERSION = 50;
    static final int MAX_REQUEST_ID = 100;
    static final int MAX_ENDPOINT = 500;
    static final int MAX_LOCATION_CLASS = 500;
    static final int MAX_LOCATION_METHOD = 200;
    static final int MAX_JDBC_TYPE = 64;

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
        epochMillis("sentAtEpochMillis", batch.sentAtEpochMillis());
        List<StatementEvent> statements = batch.statements();
        if (statements.size() > maxStatements) {
            throw new InvalidBatchException("batch has " + statements.size() + " statements, limit is " + maxStatements);
        }
        for (int i = 0; i < statements.size(); i++) {
            validate("statements[" + i + "].", statements.get(i));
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
