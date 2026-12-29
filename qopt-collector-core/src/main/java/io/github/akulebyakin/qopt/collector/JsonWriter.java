package io.github.akulebyakin.qopt.collector;

import java.util.List;
import java.util.Map;

import io.github.akulebyakin.qopt.protocol.CodeLocation;
import io.github.akulebyakin.qopt.protocol.ConnectionUse;
import io.github.akulebyakin.qopt.protocol.EventBatch;
import io.github.akulebyakin.qopt.protocol.MappingReport;
import io.github.akulebyakin.qopt.protocol.ParamShape;
import io.github.akulebyakin.qopt.protocol.QueueLag;
import io.github.akulebyakin.qopt.protocol.RequestEvent;
import io.github.akulebyakin.qopt.protocol.RunOutcome;
import io.github.akulebyakin.qopt.protocol.StatementEvent;

/**
 * Hand-written JSON for {@link EventBatch} as specified in {@code qopt-protocol/README.md} (no Jackson, ADR 0008).
 * Field names are the record component names.
 */
public final class JsonWriter {

    private static final char[] HEX = "0123456789abcdef".toCharArray();

    private JsonWriter() {
    }

    public static String write(EventBatch batch) {
        StringBuilder sb = new StringBuilder(256 + batch.statements().size() * 256);
        sb.append('{');
        field(sb, "protocolVersion").append(batch.protocolVersion()).append(',');
        field(sb, "appName");
        string(sb, batch.appName()).append(',');
        field(sb, "collectorVersion");
        string(sb, batch.collectorVersion()).append(',');
        field(sb, "sentAtEpochMillis").append(batch.sentAtEpochMillis()).append(',');
        field(sb, "droppedEvents").append(batch.droppedEvents()).append(',');
        field(sb, "statements").append('[');
        boolean first = true;
        for (StatementEvent e : batch.statements()) {
            if (!first) {
                sb.append(',');
            }
            first = false;
            statement(sb, e);
        }
        sb.append("],");
        field(sb, "source");
        string(sb, batch.source().name()).append(',');
        field(sb, "requests");
        requests(sb, batch.requests());
        sb.append(',');
        field(sb, "appVersion");
        string(sb, batch.appVersion());
        // an older platform rejects a field it does not know, so the new ones appear only when they are used
        if (batch.queues() != null) {
            queues(sb, batch.queues());
        }
        return sb.append('}').toString();
    }

    private static void queues(StringBuilder sb, List<QueueLag> queues) {
        field(sb.append(','), "queues").append('[');
        boolean first = true;
        for (QueueLag q : queues) {
            if (!first) {
                sb.append(',');
            }
            first = false;
            field(sb.append('{'), "group");
            string(sb, q.group()).append(',');
            field(sb, "topic");
            string(sb, q.topic()).append(',');
            field(sb, "messages").append(q.messages()).append('}');
        }
        sb.append(']');
    }

    private static void outcome(StringBuilder sb, RunOutcome o) {
        field(sb.append(','), "outcome").append('{');
        field(sb, "failed").append(o.failed());
        if (o.httpStatus() != null) {
            field(sb.append(','), "httpStatus").append(o.httpStatus());
        }
        if (o.attempt() != null) {
            field(sb.append(','), "attempt").append(o.attempt());
        }
        if (o.waitedNanos() != null) {
            field(sb.append(','), "waitedNanos").append(o.waitedNanos());
        }
        sb.append('}');
    }

    private static void requests(StringBuilder sb, List<RequestEvent> requests) {
        if (requests == null) {
            sb.append("null");
            return;
        }
        sb.append('[');
        boolean first = true;
        for (RequestEvent r : requests) {
            if (!first) {
                sb.append(',');
            }
            first = false;
            sb.append('{');
            field(sb, "requestId");
            string(sb, r.requestId()).append(',');
            field(sb, "endpoint");
            string(sb, r.endpoint()).append(',');
            field(sb, "startedAtEpochMillis").append(r.startedAtEpochMillis()).append(',');
            field(sb, "durationNanos").append(r.durationNanos()).append(',');
            field(sb, "databaseNanos").append(r.databaseNanos()).append(',');
            field(sb, "statements").append(r.statements());
            ConnectionUse c = r.connection();
            if (c != null) {
                field(sb.append(','), "connection").append('{');
                field(sb, "heldNanos").append(c.heldNanos()).append(',');
                field(sb, "databaseNanos").append(c.databaseNanos()).append(',');
                field(sb, "idleNanos").append(c.idleNanos()).append(',');
                field(sb, "idleSinceEpochMillis").append(c.idleSinceEpochMillis()).append(',');
                field(sb, "idleInTransaction").append(c.idleInTransaction()).append('}');
            }
            if (r.outcome() != null) {
                outcome(sb, r.outcome());
            }
            sb.append('}');
        }
        sb.append(']');
    }

    /** The mapping report (ADR 0064); same rules as a batch: record component names, nulls written as null. */
    public static String write(MappingReport report) {
        StringBuilder sb = new StringBuilder(512 + report.associations().size() * 160);
        sb.append('{');
        field(sb, "protocolVersion").append(report.protocolVersion()).append(',');
        field(sb, "appName");
        string(sb, report.appName()).append(',');
        field(sb, "collectorVersion");
        string(sb, report.collectorVersion()).append(',');
        field(sb, "sentAtEpochMillis").append(report.sentAtEpochMillis()).append(',');
        field(sb, "ormVersion");
        string(sb, report.ormVersion()).append(',');
        field(sb, "openInView").append(report.openInView()).append(',');
        field(sb, "settings").append('{');
        boolean first = true;
        for (Map.Entry<String, String> setting : report.settings().entrySet()) {
            if (!first) {
                sb.append(',');
            }
            first = false;
            string(sb, setting.getKey()).append(':');
            string(sb, setting.getValue());
        }
        sb.append("},");
        field(sb, "entities").append('[');
        first = true;
        for (MappingReport.EntityMapping e : report.entities()) {
            if (!first) {
                sb.append(',');
            }
            first = false;
            sb.append('{');
            field(sb, "name");
            string(sb, e.name()).append(',');
            field(sb, "className");
            string(sb, e.className()).append(',');
            field(sb, "table");
            string(sb, e.table()).append(',');
            field(sb, "idGeneration");
            string(sb, e.idGeneration().name()).append(',');
            field(sb, "sequence");
            string(sb, e.sequence()).append(',');
            field(sb, "allocationSize").append(e.allocationSize()).append(',');
            field(sb, "batchSize").append(e.batchSize());
            sb.append('}');
        }
        sb.append("],");
        field(sb, "associations").append('[');
        first = true;
        for (MappingReport.AssociationMapping a : report.associations()) {
            if (!first) {
                sb.append(',');
            }
            first = false;
            sb.append('{');
            field(sb, "entity");
            string(sb, a.entity()).append(',');
            field(sb, "attribute");
            string(sb, a.attribute()).append(',');
            field(sb, "kind");
            string(sb, a.kind().name()).append(',');
            field(sb, "fetch");
            string(sb, a.fetch().name()).append(',');
            field(sb, "targetTable");
            string(sb, a.targetTable()).append(',');
            field(sb, "joinTable");
            string(sb, a.joinTable()).append(',');
            field(sb, "batchSize").append(a.batchSize()).append(',');
            field(sb, "mappedBy");
            string(sb, a.mappedBy()).append(',');
            field(sb, "declaredFetch");
            string(sb, a.declaredFetch() == null ? null : a.declaredFetch().name()).append(',');
            field(sb, "keyColumn");
            string(sb, a.keyColumn());
            sb.append('}');
        }
        sb.append("]}");
        return sb.toString();
    }

    private static void statement(StringBuilder sb, StatementEvent e) {
        sb.append('{');
        field(sb, "requestId");
        string(sb, e.requestId()).append(',');
        field(sb, "endpoint");
        string(sb, e.endpoint()).append(',');
        field(sb, "startedAtEpochMillis").append(e.startedAtEpochMillis()).append(',');
        field(sb, "durationNanos").append(e.durationNanos()).append(',');
        field(sb, "sql");
        string(sb, e.sql()).append(',');
        field(sb, "params").append('[');
        boolean first = true;
        for (ParamShape p : e.params()) {
            if (!first) {
                sb.append(',');
            }
            first = false;
            param(sb, p);
        }
        sb.append("],");
        field(sb, "location");
        location(sb, e.location()).append(',');
        field(sb, "batchSize").append(e.batchSize()).append(',');
        field(sb, "success").append(e.success());
        if (e.rowsRead() != null) {
            field(sb.append(','), "rowsRead").append(e.rowsRead());
        }
        if (e.rowsRepeated() != null) {
            field(sb.append(','), "rowsRepeated").append(e.rowsRepeated());
        }
        if (e.transaction() != null) {
            field(sb.append(','), "transaction").append(e.transaction());
        }
        sb.append('}');
    }

    private static void param(StringBuilder sb, ParamShape p) {
        sb.append('{');
        field(sb, "index").append(p.index()).append(',');
        field(sb, "jdbcType");
        string(sb, p.jdbcType()).append(',');
        field(sb, "isNull").append(p.isNull()).append(',');
        field(sb, "length");
        string(sb, p.length().name()).append(',');
        field(sb, "leadingWildcard").append(p.leadingWildcard()).append(',');
        field(sb, "trailingWildcard").append(p.trailingWildcard());
        sb.append('}');
    }

    private static StringBuilder location(StringBuilder sb, CodeLocation l) {
        if (l == null) {
            return sb.append("null");
        }
        sb.append('{');
        field(sb, "className");
        string(sb, l.className()).append(',');
        field(sb, "methodName");
        string(sb, l.methodName()).append(',');
        field(sb, "lineNumber").append(l.lineNumber());
        return sb.append('}');
    }

    private static StringBuilder field(StringBuilder sb, String name) {
        return sb.append('"').append(name).append("\":");
    }

    /** Appends a JSON string literal (RFC 8259): quote, backslash and control characters are escaped. */
    static StringBuilder string(StringBuilder sb, String s) {
        if (s == null) {
            return sb.append("null");
        }
        sb.append('"');
        int copied = 0; // the text between two escapes is copied in one piece: most strings have none
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            // control characters, and U+2028/U+2029 which break JavaScript consumers
            if (c >= 0x20 && c != '"' && c != '\\' && c != 0x2028 && c != 0x2029) {
                continue;
            }
            sb.append(s, copied, i);
            copied = i + 1;
            switch (c) {
                case '"' -> sb.append("\\\"");
                case '\\' -> sb.append("\\\\");
                case '\n' -> sb.append("\\n");
                case '\r' -> sb.append("\\r");
                case '\t' -> sb.append("\\t");
                case '\b' -> sb.append("\\b");
                case '\f' -> sb.append("\\f");
                default -> sb.append("\\u").append(HEX[(c >> 12) & 0xF]).append(HEX[(c >> 8) & 0xF])
                        .append(HEX[(c >> 4) & 0xF]).append(HEX[c & 0xF]);
            }
        }
        return sb.append(s, copied, s.length()).append('"');
    }
}
