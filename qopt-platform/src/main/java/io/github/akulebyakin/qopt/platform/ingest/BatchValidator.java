package io.github.akulebyakin.qopt.platform.ingest;

import java.util.List;

import io.github.akulebyakin.qopt.protocol.CodeLocation;
import io.github.akulebyakin.qopt.protocol.EventBatch;
import io.github.akulebyakin.qopt.protocol.Protocol;
import io.github.akulebyakin.qopt.protocol.StatementEvent;

/**
 * Checks a parsed batch against the protocol version, the statement limit and the column sizes of V3__ingest.sql.
 * The record constructors in qopt-protocol already reject nulls and negative values during parsing.
 */
public class BatchValidator {

    static final int MAX_APP_NAME = 200;
    static final int MAX_COLLECTOR_VERSION = 50;
    static final int MAX_REQUEST_ID = 100;
    static final int MAX_ENDPOINT = 500;
    static final int MAX_LOCATION_CLASS = 500;
    static final int MAX_LOCATION_METHOD = 200;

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
        List<StatementEvent> statements = batch.statements();
        if (statements.size() > maxStatements) {
            throw new InvalidBatchException("batch has " + statements.size() + " statements, limit is " + maxStatements);
        }
        for (int i = 0; i < statements.size(); i++) {
            validate("statements[" + i + "].", statements.get(i));
        }
    }

    private static void validate(String prefix, StatementEvent s) {
        if (s.sql().isBlank()) {
            throw new InvalidBatchException(prefix + "sql is blank");
        }
        maxLength(prefix + "requestId", s.requestId(), MAX_REQUEST_ID);
        maxLength(prefix + "endpoint", s.endpoint(), MAX_ENDPOINT);
        CodeLocation location = s.location();
        if (location != null) {
            maxLength(prefix + "location.className", location.className(), MAX_LOCATION_CLASS);
            maxLength(prefix + "location.methodName", location.methodName(), MAX_LOCATION_METHOD);
        }
    }

    private static void requireText(String field, String value, int max) {
        if (value.isBlank()) {
            throw new InvalidBatchException(field + " is blank");
        }
        maxLength(field, value, max);
    }

    private static void maxLength(String field, String value, int max) {
        if (value != null && value.length() > max) {
            throw new InvalidBatchException(field + " is longer than " + max + " characters");
        }
    }
}
