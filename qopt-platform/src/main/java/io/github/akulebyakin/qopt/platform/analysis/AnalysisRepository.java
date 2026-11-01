package io.github.akulebyakin.qopt.platform.analysis;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.sql.Types;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Consumer;

import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowCallbackHandler;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/** Reads stored statements for the analysis and stores its results (V4). */
@Repository
public class AnalysisRepository {

    private static final int CHUNK = 1000;
    private static final TypeReference<List<NPlusOneAdvisor.OrmChange>> ORM_CHANGES = new TypeReference<>() {
    };

    private final JdbcTemplate jdbc;
    private final JdbcTemplate streaming;
    private final TransactionTemplate readOnly;
    private final JsonMapper json;

    AnalysisRepository(JdbcTemplate jdbc, PlatformTransactionManager transactions, JsonMapper json) {
        this.jdbc = jdbc;
        this.streaming = new JdbcTemplate(jdbc.getDataSource());
        this.streaming.setFetchSize(CHUNK);
        this.readOnly = new TransactionTemplate(transactions);
        this.readOnly.setReadOnly(true);
        this.json = json;
    }

    /** One fingerprint of one endpoint with its statistics, a sample statement and its most frequent code location. */
    public record FingerprintGroup(String fingerprint, String endpoint, String sql, long calls, long durationNanos,
                                   StatementRow.Location location) {
    }

    public boolean projectExists(long projectId) {
        return Boolean.TRUE.equals(jdbc.queryForObject("SELECT EXISTS (SELECT 1 FROM project WHERE id = ?)",
                Boolean.class, projectId));
    }

    /**
     * Computes the fingerprint of statements stored before ingest computed it (keyset pagination by id); returns the
     * number of rows updated. New rows get their fingerprint at ingest.
     */
    public int backfillFingerprints(long projectId) {
        int updated = 0;
        long after = 0;
        while (true) {
            List<Object[]> chunk = new ArrayList<>();
            jdbc.query("""
                    SELECT id, normalized_sql FROM statement_event
                    WHERE project_id = ? AND fingerprint IS NULL AND id > ? ORDER BY id LIMIT ?""",
                    (RowCallbackHandler) rs -> chunk.add(
                            new Object[] {Fingerprints.of(rs.getString(2)), rs.getLong(1)}),
                    projectId, after, CHUNK);
            if (chunk.isEmpty()) {
                return updated;
            }
            jdbc.batchUpdate("UPDATE statement_event SET fingerprint = ? WHERE id = ?", chunk);
            updated += chunk.size();
            after = (Long) chunk.get(chunk.size() - 1)[1];
        }
    }

    /** Statement count and number of distinct requests. */
    public long[] counts(long projectId) {
        return jdbc.queryForObject(
                "SELECT count(*), count(DISTINCT request_id) FROM statement_event"
                        + " WHERE project_id = ? AND fingerprint IS NOT NULL",
                (rs, n) -> new long[] {rs.getLong(1), rs.getLong(2)}, projectId);
    }

    /** Total statement time per endpoint (null key: statements without an endpoint). */
    public Map<String, Long> endpointTotals(long projectId) {
        Map<String, Long> totals = new HashMap<>();
        jdbc.query("SELECT endpoint, sum(duration_ns) FROM statement_event"
                        + " WHERE project_id = ? AND fingerprint IS NOT NULL GROUP BY endpoint",
                (RowCallbackHandler) rs -> totals.put(rs.getString(1), rs.getLong(2)), projectId);
        return totals;
    }

    /** Streams the statements of every request in execution order (start time, then arrival), one request at a time. */
    public void forEachRequest(long projectId, Consumer<List<StatementRow>> consumer) {
        readOnly.executeWithoutResult(status -> {
            List<StatementRow> current = new ArrayList<>();
            streaming.query("""
                    SELECT id, request_id, endpoint, duration_ns, normalized_sql, fingerprint,
                           location_class, location_method, location_line
                    FROM statement_event
                    WHERE project_id = ? AND request_id IS NOT NULL AND fingerprint IS NOT NULL
                    ORDER BY request_id, started_at, id""", (RowCallbackHandler) rs -> {
                StatementRow row = new StatementRow(rs.getLong(1), rs.getString(2), rs.getString(3), rs.getLong(4),
                        rs.getString(5), rs.getString(6), location(rs, 7));
                if (!current.isEmpty() && !current.get(0).requestId().equals(row.requestId())) {
                    consumer.accept(List.copyOf(current));
                    current.clear();
                }
                current.add(row);
            }, projectId);
            if (!current.isEmpty()) {
                consumer.accept(List.copyOf(current));
            }
        });
    }

    /** All fingerprint and endpoint groups of the project. */
    public List<FingerprintGroup> fingerprintGroups(long projectId) {
        Map<List<String>, StatementRow.Location> locations = new HashMap<>();
        jdbc.query("""
                SELECT DISTINCT ON (fingerprint, endpoint) fingerprint, endpoint,
                       location_class, location_method, location_line
                FROM (SELECT fingerprint, endpoint, location_class, location_method, location_line, count(*) AS n
                      FROM statement_event
                      WHERE project_id = ? AND location_class IS NOT NULL AND fingerprint IS NOT NULL
                      GROUP BY 1, 2, 3, 4, 5) t
                ORDER BY fingerprint, endpoint, n DESC, location_class, location_method, location_line""",
                (RowCallbackHandler) rs -> locations.put(key(rs.getString(1), rs.getString(2)), location(rs, 3)),
                projectId);
        return jdbc.query("""
                SELECT g.fingerprint, g.endpoint, s.normalized_sql, g.calls, g.duration
                FROM (SELECT fingerprint, endpoint, count(*) AS calls, sum(duration_ns) AS duration, min(id) AS sample
                      FROM statement_event WHERE project_id = ? AND fingerprint IS NOT NULL
                      GROUP BY fingerprint, endpoint) g
                JOIN statement_event s ON s.id = g.sample
                ORDER BY g.fingerprint, g.endpoint NULLS FIRST""",
                (rs, n) -> new FingerprintGroup(rs.getString(1), rs.getString(2), rs.getString(3), rs.getLong(4),
                        rs.getLong(5), locations.getOrDefault(key(rs.getString(1), rs.getString(2)),
                        StatementRow.Location.UNKNOWN)),
                projectId);
    }

    /** Prefix-shaped and total executions per parameter index of one fingerprint (from the stored value shapes). */
    public IndexAdvisor.LikeShapes likeShapes(long projectId, String fingerprint) {
        Map<Integer, long[]> counts = new HashMap<>();
        jdbc.query("""
                SELECT (p->>'index')::int,
                       count(*) FILTER (WHERE (p->>'trailingWildcard')::boolean
                                          AND NOT (p->>'leadingWildcard')::boolean),
                       count(*)
                FROM statement_event s, jsonb_array_elements(s.params) p
                WHERE s.project_id = ? AND s.fingerprint = ?
                GROUP BY 1""",
                (RowCallbackHandler) rs -> counts.put(rs.getInt(1), new long[] {rs.getLong(2), rs.getLong(3)}),
                projectId, fingerprint);
        return new IndexAdvisor.LikeShapes(counts);
    }

    /** A problem with its recommendations, not yet stored. */
    public record ProblemDraft(Problem problem, List<Recommendation> recommendations) {
    }

    /**
     * Stores the results of a new run in one transaction. Problems and recommendations are upserted by key, so their
     * ids stay the same across runs and their status is kept; open problems that this run did not detect become
     * {@code NOT_DETECTED}, and a detected {@code NOT_DETECTED} problem is {@code OPEN} again. Returns the stored run.
     */
    @Transactional
    public AnalysisRun saveRun(AnalysisRun run, List<ProblemDraft> drafts) {
        jdbc.queryForObject("SELECT id FROM project WHERE id = ? FOR UPDATE", Long.class, run.projectId());
        Long runId = jdbc.queryForObject("""
                INSERT INTO analysis_run (project_id, started_at, finished_at, statements, requests,
                                          n_plus_one_threshold, full_scan_row_threshold, full_scan_status,
                                          full_scan_note, plans_explained, plans_failed)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?) RETURNING id""", Long.class,
                run.projectId(), Timestamp.from(run.startedAt()), Timestamp.from(run.finishedAt()), run.statements(),
                run.requests(), run.nPlusOneThreshold(), run.fullScanRowThreshold(), run.fullScanStatus(),
                run.fullScanNote(), run.plansExplained(), run.plansFailed());
        jdbc.update("UPDATE problem SET status = 'NOT_DETECTED' WHERE project_id = ? AND status = 'OPEN'",
                run.projectId());
        for (ProblemDraft draft : drafts) {
            Problem p = draft.problem();
            Problem.NPlusOne n = p.nPlusOne();
            Problem.FullScan f = p.fullScan();
            String problemKey = p.key();
            Long problemId = jdbc.queryForObject("""
                    INSERT INTO problem (project_id, problem_key, analysis_run_id, type, status, endpoint, fingerprint,
                                         statement_sql, calls, total_duration_ns, share_of_endpoint_time,
                                         location_class, location_method, location_line, parent_sql, repeat_max,
                                         repeat_median, affected_requests, table_schema, table_name, table_rows,
                                         plan_rows, scan_filter)
                    VALUES (?, ?, ?, ?, 'OPEN', ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                    ON CONFLICT (project_id, problem_key) DO UPDATE SET
                        analysis_run_id = EXCLUDED.analysis_run_id,
                        status = CASE WHEN problem.status = 'NOT_DETECTED' THEN 'OPEN' ELSE problem.status END,
                        statement_sql = EXCLUDED.statement_sql, calls = EXCLUDED.calls,
                        total_duration_ns = EXCLUDED.total_duration_ns,
                        share_of_endpoint_time = EXCLUDED.share_of_endpoint_time,
                        location_class = EXCLUDED.location_class, location_method = EXCLUDED.location_method,
                        location_line = EXCLUDED.location_line, parent_sql = EXCLUDED.parent_sql,
                        repeat_max = EXCLUDED.repeat_max, repeat_median = EXCLUDED.repeat_median,
                        affected_requests = EXCLUDED.affected_requests, table_rows = EXCLUDED.table_rows,
                        plan_rows = EXCLUDED.plan_rows, scan_filter = EXCLUDED.scan_filter
                    RETURNING id""",
                    Long.class,
                    run.projectId(), problemKey, runId, p.type(), p.endpoint(), p.fingerprint(), p.statementSql(),
                    p.calls(), p.totalDurationNanos(), p.shareOfEndpointTime(),
                    p.location().className(), p.location().methodName(), p.location().lineNumber(),
                    n == null ? null : n.parentSql(), n == null ? null : n.repeatMax(),
                    n == null ? null : n.repeatMedian(), n == null ? null : n.affectedRequests(),
                    f == null ? null : f.schema(), f == null ? null : f.table(), f == null ? null : f.tableRows(),
                    f == null ? null : f.planRows(), f == null ? null : f.filter());
            for (Recommendation r : draft.recommendations()) {
                jdbc.update("""
                        INSERT INTO recommendation (project_id, problem_id, recommendation_key, kind, status, summary,
                                                    index_ddl, before_sql, after_sql_template, after_sql_note,
                                                    parent_sql, child_table, fk_column, parent_table, association,
                                                    batch_size, orm_changes)
                        VALUES (?, ?, ?, ?, 'UNVERIFIED', ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?::jsonb)
                        ON CONFLICT (project_id, recommendation_key) DO UPDATE SET
                            summary = EXCLUDED.summary, before_sql = EXCLUDED.before_sql,
                            after_sql_template = EXCLUDED.after_sql_template,
                            after_sql_note = EXCLUDED.after_sql_note, parent_sql = EXCLUDED.parent_sql,
                            child_table = EXCLUDED.child_table, fk_column = EXCLUDED.fk_column,
                            parent_table = EXCLUDED.parent_table, association = EXCLUDED.association,
                            batch_size = EXCLUDED.batch_size, orm_changes = EXCLUDED.orm_changes""", ps -> {
                    ps.setLong(1, run.projectId());
                    ps.setLong(2, problemId);
                    ps.setString(3, r.key(problemKey));
                    ps.setString(4, r.kind());
                    ps.setString(5, r.summary());
                    ps.setString(6, r.indexDdl());
                    ps.setString(7, r.beforeSql());
                    ps.setString(8, r.afterSqlTemplate());
                    ps.setString(9, r.afterSqlNote());
                    ps.setString(10, r.parentSql());
                    ps.setString(11, r.childTable());
                    ps.setString(12, r.fkColumn());
                    ps.setString(13, r.parentTable());
                    ps.setString(14, r.association());
                    if (r.batchSize() == null) {
                        ps.setNull(15, Types.INTEGER);
                    } else {
                        ps.setInt(15, r.batchSize());
                    }
                    ps.setString(16, r.ormChanges() == null ? null : json.writeValueAsString(r.ormChanges()));
                });
            }
        }
        return latestRun(run.projectId()).orElseThrow();
    }

    public Optional<AnalysisRun> latestRun(long projectId) {
        return jdbc.query("""
                SELECT r.*,
                       (SELECT count(*) FROM problem p
                        WHERE p.analysis_run_id = r.id AND p.type = 'N_PLUS_ONE' AND p.status <> 'NOT_DETECTED') AS np,
                       (SELECT count(*) FROM problem p
                        WHERE p.analysis_run_id = r.id AND p.type = 'FULL_SCAN' AND p.status <> 'NOT_DETECTED') AS fs,
                       (SELECT count(*) FROM recommendation c JOIN problem p ON p.id = c.problem_id
                        WHERE p.analysis_run_id = r.id AND p.status <> 'NOT_DETECTED') AS recs
                FROM analysis_run r WHERE r.project_id = ? ORDER BY r.id DESC LIMIT 1""",
                (rs, n) -> new AnalysisRun(rs.getLong("id"), rs.getLong("project_id"),
                        rs.getTimestamp("started_at").toInstant(), rs.getTimestamp("finished_at").toInstant(),
                        rs.getLong("statements"), rs.getLong("requests"), rs.getInt("n_plus_one_threshold"),
                        rs.getLong("full_scan_row_threshold"), rs.getString("full_scan_status"),
                        rs.getString("full_scan_note"), rs.getInt("plans_explained"), rs.getInt("plans_failed"),
                        rs.getInt("np"), rs.getInt("fs"), rs.getInt("recs")),
                projectId).stream().findFirst();
    }

    /** Problems of the project; each filter is ignored when null. Ordered by endpoint, then share of time. */
    public List<Problem> problems(long projectId, String endpoint, String type, String status) {
        return jdbc.query("""
                SELECT * FROM problem
                WHERE project_id = ?
                  AND (?::text IS NULL OR endpoint = ?)
                  AND (?::text IS NULL OR type = ?)
                  AND (?::text IS NULL OR status = ?)
                ORDER BY endpoint NULLS LAST, share_of_endpoint_time DESC, id""",
                (rs, n) -> problem(rs), projectId, endpoint, endpoint, type, type, status, status);
    }

    /** Recommendations of the project; each filter is ignored when null. */
    public List<Recommendation> recommendations(long projectId, Long problemId, String kind, String status) {
        return jdbc.query("""
                SELECT * FROM recommendation
                WHERE project_id = ?
                  AND (?::bigint IS NULL OR problem_id = ?)
                  AND (?::text IS NULL OR kind = ?)
                  AND (?::text IS NULL OR status = ?)
                ORDER BY problem_id, id""",
                (rs, n) -> recommendation(rs), projectId, problemId, problemId, kind, kind, status, status);
    }

    private static Problem problem(ResultSet rs) throws SQLException {
        String type = rs.getString("type");
        Problem.NPlusOne n = null;
        Problem.FullScan f = null;
        if (Problem.N_PLUS_ONE.equals(type)) {
            n = new Problem.NPlusOne(rs.getString("parent_sql"), rs.getInt("repeat_max"),
                    rs.getDouble("repeat_median"), rs.getInt("affected_requests"));
        } else {
            f = new Problem.FullScan(rs.getString("table_schema"), rs.getString("table_name"),
                    rs.getDouble("table_rows"), rs.getDouble("plan_rows"), rs.getString("scan_filter"));
        }
        return new Problem(rs.getLong("id"), type, rs.getString("status"), rs.getString("endpoint"),
                rs.getString("fingerprint"), rs.getString("statement_sql"), rs.getLong("calls"),
                rs.getLong("total_duration_ns"), rs.getDouble("share_of_endpoint_time"),
                location(rs, rs.findColumn("location_class")), n, f);
    }

    private Recommendation recommendation(ResultSet rs) throws SQLException {
        String orm = rs.getString("orm_changes");
        int batchSize = rs.getInt("batch_size");
        Integer batch = rs.wasNull() ? null : batchSize;
        return new Recommendation(rs.getLong("id"), rs.getLong("problem_id"), rs.getString("kind"),
                rs.getString("status"), rs.getString("summary"), rs.getString("index_ddl"),
                rs.getString("before_sql"), rs.getString("after_sql_template"), rs.getString("after_sql_note"),
                rs.getString("parent_sql"),
                rs.getString("child_table"), rs.getString("fk_column"), rs.getString("parent_table"),
                rs.getString("association"), batch,
                orm == null ? null : json.readValue(orm, ORM_CHANGES));
    }

    /** Location from three consecutive columns (class, method, line). */
    private static StatementRow.Location location(ResultSet rs, int first) throws SQLException {
        String className = rs.getString(first);
        String method = rs.getString(first + 1);
        int line = rs.getInt(first + 2);
        return new StatementRow.Location(className, method, rs.wasNull() ? null : line);
    }

    private static List<String> key(String fingerprint, String endpoint) {
        List<String> key = new ArrayList<>(2);
        key.add(fingerprint);
        key.add(endpoint);
        return key;
    }
}
