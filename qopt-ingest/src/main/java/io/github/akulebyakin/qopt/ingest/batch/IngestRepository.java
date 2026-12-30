package io.github.akulebyakin.qopt.ingest.batch;

import java.sql.SQLException;
import java.sql.Timestamp;
import java.sql.Types;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.Function;
import java.util.function.ToLongFunction;

import io.github.akulebyakin.qopt.commons.workload.StatementFingerprint;
import io.github.akulebyakin.qopt.protocol.CodeLocation;
import io.github.akulebyakin.qopt.protocol.ConnectionUse;
import io.github.akulebyakin.qopt.protocol.EventBatch;
import io.github.akulebyakin.qopt.protocol.MappingReport;
import io.github.akulebyakin.qopt.protocol.QueueLag;
import io.github.akulebyakin.qopt.protocol.RunOutcome;
import io.github.akulebyakin.qopt.protocol.StatementEvent;
import io.github.akulebyakin.qopt.protocol.VersionTestReport;
import tools.jackson.databind.json.JsonMapper;

import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowCallbackHandler;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/**
 * Stores collector batches (US1.1) in the normalized workload tables (V7, docs/database/design.md section 2): the
 * values that statements share (endpoint, code location, fingerprint, SQL text) are stored once per project and
 * referenced. One batch is one transaction: stored completely or not at all.
 */
@Repository
public class IngestRepository {

    private static final int JDBC_BATCH = 500;

    private final JdbcTemplate jdbc;
    private final JsonMapper json;

    /** Public for the qopt-platform test fixtures, which store batches through SQL until step B11. */
    public IngestRepository(JdbcTemplate jdbc, JsonMapper json) {
        this.jdbc = jdbc;
        this.json = json;
    }

    private record Location(String className, String methodName, int lineNumber) {
    }

    /**
     * Stores the batch with all its statements and requests in one transaction; returns the batch id. Shared rows are created with
     * {@code INSERT ... ON CONFLICT DO NOTHING} on their unique keys and then read back, so two parallel batches
     * with the same SQL never create duplicates; keys are inserted in sorted order, so two such transactions take
     * their row locks in the same order. The fingerprint (US2.1) is computed here, so an analysis running
     * concurrently never sees a statement without one.
     */
    @Transactional
    public long store(long projectId, EventBatch batch, Instant receivedAt) {
        long batchId = Objects.requireNonNull(jdbc.queryForObject("""
                INSERT INTO ingest_batch (project_id, received_at, sent_at, protocol_version, app_name,
                                          collector_version, dropped_events, statement_count, source)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?) RETURNING id""", Long.class,
                projectId, Timestamp.from(receivedAt), new Timestamp(batch.sentAtEpochMillis()),
                batch.protocolVersion(), batch.appName(), batch.collectorVersion(), batch.droppedEvents(),
                batch.statements().size(), batch.source().name()), "the insert into ingest_batch returned no id");
        List<StatementEvent> statements = batch.statements();
        Collection<RequestRow> requests = RequestRow.of(batch);
        Map<String, Long> endpoints = endpointIds(projectId, statements, requests);
        storeRequests(projectId, batch, requests, endpoints);
        if (statements.isEmpty()) {
            return batchId;
        }
        Map<Location, Long> locations = locationIds(projectId, statements);
        Map<String, Long> texts = textIds(projectId, statements);
        jdbc.batchUpdate("""
                INSERT INTO statement_event (project_id, batch_id, statement_text_id, endpoint_id, code_location_id,
                                             request_id, started_at, duration_ns, params, batch_size, success, rows_read,
                                             rows_repeated, transaction_no)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?::jsonb, ?, ?, ?, ?, ?)""",
                statements, JDBC_BATCH, (ps, s) -> {
                    ps.setLong(1, projectId);
                    ps.setLong(2, batchId);
                    ps.setLong(3, texts.get(s.sql()));
                    setNullableLong(ps, 4, s.endpoint() == null ? null : endpoints.get(s.endpoint()));
                    Location location = location(s);
                    setNullableLong(ps, 5, location == null ? null : locations.get(location));
                    ps.setString(6, s.requestId());
                    ps.setTimestamp(7, new Timestamp(s.startedAtEpochMillis()));
                    ps.setLong(8, s.durationNanos());
                    ps.setString(9, json.writeValueAsString(s.params()));
                    ps.setInt(10, s.batchSize());
                    ps.setBoolean(11, s.success());
                    setNullableLong(ps, 12, s.rowsRead());
                    setNullableLong(ps, 13, s.rowsRepeated());
                    setNullableLong(ps, 14, s.transaction() == null ? null : s.transaction().longValue());
                });
        addToQueryTotals(batchId);
        return batchId;
    }

    /**
     * Adds the stored statements of the batch to the hourly totals per query (ADR 0112), in the transaction of the
     * batch, so the totals always equal the sum of the rows. Updated in key order, as the totals per endpoint.
     */
    private void addToQueryTotals(long batchId) {
        jdbc.update("""
                INSERT INTO query_hourly AS h (project_id, hour, fingerprint_id, endpoint_id, code_location_id, source,
                                               duration_bucket, executions, failed, duration_ns, min_duration_ns,
                                               max_duration_ns, rows_read, rows_counted)
                SELECT s.project_id, date_trunc('hour', s.started_at, 'UTC') AS hour, t.fingerprint_id, s.endpoint_id,
                       s.code_location_id, b.source, duration_bucket(s.duration_ns) AS bucket, count(*),
                       count(*) FILTER (WHERE NOT s.success), sum(s.duration_ns), min(s.duration_ns),
                       max(s.duration_ns), coalesce(sum(s.rows_read), 0), count(s.rows_read)
                  FROM statement_event s
                  JOIN statement_text t ON t.id = s.statement_text_id
                  JOIN ingest_batch b ON b.id = s.batch_id
                 WHERE s.batch_id = ?
                 GROUP BY s.project_id, hour, t.fingerprint_id, s.endpoint_id, s.code_location_id, b.source, bucket
                 ORDER BY hour, t.fingerprint_id, s.endpoint_id, s.code_location_id, b.source, bucket
                ON CONFLICT ON CONSTRAINT query_hourly_uq DO UPDATE
                   SET executions = h.executions + EXCLUDED.executions,
                       failed = h.failed + EXCLUDED.failed,
                       duration_ns = h.duration_ns + EXCLUDED.duration_ns,
                       min_duration_ns = least(h.min_duration_ns, EXCLUDED.min_duration_ns),
                       max_duration_ns = greatest(h.max_duration_ns, EXCLUDED.max_duration_ns),
                       rows_read = h.rows_read + EXCLUDED.rows_read,
                       rows_counted = h.rows_counted + EXCLUDED.rows_counted""", batchId);
    }

    /** Stores a validated mapping report (ADR 0064) as received and returns its id. */
    public long storeMapping(long projectId, MappingReport report, Instant receivedAt) {
        return Objects.requireNonNull(jdbc.queryForObject("""
                INSERT INTO mapping_report (project_id, received_at, sent_at, app_name, collector_version,
                                            orm_version, entity_count, report)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?::jsonb) RETURNING id""", Long.class,
                projectId, Timestamp.from(receivedAt), new Timestamp(report.sentAtEpochMillis()), report.appName(),
                report.collectorVersion(), report.ormVersion(), report.entities().size(),
                json.writeValueAsString(report)), "the insert into mapping_report returned no id");
    }

    /**
     * Stores a validated version test (ADR 0093) as received and returns its id. The changed statements get the same
     * fingerprints as recorded ones, so the work that also sends them can be found.
     */
    public long storeVersionTest(long projectId, VersionTestReport report, Instant receivedAt) {
        String[] fingerprints = report.changedStatements().stream()
                .map(s -> StatementFingerprint.of(s.sql())).distinct().sorted().toArray(String[]::new);
        return Objects.requireNonNull(jdbc.queryForObject("""
                INSERT INTO version_test (project_id, received_at, tested_at, before_version, after_version, measure,
                                          scenario, outcome, changed_fingerprints, report)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?::jsonb) RETURNING id""", Long.class,
                projectId, Timestamp.from(receivedAt), new Timestamp(report.finishedAtEpochMillis()),
                report.beforeVersion(), report.afterVersion(), report.measure(), report.name(),
                report.outcome().name(), array("text", (Object[]) fingerprints), json.writeValueAsString(report)),
                "the insert into version_test returned no id");
    }

    /**
     * Stores the requests and adds them to the hourly totals in one statement (ADR 0076), so the totals always equal the
     * sum of the rows. A request id that is already stored is not counted again; only an old collector, which does not
     * measure requests, can split one over two batches, and then its database time is added. The totals are updated in
     * key order, so two parallel batches take their row locks in the same order.
     */
    private void storeRequests(long projectId, EventBatch batch, Collection<RequestRow> requests,
                               Map<String, Long> endpoints) {
        if (requests.isEmpty()) {
            return;
        }
        List<RequestRow> rows = requests.stream().sorted(Comparator.comparing(RequestRow::requestId)).toList();
        jdbc.update("""
                WITH stored AS (
                    INSERT INTO request_event (project_id, request_id, endpoint_id, source, started_at, duration_ns,
                                               database_ns, statement_count, connection_ns,
                                               connection_database_ns, idle_ns, idle_since,
                                               idle_in_transaction, app_version, failed, http_status, attempt,
                                               waited_ns)
                    SELECT ?, k.r, k.e, ?, to_timestamp(k.s / 1000.0), k.d, k.b, k.n, k.ch, k.cd, k.ci,
                           to_timestamp(k.cs / 1000.0), k.ct, ?, k.f, k.h, k.a, k.w
                      FROM unnest(?::varchar[], ?::bigint[], ?::bigint[], ?::bigint[], ?::bigint[], ?::int[],
                                  ?::bigint[], ?::bigint[], ?::bigint[], ?::bigint[], ?::boolean[], ?::boolean[],
                                  ?::int[], ?::int[], ?::bigint[])
                           WITH ORDINALITY AS k (r, e, s, d, b, n, ch, cd, ci, cs, ct, f, h, a, w, o)
                     ORDER BY k.o
                    ON CONFLICT (project_id, request_id) DO UPDATE
                       SET database_ns = request_event.database_ns + EXCLUDED.database_ns,
                           statement_count = request_event.statement_count + EXCLUDED.statement_count
                     WHERE request_event.duration_ns IS NULL AND EXCLUDED.duration_ns IS NULL
                    RETURNING new.project_id, new.endpoint_id, new.source, new.started_at, new.duration_ns,
                              new.database_ns - coalesce(old.database_ns, 0) AS database_ns,
                              new.statement_count - coalesce(old.statement_count, 0) AS statement_count,
                              CASE WHEN old.request_id IS NULL THEN 1 ELSE 0 END AS requests,
                              new.failed, new.attempt, new.waited_ns)
                INSERT INTO endpoint_hourly AS h (project_id, hour, endpoint_id, source, duration_bucket, requests,
                                                  duration_ns, database_ns, statement_count, min_duration_ns,
                                                  max_duration_ns, outcomes, failed, retried, waits, waited_ns)
                SELECT project_id, date_trunc('hour', started_at, 'UTC') AS hour, endpoint_id, source,
                       duration_bucket(duration_ns) AS bucket, sum(requests), coalesce(sum(duration_ns), 0),
                       sum(database_ns), sum(statement_count), min(duration_ns), max(duration_ns),
                       count(failed), count(*) FILTER (WHERE failed), count(*) FILTER (WHERE attempt > 1),
                       count(waited_ns), coalesce(sum(waited_ns), 0)
                  FROM stored
                 GROUP BY project_id, date_trunc('hour', started_at, 'UTC'), endpoint_id, source,
                          duration_bucket(duration_ns)
                 ORDER BY hour, endpoint_id, source, bucket
                ON CONFLICT (project_id, hour, endpoint_id, source, duration_bucket) DO UPDATE
                   SET requests = h.requests + EXCLUDED.requests,
                       duration_ns = h.duration_ns + EXCLUDED.duration_ns,
                       database_ns = h.database_ns + EXCLUDED.database_ns,
                       statement_count = h.statement_count + EXCLUDED.statement_count,
                       min_duration_ns = least(h.min_duration_ns, EXCLUDED.min_duration_ns),
                       max_duration_ns = greatest(h.max_duration_ns, EXCLUDED.max_duration_ns),
                       outcomes = h.outcomes + EXCLUDED.outcomes, failed = h.failed + EXCLUDED.failed,
                       retried = h.retried + EXCLUDED.retried, waits = h.waits + EXCLUDED.waits,
                       waited_ns = h.waited_ns + EXCLUDED.waited_ns""",
                projectId, batch.source().name(), batch.appVersion(),
                array("varchar", rows.stream().map(RequestRow::requestId).toArray()),
                array("int8", rows.stream().map(r -> endpoints.get(r.endpoint())).toArray()),
                array("int8", rows.stream().map(RequestRow::startedAtEpochMillis).toArray()),
                array("int8", rows.stream().map(RequestRow::durationNanos).toArray()),
                array("int8", rows.stream().map(RequestRow::databaseNanos).toArray()),
                array("int4", rows.stream().map(RequestRow::statements).toArray()),
                connections(rows, ConnectionUse::heldNanos), connections(rows, ConnectionUse::databaseNanos),
                connections(rows, ConnectionUse::idleNanos), connections(rows, ConnectionUse::idleSinceEpochMillis),
                array("bool", rows.stream().map(RequestRow::connection)
                        .map(use -> use == null ? null : use.idleInTransaction()).toArray()),
                outcomes("bool", rows, RunOutcome::failed), outcomes("int4", rows, RunOutcome::httpStatus),
                outcomes("int4", rows, RunOutcome::attempt), outcomes("int8", rows, RunOutcome::waitedNanos));
    }

    private Object outcomes(String type, List<RequestRow> rows, Function<RunOutcome, Object> value) {
        return array(type, rows.stream().map(RequestRow::outcome)
                .map(outcome -> outcome == null ? null : value.apply(outcome)).toArray());
    }

    /** Replaces the last reading of each topic; sorted, so that two batches take their row locks in the same order. */
    public void storeQueues(long projectId, List<QueueLag> queues, Instant receivedAt) {
        if (queues == null || queues.isEmpty()) {
            return;
        }
        List<QueueLag> sorted = queues.stream()
                .sorted(Comparator.comparing(QueueLag::group).thenComparing(QueueLag::topic)).toList();
        jdbc.batchUpdate("""
                INSERT INTO kafka_lag AS k (project_id, consumer_group, topic, messages, reported_at)
                VALUES (?, ?, ?, ?, ?)
                ON CONFLICT (project_id, consumer_group, topic) DO UPDATE
                   SET messages = EXCLUDED.messages, reported_at = EXCLUDED.reported_at
                 WHERE k.reported_at <= EXCLUDED.reported_at""", sorted, JDBC_BATCH, (ps, q) -> {
                    ps.setLong(1, projectId);
                    ps.setString(2, q.group());
                    ps.setString(3, q.topic());
                    ps.setLong(4, q.messages());
                    ps.setTimestamp(5, Timestamp.from(receivedAt));
                });
    }

    private Object connections(List<RequestRow> rows, ToLongFunction<ConnectionUse> value) {
        return array("int8", rows.stream().map(RequestRow::connection)
                .map(use -> use == null ? null : (Object) value.applyAsLong(use)).toArray());
    }

    private Map<String, Long> endpointIds(long projectId, List<StatementEvent> statements,
                                          Collection<RequestRow> requests) {
        TreeSet<String> names = new TreeSet<>();
        statements.stream().map(StatementEvent::endpoint).filter(Objects::nonNull).forEach(names::add);
        requests.stream().map(RequestRow::endpoint).forEach(names::add);
        Map<String, Long> ids = new HashMap<>();
        if (names.isEmpty()) {
            return ids;
        }
        Object array = array("varchar", names.toArray());
        jdbc.update("""
                INSERT INTO endpoint (project_id, name)
                SELECT ?, n FROM unnest(?::varchar[]) AS n ORDER BY n
                ON CONFLICT (project_id, name) DO NOTHING""", projectId, array);
        jdbc.query("SELECT id, name FROM endpoint WHERE project_id = ? AND name = ANY (?::varchar[])",
                (RowCallbackHandler) rs -> ids.put(rs.getString(2), rs.getLong(1)), projectId, array);
        return ids;
    }

    private Map<Location, Long> locationIds(long projectId, List<StatementEvent> statements) {
        TreeSet<Location> keys = new TreeSet<>((a, b) -> {
            int c = a.className().compareTo(b.className());
            c = c != 0 ? c : a.methodName().compareTo(b.methodName());
            return c != 0 ? c : Integer.compare(a.lineNumber(), b.lineNumber());
        });
        statements.stream().map(IngestRepository::location).filter(Objects::nonNull).forEach(keys::add);
        Map<Location, Long> ids = new HashMap<>();
        if (keys.isEmpty()) {
            return ids;
        }
        Object classes = array("varchar", keys.stream().map(Location::className).toArray());
        Object methods = array("varchar", keys.stream().map(Location::methodName).toArray());
        Object lines = array("int4", keys.stream().map(Location::lineNumber).toArray());
        jdbc.update("""
                INSERT INTO code_location (project_id, class_name, method_name, line_number)
                SELECT ?, c, m, l FROM unnest(?::varchar[], ?::varchar[], ?::int[]) WITH ORDINALITY AS k (c, m, l, o)
                ORDER BY o
                ON CONFLICT (project_id, class_name, method_name, line_number) DO NOTHING""",
                projectId, classes, methods, lines);
        jdbc.query("""
                SELECT l.id, l.class_name, l.method_name, l.line_number
                FROM code_location l
                JOIN unnest(?::varchar[], ?::varchar[], ?::int[]) AS k (c, m, n)
                  ON l.class_name = k.c AND l.method_name = k.m AND l.line_number = k.n
                WHERE l.project_id = ?""",
                (RowCallbackHandler) rs -> ids.put(new Location(rs.getString(2), rs.getString(3), rs.getInt(4)),
                        rs.getLong(1)), classes, methods, lines, projectId);
        return ids;
    }

    /** Fingerprints first (the SQL text references its fingerprint), then the SQL texts; returns id per SQL text. */
    private Map<String, Long> textIds(long projectId, List<StatementEvent> statements) {
        TreeMap<String, String> textBySha = new TreeMap<>();
        TreeMap<String, String> fingerprintSqlByHash = new TreeMap<>();
        for (StatementEvent s : statements) {
            textBySha.putIfAbsent(StatementFingerprint.sha256(s.sql()), s.sql());
            String fingerprintSql = StatementFingerprint.normalize(s.sql());
            fingerprintSqlByHash.putIfAbsent(StatementFingerprint.sha256(fingerprintSql), fingerprintSql);
        }
        Object hashes = array("varchar", fingerprintSqlByHash.keySet().toArray());
        jdbc.update("""
                INSERT INTO query_fingerprint (project_id, fingerprint, fingerprint_sql)
                SELECT ?, h, t FROM unnest(?::varchar[], ?::text[]) WITH ORDINALITY AS k (h, t, o) ORDER BY o
                ON CONFLICT (project_id, fingerprint) DO NOTHING""",
                projectId, hashes, array("text", fingerprintSqlByHash.values().toArray()));
        List<String> shas = new ArrayList<>(textBySha.keySet());
        List<String> textFingerprints = new ArrayList<>();
        for (String sql : textBySha.values()) {
            textFingerprints.add(StatementFingerprint.of(sql));
        }
        Object shaArray = array("varchar", shas.toArray());
        jdbc.update("""
                INSERT INTO statement_text (project_id, sql_sha256, normalized_sql, fingerprint_id)
                SELECT ?, k.s, k.t, f.id
                FROM unnest(?::varchar[], ?::text[], ?::varchar[]) WITH ORDINALITY AS k (s, t, h, o)
                JOIN query_fingerprint f ON f.project_id = ? AND f.fingerprint = k.h
                ORDER BY k.o
                ON CONFLICT (project_id, sql_sha256) DO NOTHING""",
                projectId, shaArray, array("text", textBySha.values().toArray()),
                array("varchar", textFingerprints.toArray()), projectId);
        Map<String, Long> idBySha = new HashMap<>();
        jdbc.query("SELECT id, sql_sha256 FROM statement_text WHERE project_id = ? AND sql_sha256 = ANY (?::varchar[])",
                (RowCallbackHandler) rs -> idBySha.put(rs.getString(2), rs.getLong(1)), projectId, shaArray);
        Map<String, Long> idBySql = new HashMap<>();
        textBySha.forEach((sha, sql) -> idBySql.put(sql, idBySha.get(sha)));
        return idBySql;
    }

    private static Location location(StatementEvent s) {
        CodeLocation l = s.location();
        return l == null || l.className() == null || l.methodName() == null
                ? null : new Location(l.className(), l.methodName(), l.lineNumber());
    }

    private Object array(String type, Object[] values) {
        return jdbc.execute((ConnectionCallback<java.sql.Array>) c -> c.createArrayOf(type, values));
    }

    private static void setNullableLong(java.sql.PreparedStatement ps, int index, Long value) throws SQLException {
        if (value == null) {
            ps.setNull(index, Types.BIGINT);
        } else {
            ps.setLong(index, value);
        }
    }
}
