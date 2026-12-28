package io.github.akulebyakin.qopt.worker.analysis;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.sql.Types;
import java.time.Duration;
import java.time.ZoneOffset;
import java.time.OffsetDateTime;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Consumer;

import io.github.akulebyakin.qopt.commons.suggestion.OrmChange;
import io.github.akulebyakin.qopt.commons.workload.StatementFingerprint;
import io.github.akulebyakin.qopt.protocol.ConnectionUse;
import io.github.akulebyakin.qopt.protocol.MappingReport;
import io.github.akulebyakin.qopt.protocol.ParamShape;
import io.github.akulebyakin.qopt.replay.params.ColumnInference;
import io.github.akulebyakin.qopt.replay.params.ParameterSynthesizer;

import tools.jackson.core.JacksonException;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.json.JsonMapper;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowCallbackHandler;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/** Reads stored statements for the analysis and stores its results (V8 structure, docs/database/design.md). */
@Repository
public class AnalysisRepository {

    /** First key of the advisory lock that serialises the analysis runs of one project (second key: project id). */
    static final int ANALYSIS_LOCK_CLASS = 0x51_4F_50_41;


    /**
     * The collected statements with their shared values joined back (V7 stores SQL text, fingerprint, endpoint and
     * code location once and references them). Column names are those of the analysis model; PostgreSQL inlines
     * the subquery, so filters on project and request still use the statement_event indexes, and leaves out the join
     * with the batch where {@code service} is not read.
     */
    public static final String STATEMENTS = """
            (SELECT e.id, e.project_id, e.batch_id, e.request_id, e.started_at, e.duration_ns, e.params,
                    e.batch_size, e.success, e.rows_read, e.rows_repeated, e.transaction_no,
                    b.app_name AS service,
                    t.normalized_sql, f.fingerprint, p.name AS endpoint,
                    l.class_name AS location_class, l.method_name AS location_method, l.line_number AS location_line
             FROM statement_event e
             JOIN statement_text t ON t.id = e.statement_text_id
             JOIN query_fingerprint f ON f.id = t.fingerprint_id
             LEFT JOIN ingest_batch b ON b.id = e.batch_id
             LEFT JOIN endpoint p ON p.id = e.endpoint_id
             LEFT JOIN code_location l ON l.id = e.code_location_id)""";

    private static final int CHUNK = 1000;
    /** Restricts {@link #STATEMENTS} or {@code statement_event} to an {@link AnalysisWindow}; parameters: w.args(). */
    private static final String WINDOW =
            " AND (?::timestamptz IS NULL OR started_at >= ? OR request_id = ANY (?::text[]))";
    /** Newest runs of rare background work that an analysis adds, per name (ADR 0086). */
    private static final int RARE_RUNS = 20;
    /** Rare background work is analysed until its newest run is this much older than the window. */
    private static final Duration RARE_LIMIT = Duration.ofDays(30);
    // the shared contract of orm_changes (ADR 0033); strict like qopt-api, so that a drift of the format fails here too
    private static final TypeReference<List<OrmChange>> ORM_CHANGES = new TypeReference<>() {
    };
    private static final TypeReference<List<ParamShape>> SHAPES = new TypeReference<>() {
    };

    private final JdbcTemplate jdbc;
    private final JdbcTemplate streaming;
    private final TransactionTemplate readOnly;
    private static final Logger log = LoggerFactory.getLogger(AnalysisRepository.class);

    private final JsonMapper json;

    public AnalysisRepository(JdbcTemplate jdbc, PlatformTransactionManager transactions, JsonMapper json) {
        this.jdbc = jdbc;
        this.streaming = new JdbcTemplate(jdbc.getDataSource());
        this.streaming.setFetchSize(CHUNK);
        this.readOnly = new TransactionTemplate(transactions);
        this.readOnly.setReadOnly(true);
        this.json = json;
    }

    /**
     * One fingerprint of one endpoint with its statistics, a sample statement and its most frequent code location.
     *
     * @param maxRowsRead most rows the application read from one execution; null if no collector counted them
     */
    public record FingerprintGroup(String fingerprint, String endpoint, String sql, long calls, long durationNanos,
                                   StatementRow.Location location, Long maxRowsRead) {

        /** A group whose rows were not counted. */
        public FingerprintGroup(String fingerprint, String endpoint, String sql, long calls, long durationNanos,
                                StatementRow.Location location) {
            this(fingerprint, endpoint, sql, calls, durationNanos, location, null);
        }
    }

    /**
     * Newest mapping report of every service of the project, by application name (ADR 0064, ADR 0098); a report that
     * cannot be read is left out. Older collectors name an application without a name "unknown" (or blank) in
     * the report but "application" with its statements, so such a report counts for "application".
     */
    public Map<String, MappingReport> latestMappings(long projectId) {
        Map<String, MappingReport> reports = new LinkedHashMap<>();
        jdbc.query("""
                SELECT DISTINCT ON (service) service, report FROM (
                    SELECT CASE WHEN btrim(m.app_name) IN ('', 'unknown')
                                 AND NOT EXISTS (SELECT FROM ingest_batch b
                                                  WHERE b.project_id = m.project_id AND b.app_name = m.app_name)
                                THEN 'application' ELSE m.app_name END AS service,
                           m.report::text AS report, m.received_at, m.id
                      FROM mapping_report m WHERE m.project_id = ?) r
                ORDER BY service, received_at DESC, id DESC""", (RowCallbackHandler) rs -> {
            try {
                reports.put(rs.getString(1), json.readValue(rs.getString(2), MappingReport.class));
            } catch (JacksonException e) {
                log.warn("Mapping report of project={} not readable ({}); mapping checks of one service skipped",
                        projectId, e.getClass().getSimpleName());
            }
        }, projectId);
        return reports;
    }

    /** Names of the applications that sent statements to the project. */
    public Set<String> services(long projectId) {
        return new TreeSet<>(jdbc.queryForList("SELECT DISTINCT app_name FROM ingest_batch WHERE project_id = ?",
                String.class, projectId));
    }

    public boolean projectExists(long projectId) {
        return Boolean.TRUE.equals(jdbc.queryForObject("SELECT EXISTS (SELECT 1 FROM project WHERE id = ?)",
                Boolean.class, projectId));
    }

    /**
     * The statements to analyse: those from {@code window} before the newest recorded one on (ADR 0036), and for
     * background work that did not run since then its last runs, so that a weekly job is analysed as well (ADR 0086).
     * All statements for a zero window or a project without statements.
     */
    public AnalysisWindow window(long projectId, Duration window) {
        Instant since = window.isZero() ? null : windowStart(projectId, window);
        return since == null ? AnalysisWindow.ALL : new AnalysisWindow(since, rareRuns(projectId, since, window));
    }

    private List<String> rareRuns(long projectId, Instant since, Duration window) {
        // the runs around the newest one only: an older run may still have a problem that was fixed since
        return jdbc.queryForList("""
                SELECT r.request_id
                FROM (SELECT p.id, (SELECT max(started_at) FROM request_event WHERE endpoint_id = p.id) AS newest
                      FROM endpoint p WHERE p.project_id = ? AND p.kind <> 'HTTP') n
                CROSS JOIN LATERAL (SELECT request_id FROM request_event
                                    WHERE endpoint_id = n.id
                                      AND started_at >= n.newest - make_interval(secs => ?)
                                    ORDER BY started_at DESC LIMIT ?) r
                WHERE n.newest < ? AND n.newest >= ?""", String.class, projectId, window.toMillis() / 1000.0,
                RARE_RUNS, ts(since), ts(since.minus(RARE_LIMIT)));
    }

    private Instant windowStart(long projectId, Duration window) {
        OffsetDateTime newest = jdbc.queryForObject(
                "SELECT max(started_at) FROM statement_event WHERE project_id = ?", OffsetDateTime.class, projectId);
        return newest == null ? null : newest.toInstant().minus(window);
    }

    /** The leading parameters followed by those of {@link #WINDOW}. */
    private static Object[] args(AnalysisWindow window, Object... leading) {
        Object[] args = Arrays.copyOf(leading, leading.length + 3);
        args[leading.length] = ts(window.since());
        args[leading.length + 1] = ts(window.since());
        args[leading.length + 2] = window.runArray();
        return args;
    }

    /** Statement count and number of distinct requests. */
    public long[] counts(long projectId, AnalysisWindow window) {
        return jdbc.queryForObject(
                "SELECT count(*), count(DISTINCT request_id) FROM statement_event WHERE project_id = ?" + WINDOW,
                (rs, n) -> new long[] {rs.getLong(1), rs.getLong(2)}, args(window, projectId));
    }

    /** Total statement time per endpoint (null key: statements without an endpoint). */
    public Map<String, Long> endpointTotals(long projectId, AnalysisWindow window) {
        Map<String, Long> totals = new HashMap<>();
        jdbc.query("SELECT endpoint, sum(duration_ns) FROM " + STATEMENTS + " s WHERE project_id = ?" + WINDOW
                        + " GROUP BY endpoint",
                (RowCallbackHandler) rs -> totals.put(rs.getString(1), rs.getLong(2)), args(window, projectId));
        return totals;
    }

    /** Requests and runs that kept a connection for at least {@code minHeld}, by request id (ADR 0087). */
    public Map<String, ConnectionUse> longConnectionUses(long projectId, AnalysisWindow window, Duration minHeld) {
        Map<String, ConnectionUse> uses = new HashMap<>();
        jdbc.query("SELECT request_id, connection_ns, connection_database_ns, idle_ns, idle_since, idle_in_transaction"
                        + " FROM request_event"
                        + " WHERE project_id = ? AND connection_ns >= ?" + WINDOW,
                (RowCallbackHandler) rs -> uses.put(rs.getString(1), new ConnectionUse(rs.getLong(2), rs.getLong(3),
                        rs.getLong(4), rs.getTimestamp(5).getTime(), rs.getObject(6, Boolean.class))),
                args(window, projectId, minHeld.toNanos()));
        return uses;
    }

    /** Streams the statements of every request in execution order (start time, then arrival), one request at a time. */
    public void forEachRequest(long projectId, AnalysisWindow window, Consumer<List<StatementRow>> consumer) {
        readOnly.executeWithoutResult(status -> {
            List<StatementRow> current = new ArrayList<>();
            streaming.query("""
                    SELECT id, request_id, endpoint, duration_ns, normalized_sql, fingerprint,
                           location_class, location_method, location_line, batch_size, started_at, rows_read,
                           rows_repeated, service, transaction_no
                    FROM """ + STATEMENTS + """
                     s
                    WHERE project_id = ? AND request_id IS NOT NULL""" + WINDOW + """

                    ORDER BY request_id, started_at, id""", (RowCallbackHandler) rs -> {
                StatementRow row = new StatementRow(rs.getLong(1), rs.getString(2), rs.getString(3), rs.getLong(4),
                        rs.getString(5), rs.getString(6), location(rs, 7), rs.getInt(10),
                        rs.getTimestamp(11).getTime(), rs.getObject(12, Long.class), rs.getObject(13, Long.class),
                        rs.getString(14), rs.getObject(15, Integer.class));
                if (!current.isEmpty() && !current.get(0).requestId().equals(row.requestId())) {
                    consumer.accept(List.copyOf(current));
                    current.clear();
                }
                current.add(row);
            }, args(window, projectId));
            if (!current.isEmpty()) {
                consumer.accept(List.copyOf(current));
            }
        });
    }

    /** All fingerprint and endpoint groups of the project. */
    public List<FingerprintGroup> fingerprintGroups(long projectId, AnalysisWindow window) {
        return groups(projectId, window, "NULL::text").getOrDefault("", List.of());
    }

    /** The groups of {@link #fingerprintGroups}, counted for each service alone, by application name. */
    public Map<String, List<FingerprintGroup>> fingerprintGroupsByService(long projectId, AnalysisWindow window) {
        return groups(projectId, window, "service");
    }

    /** Groups by the value of {@code service}, a column or constant of {@link #STATEMENTS} ("" for null). */
    private Map<String, List<FingerprintGroup>> groups(long projectId, AnalysisWindow window, String service) {
        Map<List<String>, StatementRow.Location> locations = new HashMap<>();
        jdbc.query("""
                SELECT DISTINCT ON (service, fingerprint, endpoint) service, fingerprint, endpoint,
                       location_class, location_method, location_line
                FROM (SELECT """ + " " + service + """
                              AS service, fingerprint, endpoint, location_class, location_method, location_line,
                             count(*) AS n
                      FROM """ + STATEMENTS + """
                       s
                      WHERE project_id = ? AND location_class IS NOT NULL""" + WINDOW + """

                      GROUP BY 1, 2, 3, 4, 5, 6) t
                ORDER BY service, fingerprint, endpoint, n DESC, location_class, location_method, location_line""",
                (RowCallbackHandler) rs -> locations.put(
                        Arrays.asList(rs.getString(1), rs.getString(2), rs.getString(3)), location(rs, 4)),
                args(window, projectId));
        Map<String, List<FingerprintGroup>> groups = new LinkedHashMap<>();
        jdbc.query("""
                SELECT g.service, g.fingerprint, g.endpoint, s.normalized_sql, g.calls, g.duration, g.rows_read
                FROM (SELECT """ + " " + service + """
                              AS service, fingerprint, endpoint, count(*) AS calls, sum(duration_ns) AS duration,
                             min(id) AS sample, max(rows_read) AS rows_read
                      FROM """ + STATEMENTS + """
                       s
                      WHERE project_id = ?""" + WINDOW + """

                      GROUP BY 1, 2, 3) g
                JOIN """ + STATEMENTS + """
                 s ON s.id = g.sample
                ORDER BY g.service, g.fingerprint, g.endpoint NULLS FIRST""",
                (RowCallbackHandler) rs -> groups
                        .computeIfAbsent(Objects.requireNonNullElse(rs.getString(1), ""), k -> new ArrayList<>())
                        .add(new FingerprintGroup(rs.getString(2), rs.getString(3), rs.getString(4), rs.getLong(5),
                                rs.getLong(6), locations.getOrDefault(
                                        Arrays.asList(rs.getString(1), rs.getString(2), rs.getString(3)),
                                        StatementRow.Location.UNKNOWN), rs.getObject(7, Long.class))),
                args(window, projectId));
        return groups;
    }

    /** Prefix-shaped and total executions per parameter index of one fingerprint (from the stored value shapes). */
    public IndexAdvisor.LikeShapes likeShapes(long projectId, AnalysisWindow window, String fingerprint) {
        Map<Integer, long[]> counts = new HashMap<>();
        jdbc.query("""
                SELECT (p->>'index')::int,
                       count(*) FILTER (WHERE (p->>'trailingWildcard')::boolean
                                          AND NOT (p->>'leadingWildcard')::boolean),
                       count(*),
                       count(*) FILTER (WHERE (p->>'leadingWildcard')::boolean)
                FROM """ + STATEMENTS + """
                 s, jsonb_array_elements(s.params) p
                WHERE s.project_id = ? AND s.fingerprint = ?""" + WINDOW + """

                GROUP BY 1""",
                (RowCallbackHandler) rs -> counts.put(rs.getInt(1),
                        new long[] {rs.getLong(2), rs.getLong(3), rs.getLong(4)}),
                args(window, projectId, fingerprint));
        return new IndexAdvisor.LikeShapes(counts);
    }

    /**
     * The automatic-analysis rule of ADR 0018: true when the project has a batch received after the start of its latest
     * analysis (or has batches and no analysis yet) and that analysis started at least {@code minInterval} ago. Both
     * maxima come from the indexes {@code ingest_batch_project_received_idx} and
     * {@code analysis_run_project_started_idx}.
     */
    public boolean automaticAnalysisDue(long projectId, Duration minInterval) {
        Boolean due = jdbc.queryForObject("""
                SELECT b.latest IS NOT NULL
                       AND (a.latest IS NULL
                            OR (b.latest > a.latest AND a.latest <= now() - make_interval(secs => ?)))
                FROM (SELECT max(received_at) AS latest FROM ingest_batch WHERE project_id = ?) b,
                     (SELECT max(started_at) AS latest FROM analysis_run WHERE project_id = ?) a""",
                Boolean.class, minInterval.toMillis() / 1000.0, projectId, projectId);
        return Boolean.TRUE.equals(due);
    }

    /** A problem with its recommendations, not yet stored. */
    public record ProblemDraft(Problem problem, List<Recommendation> recommendations) {
    }

    /**
     * Stores the results of a new run in one transaction (V8 structure): the run row, problem upserts by key (ids and
     * status kept across runs), one {@code problem_detection} row with its evidence per detected problem, and
     * recommendation upserts by key with their detail row. A {@code CREATE_INDEX} recommendation is stored once per
     * DDL (ADR 0034): its primary problem is the one with the largest total time in this run, the other problems with
     * the same DDL are linked in {@code recommendation_problem}. Open problems that this run did not detect become
     * {@code NOT_DETECTED} and keep their earlier detections; a detected {@code NOT_DETECTED} problem is
     * {@code OPEN} again (procedure {@code complete_analysis_run}, called last in the same transaction). Returns the
     * stored run.
     */
    @Transactional
    public AnalysisRun saveRun(AnalysisRun run, List<ProblemDraft> drafts) {
        return saveRun(run, null, drafts);
    }

    /**
     * As {@link #saveRun(AnalysisRun, List)}, recording the snapshot the analysis copy was restored from.
     *
     * @param snapshotId registered snapshot of the project whose copy gave the execution plans; null if none
     */
    @Transactional
    public AnalysisRun saveRun(AnalysisRun run, Long snapshotId, List<ProblemDraft> drafts) {
        long projectId = run.projectId();
        // one analysis per project at a time; a transaction-level advisory lock serialises runs without needing the
        // UPDATE right on project that SELECT ... FOR UPDATE would require (V14 grants svc_worker SELECT only)
        jdbc.query("SELECT pg_advisory_xact_lock(?, ?)", rs -> null, ANALYSIS_LOCK_CLASS, Math.toIntExact(projectId));
        Long runId = jdbc.queryForObject("""
                INSERT INTO analysis_run (project_id, snapshot_id, started_at, finished_at, statements, requests,
                                          n_plus_one_threshold, full_scan_row_threshold, full_scan_status,
                                          full_scan_note, plans_explained, plans_failed)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?) RETURNING id""", Long.class,
                projectId, snapshotId, Timestamp.from(run.startedAt()), Timestamp.from(run.finishedAt()), run.statements(),
                run.requests(), run.nPlusOneThreshold(), run.fullScanRowThreshold(), run.fullScanStatus(),
                run.fullScanNote(), run.plansExplained(), run.plansFailed());
        // CREATE_INDEX: the primary problem of each DDL is the draft with the largest total time among those whose
        // statement a verification can replay, else among all (ADR 0034, amended by ADR 0041); one that locks rows is
        // replayed without the lock, so it comes after the others (ADR 0098)
        Map<ProblemDraft, Boolean> replayable = new IdentityHashMap<>();
        Map<String, ProblemDraft> primaryByDdl = new HashMap<>();
        for (ProblemDraft draft : drafts) {
            for (Recommendation r : draft.recommendations()) {
                if (r.isIndex()) {
                    replayable.computeIfAbsent(draft, d -> replayable(projectId, r.beforeSql()));
                    primaryByDdl.merge(r.indexDdl(), draft, (a, b) -> {
                        boolean sa = a.problem().fullScan() != null;
                        if (sa != (b.problem().fullScan() != null)) {
                            return sa ? a : b; // a full scan needs the index, a wrong index only names it (ADR 0085)
                        }
                        boolean ra = replayable.get(a);
                        boolean rb = replayable.get(b);
                        if (ra != rb) {
                            return rb ? b : a;
                        }
                        boolean la = ColumnInference.locksRows(a.problem().statementSql());
                        if (la != ColumnInference.locksRows(b.problem().statementSql())) {
                            return la ? b : a;
                        }
                        return b.problem().totalDurationNanos() > a.problem().totalDurationNanos() ? b : a;
                    });
                }
            }
        }
        Map<ProblemDraft, Long> problemIds = new IdentityHashMap<>();
        for (ProblemDraft draft : drafts) {
            Problem p = draft.problem();
            String problemKey = p.key();
            Long problemId = jdbc.queryForObject("""
                    INSERT INTO problem (project_id, problem_key, type, status, fingerprint_id, endpoint_id,
                                         code_location_id)
                    VALUES (?, ?, ?, 'OPEN', ?, ?, ?)
                    ON CONFLICT (project_id, problem_key) DO UPDATE SET code_location_id = EXCLUDED.code_location_id,
                        fingerprint_id = EXCLUDED.fingerprint_id
                    RETURNING id""",
                    Long.class, projectId, problemKey, p.type(), fingerprintId(projectId, p.fingerprint()),
                    p.endpoint() == null ? null : endpointId(projectId, p.endpoint()),
                    locationId(projectId, p.location()));
            jdbc.update("""
                    INSERT INTO problem_detection (problem_id, analysis_run_id, project_id, calls, total_duration_ns,
                                                   share_of_endpoint_time)
                    VALUES (?, ?, ?, ?, ?, ?)""",
                    problemId, runId, projectId, p.calls(), p.totalDurationNanos(), p.shareOfEndpointTime());
            if (p.nPlusOne() != null) {
                Problem.NPlusOne n = p.nPlusOne();
                jdbc.update("""
                        INSERT INTO n_plus_one_evidence (problem_id, analysis_run_id, parent_fingerprint_id,
                                                         repeat_max, repeat_median, affected_requests)
                        VALUES (?, ?, ?, ?, ?, ?)""",
                        problemId, runId, n.parentSql() == null ? null
                                : fingerprintId(projectId, StatementFingerprint.of(n.parentSql())),
                        n.repeatMax(), n.repeatMedian(), n.affectedRequests());
            }
            if (p.fullScan() != null) {
                Problem.FullScan f = p.fullScan();
                jdbc.update("""
                        INSERT INTO full_scan_evidence (problem_id, analysis_run_id, table_schema, table_name,
                                                        table_rows, plan_rows, scan_filter, no_suggestion_reason)
                        VALUES (?, ?, ?, ?, ?, ?, ?, ?)""",
                        problemId, runId, f.schema(), f.table(), f.tableRows(), f.planRows(), f.filter(),
                        f.noSuggestionReason());
            }
            if (p.generic() != null) {
                List<Problem.Fact> facts = p.generic().facts();
                for (int i = 0; i < facts.size(); i++) {
                    Problem.Fact fact = facts.get(i);
                    jdbc.update("""
                            INSERT INTO problem_fact (problem_id, analysis_run_id, position, name, label, value, unit)
                            VALUES (?, ?, ?, ?, ?, ?, ?)""",
                            problemId, runId, i + 1, fact.name(), fact.label(), fact.value(), fact.unit());
                }
            }
            problemIds.put(draft, problemId);
        }
        Map<String, Long> indexIds = new HashMap<>();
        for (ProblemDraft draft : drafts) {
            for (Recommendation r : draft.recommendations()) {
                if (!r.isIndex()) {
                    saveRecommendation(projectId, problemIds.get(draft), draft.problem().key(), draft.problem(), r);
                } else if (primaryByDdl.get(r.indexDdl()) == draft) {
                    indexIds.put(r.indexDdl(), saveRecommendation(projectId, problemIds.get(draft),
                            draft.problem().key(), draft.problem(), r));
                }
            }
        }
        for (ProblemDraft draft : drafts) {
            for (Recommendation r : draft.recommendations()) {
                if (r.isIndex() && primaryByDdl.get(r.indexDdl()) != draft) {
                    jdbc.update("""
                            INSERT INTO recommendation_problem (recommendation_id, problem_id, project_id)
                            VALUES (?, ?, ?) ON CONFLICT DO NOTHING""",
                            indexIds.get(r.indexDdl()), problemIds.get(draft), projectId);
                }
            }
        }
        // problems found by this run become OPEN, earlier ones it did not find NOT_DETECTED (V10 procedure)
        jdbc.update("CALL complete_analysis_run(?)", runId);
        return latestRun(projectId).orElseThrow();
    }

    /**
     * Measures every problem of the project that has an endpoint in the trace of the window (ADR 0065): requests of
     * the endpoint, executions of the problem's statement (a JDBC batch counts once), all statements of the endpoint
     * and the largest batch. A problem whose endpoint had no request in the window gets no row, so "after" exists only
     * when the endpoint ran again. Returns the number of rows written.
     */
    public int measureTrace(long projectId, long analysisRunId, AnalysisWindow window) {
        return jdbc.update("""
                INSERT INTO problem_trace_measure (problem_id, analysis_run_id, requests, executions,
                                                   endpoint_statements, max_batch_size)
                SELECT p.id, ?, e.requests, coalesce(f.executions, 0), e.statements, coalesce(f.max_batch, 0)
                FROM problem p
                JOIN (SELECT endpoint_id, count(DISTINCT request_id) AS requests, count(*) AS statements
                      FROM statement_event
                      WHERE project_id = ? AND endpoint_id IS NOT NULL AND request_id IS NOT NULL""" + WINDOW + """

                      GROUP BY endpoint_id) e ON e.endpoint_id = p.endpoint_id
                LEFT JOIN (SELECT s.endpoint_id, t.fingerprint_id, count(*) AS executions,
                                  max(s.batch_size) AS max_batch
                           FROM statement_event s
                           JOIN statement_text t ON t.id = s.statement_text_id
                           WHERE s.project_id = ? AND s.endpoint_id IS NOT NULL AND s.request_id IS NOT NULL
                             AND (?::timestamptz IS NULL OR s.started_at >= ? OR s.request_id = ANY (?::text[]))
                           GROUP BY s.endpoint_id, t.fingerprint_id) f
                       ON f.endpoint_id = p.endpoint_id AND f.fingerprint_id = p.fingerprint_id
                WHERE p.project_id = ? AND e.requests > 0
                ON CONFLICT (problem_id, analysis_run_id) DO NOTHING""",
                analysisRunId, projectId, ts(window.since()), ts(window.since()), window.runArray(), projectId,
                ts(window.since()), ts(window.since()), window.runArray(), projectId);
    }

    /**
     * Whether a verification can replay the statement: its placeholders match the parameter shapes of its most
     * frequent recorded execution, the newest on a tie (the shapes {@code ReplaySpecs} reads and the check
     * {@link ParameterSynthesizer#plan} makes first). A statement with an inline literal masked by the collector has
     * one shape more than placeholders and is refused (ADR 0041).
     */
    boolean replayable(long projectId, String sql) {
        List<String> params = jdbc.queryForList("""
                SELECT e.params::text
                FROM statement_event e
                JOIN statement_text t ON t.id = e.statement_text_id
                WHERE e.project_id = ? AND t.normalized_sql = ?
                GROUP BY e.params
                ORDER BY count(*) DESC, max(e.id) DESC
                LIMIT 1""", String.class, projectId, sql);
        if (params.isEmpty() || params.getFirst() == null) {
            return false;
        }
        try {
            int shapes = json.readValue(params.getFirst(), SHAPES).size();
            return ColumnInference.infer(sql).bindings().size() == shapes;
        } catch (RuntimeException e) {
            return false;
        }
    }

    /** Upserts a recommendation with its detail row; returns its id. */
    private long saveRecommendation(long projectId, long problemId, String problemKey, Problem p, Recommendation r) {
        long id = Objects.requireNonNull(jdbc.queryForObject("""
                INSERT INTO recommendation (project_id, problem_id, recommendation_key, kind, status, summary,
                                            before_sql)
                VALUES (?, ?, ?, ?, 'UNVERIFIED', ?, ?)
                ON CONFLICT (project_id, recommendation_key) DO UPDATE SET problem_id = EXCLUDED.problem_id,
                    summary = EXCLUDED.summary, before_sql = EXCLUDED.before_sql
                RETURNING id""", Long.class,
                projectId, problemId, r.key(problemKey), r.kind(), r.summary(), r.beforeSql()),
                "the upsert of the recommendation returned no id");
        if (Recommendation.CREATE_INDEX.equals(r.kind())) {
            jdbc.update("""
                    INSERT INTO index_recommendation (recommendation_id, table_schema, table_name, index_ddl)
                    VALUES (?, ?, ?, ?)
                    ON CONFLICT (recommendation_id) DO UPDATE SET table_schema = EXCLUDED.table_schema,
                        table_name = EXCLUDED.table_name, index_ddl = EXCLUDED.index_ddl""",
                    id, p.fullScan().schema(), p.fullScan().table(), r.indexDdl());
        } else if (Recommendation.BATCH_WRITE.equals(r.kind())) {
            jdbc.update("""
                    INSERT INTO batch_write_recommendation (recommendation_id, batch_rows) VALUES (?, ?)
                    ON CONFLICT (recommendation_id) DO UPDATE SET batch_rows = EXCLUDED.batch_rows""",
                    id, r.batchSize());
        } else if (Recommendation.N_PLUS_ONE_FIX.equals(r.kind())) {
            jdbc.update("""
                    INSERT INTO orm_fix_recommendation (recommendation_id, association, parent_table, child_table,
                        fk_column, batch_size, after_sql_template, after_sql_note, supporting_index_ddl, orm_changes)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?::jsonb)
                    ON CONFLICT (recommendation_id) DO UPDATE SET association = EXCLUDED.association,
                        parent_table = EXCLUDED.parent_table, child_table = EXCLUDED.child_table,
                        fk_column = EXCLUDED.fk_column, batch_size = EXCLUDED.batch_size,
                        after_sql_template = EXCLUDED.after_sql_template, after_sql_note = EXCLUDED.after_sql_note,
                        supporting_index_ddl = EXCLUDED.supporting_index_ddl, orm_changes = EXCLUDED.orm_changes""",
                    ps -> {
                        ps.setLong(1, id);
                        ps.setString(2, r.association());
                        ps.setString(3, r.parentTable());
                        ps.setString(4, r.childTable());
                        ps.setString(5, r.fkColumn());
                        if (r.batchSize() == null) {
                            ps.setNull(6, Types.INTEGER);
                        } else {
                            ps.setInt(6, r.batchSize());
                        }
                        ps.setString(7, r.afterSqlTemplate());
                        ps.setString(8, r.afterSqlNote());
                        ps.setString(9, r.indexDdl());
                        ps.setString(10, json.writeValueAsString(r.ormChanges() == null ? List.of() : r.ormChanges()));
                    });
        }
        return id;
    }

    /** Id of a stored fingerprint; every fingerprint the analysis sees comes from stored statements. */
    private long fingerprintId(long projectId, String fingerprint) {
        return Objects.requireNonNull(jdbc.queryForObject(
                "SELECT id FROM query_fingerprint WHERE project_id = ? AND fingerprint = ?",
                Long.class, projectId, fingerprint), "fingerprint id is null");
    }

    private Long endpointId(long projectId, String name) {
        return jdbc.queryForObject("SELECT id FROM endpoint WHERE project_id = ? AND name = ?", Long.class,
                projectId, name);
    }

    private Long locationId(long projectId, StatementRow.Location location) {
        if (location == null || !location.known() || location.methodName() == null) {
            return null;
        }
        return jdbc.query("""
                SELECT id FROM code_location
                WHERE project_id = ? AND class_name = ? AND method_name = ? AND line_number = ?""",
                (rs, n) -> rs.getLong(1), projectId, location.className(), location.methodName(),
                location.lineNumber() == null ? Integer.valueOf(-1) : location.lineNumber()).stream().findFirst().orElse(null);
    }

    public Optional<AnalysisRun> latestRun(long projectId) {
        return jdbc.query("""
                SELECT r.*,
                       (SELECT count(*) FROM problem_detection d JOIN problem p ON p.id = d.problem_id
                        WHERE d.analysis_run_id = r.id AND p.type = 'N_PLUS_ONE' AND p.status <> 'NOT_DETECTED') AS np,
                       (SELECT count(*) FROM problem_detection d JOIN problem p ON p.id = d.problem_id
                        WHERE d.analysis_run_id = r.id AND p.type = 'FULL_SCAN' AND p.status <> 'NOT_DETECTED') AS fs,
                       (SELECT count(*) FROM recommendation c JOIN problem p ON p.id = c.problem_id
                        JOIN problem_detection d ON d.problem_id = p.id AND d.analysis_run_id = r.id
                        WHERE p.status <> 'NOT_DETECTED' AND c.merged_into_id IS NULL) AS recs
                FROM analysis_run r WHERE r.project_id = ? ORDER BY r.id DESC LIMIT 1""",
                (rs, n) -> new AnalysisRun(rs.getLong("id"), rs.getLong("project_id"),
                        rs.getTimestamp("started_at").toInstant(), rs.getTimestamp("finished_at").toInstant(),
                        rs.getLong("statements"), rs.getLong("requests"), rs.getInt("n_plus_one_threshold"),
                        rs.getLong("full_scan_row_threshold"), rs.getString("full_scan_status"),
                        rs.getString("full_scan_note"), rs.getInt("plans_explained"), rs.getInt("plans_failed"),
                        rs.getInt("np"), rs.getInt("fs"), rs.getInt("recs")),
                projectId).stream().findFirst();
    }

    /**
     * Problems of the project with the metrics and details of their latest detection; each filter is ignored when
     * null. Ordered by endpoint, then share of time.
     */
    public List<Problem> problems(long projectId, String endpoint, String type, String status) {
        List<Problem> problems = problemRows(projectId, endpoint, type, status);
        if (problems.stream().noneMatch(p -> p.generic() != null)) {
            return problems;
        }
        // facts of the checks of the catalog (ADR 0050) are rows of their own, read in one query
        Map<Long, List<Problem.Fact>> facts = facts(projectId);
        List<Problem> withFacts = new ArrayList<>(problems.size());
        for (Problem p : problems) {
            withFacts.add(p.generic() == null ? p : new Problem(p.id(), p.type(), p.status(), p.endpoint(),
                    p.fingerprint(), p.statementSql(), p.calls(), p.totalDurationNanos(), p.shareOfEndpointTime(),
                    p.location(), null, null, new Problem.Generic(null, facts.getOrDefault(p.id(), List.of()))));
        }
        return withFacts;
    }

    private List<Problem> problemRows(long projectId, String endpoint, String type, String status) {
        // v_problem_list (V11): latest detection, endpoint, fingerprint text, location; evidence of that detection
        return jdbc.query("""
                SELECT v.problem_id AS id, v.type, v.status, v.endpoint, f.fingerprint, v.statement_sql,
                       v.calls, v.total_duration_ns, v.share_of_endpoint_time,
                       v.class_name AS location_class, v.method_name AS location_method,
                       v.line_number AS location_line,
                       pf.fingerprint_sql AS parent_sql, n.repeat_max, n.repeat_median, n.affected_requests,
                       s.table_schema, s.table_name, s.table_rows, s.plan_rows, s.scan_filter,
                       s.no_suggestion_reason
                FROM v_problem_list v
                JOIN problem p ON p.id = v.problem_id
                JOIN query_fingerprint f ON f.id = p.fingerprint_id
                LEFT JOIN n_plus_one_evidence n ON n.problem_id = v.problem_id AND n.analysis_run_id = v.last_run_id
                LEFT JOIN query_fingerprint pf ON pf.id = n.parent_fingerprint_id
                LEFT JOIN full_scan_evidence s ON s.problem_id = v.problem_id AND s.analysis_run_id = v.last_run_id
                WHERE v.project_id = ?
                  AND (?::text IS NULL OR v.endpoint = ?)
                  AND (?::text IS NULL OR v.type = ?)
                  AND (?::text IS NULL OR v.status = ?)
                ORDER BY v.endpoint NULLS LAST, v.share_of_endpoint_time DESC NULLS LAST,
                         v.problem_id""",
                (rs, n) -> problem(rs), projectId, endpoint, endpoint, type, type, status, status);
    }

    /** Facts of the latest detection of each problem of the project (ADR 0050), by problem id, in display order. */
    public Map<Long, List<Problem.Fact>> facts(long projectId) {
        Map<Long, List<Problem.Fact>> facts = new HashMap<>();
        jdbc.query("""
                SELECT f.problem_id, f.name, f.label, f.value, f.unit
                FROM v_problem_list v
                JOIN problem_fact f ON f.problem_id = v.problem_id AND f.analysis_run_id = v.last_run_id
                WHERE v.project_id = ?
                ORDER BY f.problem_id, f.position""",
                (RowCallbackHandler) rs -> facts.computeIfAbsent(rs.getLong(1), k -> new ArrayList<>())
                        .add(new Problem.Fact(rs.getString(2), rs.getString(3), rs.getString(4), rs.getString(5))),
                projectId);
        return facts;
    }

    /**
     * Current recommendations of the project (v_recommendation_overview; merged duplicates left out, ADR 0034) with
     * their detail row, by primary problem; each filter is ignored when null.
     */
    public List<Recommendation> recommendations(long projectId, Long problemId, String kind, String status) {
        return jdbc.query("""
                SELECT c.recommendation_id AS id, c.problem_id, c.kind, c.status, c.summary,
                       coalesce(i.index_ddl, o.supporting_index_ddl) AS index_ddl, r.before_sql,
                       o.after_sql_template, o.after_sql_note, pf.fingerprint_sql AS parent_sql, o.child_table,
                       o.fk_column, o.parent_table, o.association, o.batch_size, o.orm_changes
                FROM v_recommendation_overview c
                JOIN recommendation r ON r.id = c.recommendation_id
                LEFT JOIN index_recommendation i ON i.recommendation_id = c.recommendation_id
                LEFT JOIN orm_fix_recommendation o ON o.recommendation_id = c.recommendation_id
                LEFT JOIN LATERAL (SELECT n.parent_fingerprint_id
                                   FROM problem_detection d
                                   JOIN n_plus_one_evidence n
                                     ON n.problem_id = d.problem_id AND n.analysis_run_id = d.analysis_run_id
                                   WHERE d.problem_id = c.problem_id
                                   ORDER BY d.analysis_run_id DESC LIMIT 1) ne ON true
                LEFT JOIN query_fingerprint pf ON pf.id = ne.parent_fingerprint_id
                WHERE c.project_id = ? AND c.merged_into_id IS NULL
                  AND (?::bigint IS NULL OR c.problem_id = ?)
                  AND (?::text IS NULL OR c.kind = ?)
                  AND (?::text IS NULL OR c.status = ?)
                ORDER BY c.problem_id, c.recommendation_id""",
                (rs, n) -> recommendation(rs), projectId, problemId, problemId, kind, kind, status, status);
    }

    private static Problem problem(ResultSet rs) throws SQLException {
        String type = rs.getString("type");
        Problem.NPlusOne n = null;
        Problem.FullScan f = null;
        Problem.Generic g = null;
        if (Problem.N_PLUS_ONE.equals(type)) {
            n = new Problem.NPlusOne(rs.getString("parent_sql"), rs.getInt("repeat_max"),
                    rs.getDouble("repeat_median"), rs.getInt("affected_requests"));
        } else if (!Problem.FULL_SCAN.equals(type)) {
            // facts are added by problems(); the subject is not stored, it is part of problem_key
            g = new Problem.Generic(null, List.of());
        } else {
            f = new Problem.FullScan(rs.getString("table_schema"), rs.getString("table_name"),
                    rs.getDouble("table_rows"), rs.getDouble("plan_rows"), rs.getString("scan_filter"),
                    rs.getString("no_suggestion_reason"));
        }
        return new Problem(rs.getLong("id"), type, rs.getString("status"), rs.getString("endpoint"),
                rs.getString("fingerprint"), rs.getString("statement_sql"), rs.getLong("calls"),
                rs.getLong("total_duration_ns"), rs.getObject("share_of_endpoint_time", Double.class),
                location(rs, rs.findColumn("location_class")), n, f, g);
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
                orm == null ? null : json.readerFor(ORM_CHANGES)
                        .with(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES).readValue(orm));
    }

    private static OffsetDateTime ts(Instant instant) {
        return instant == null ? null : instant.atOffset(ZoneOffset.UTC);
    }

    /** Location from three consecutive columns (class, method, line). */
    private static StatementRow.Location location(ResultSet rs, int first) throws SQLException {
        String className = rs.getString(first);
        String method = rs.getString(first + 1);
        int line = rs.getInt(first + 2);
        return new StatementRow.Location(className, method, rs.wasNull() ? null : line);
    }

}
