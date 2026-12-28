package io.github.akulebyakin.qopt.replay;

import io.github.akulebyakin.qopt.replay.measure.Measurement;
import io.github.akulebyakin.qopt.replay.measure.MeasurementConfig;
import io.github.akulebyakin.qopt.replay.measure.MeasurementRunner;
import io.github.akulebyakin.qopt.replay.measure.QueryTime;
import io.github.akulebyakin.qopt.replay.measure.Variant;
import io.github.akulebyakin.qopt.replay.params.InsertShape;
import io.github.akulebyakin.qopt.replay.params.ParameterSynthesizer;
import io.github.akulebyakin.qopt.replay.params.SqlNull;
import io.github.akulebyakin.qopt.replay.params.SynthesisConfig;
import io.github.akulebyakin.qopt.replay.params.SynthesizedStatement;
import io.github.akulebyakin.qopt.replay.snapshot.SnapshotDatabase;
import io.github.akulebyakin.qopt.replay.workload.BatchWriteWorkload;
import io.github.akulebyakin.qopt.replay.workload.FocusedWorkload;
import io.github.akulebyakin.qopt.replay.workload.JdbcRunExecutor;
import io.github.akulebyakin.qopt.replay.workload.NPlusOneWorkload;
import io.github.akulebyakin.qopt.replay.workload.Workload;
import io.github.akulebyakin.qopt.replay.workload.WorkloadStats;
import io.github.akulebyakin.qopt.verdict.VerdictCalculator;
import io.github.akulebyakin.qopt.verdict.VerdictConfig;
import io.github.akulebyakin.qopt.verdict.VerdictResult;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Verifies recommendations on a {@link SnapshotDatabase} (US4.1): two variant databases cloned from the template, the
 * change applied to the after-variant, the workload replayed under the protocol of ADR 0005, and the verdict of ADR
 * 0006. The caller owns the snapshot database and closes it after the job.
 */
public final class Verifier {

    private static final AtomicInteger SEQUENCE = new AtomicInteger();
    /** Share of an empty query in a measured statement from which the result carries a note (ADR 0074). */
    private static final double LARGE_ROUND_TRIP = 0.25;

    private final SnapshotDatabase snapshot;
    private final MeasurementConfig measurement;
    private final SynthesisConfig synthesis;
    private final VerdictConfig verdict;
    private final ReplayProgress progress;

    public Verifier(SnapshotDatabase snapshot, MeasurementConfig measurement, SynthesisConfig synthesis, VerdictConfig verdict) {
        this(snapshot, measurement, synthesis, verdict, ReplayProgress.NONE);
    }

    public Verifier(SnapshotDatabase snapshot, MeasurementConfig measurement, SynthesisConfig synthesis,
                    VerdictConfig verdict, ReplayProgress progress) {
        if (measurement.measuredRuns() < verdict.minRuns()) {
            throw new IllegalArgumentException("measuredRuns below the verdict's minRuns");
        }
        this.snapshot = snapshot;
        this.measurement = measurement;
        this.synthesis = synthesis;
        this.verdict = verdict;
        this.progress = progress;
    }

    public VerificationResult verifyIndex(IndexChange change) throws SQLException {
        Instant started = Instant.now();
        progress.preparing();
        String[] names = variantNames();
        snapshot.createVariant(names[0]);
        snapshot.createVariant(names[1]);
        try (Connection before = snapshot.connect(names[0]); Connection after = snapshot.connect(names[1])) {
            List<SynthesizedStatement> statements = new ArrayList<>();
            for (FocusedStatement s : change.statements()) {
                statements.add(ParameterSynthesizer.synthesize(before, s, synthesis));
            }
            try (Statement st = after.createStatement()) {
                st.execute(change.ddl());
            }
            analyze(before);
            analyze(after);
            Workload workload = new FocusedWorkload(statements);
            List<StatementEvidence> statementEvidence = new ArrayList<>();
            for (int i = 0; i < statements.size(); i++) {
                statementEvidence.add(evidenceOf(statements.get(i), change.statements().get(i)));
            }
            List<String> notes = new ArrayList<>();
            return measure(VerificationResult.Kind.INDEX, names, before, workload, after, workload, change.ddl(),
                    statementEvidence, notes, started, (b, a) -> {
                        if (b.rows() != a.rows()) {
                            notes.add("row count differs between variants (" + b.rows() + " vs " + a.rows()
                                    + "); check for LIMIT without ORDER BY");
                        }
                    });
        }
    }

    public VerificationResult verifyNPlusOne(NPlusOneChange change) throws SQLException {
        Instant started = Instant.now();
        progress.preparing();
        String[] names = variantNames();
        snapshot.createVariant(names[0]);
        snapshot.createVariant(names[1]);
        try (Connection before = snapshot.connect(names[0]); Connection after = snapshot.connect(names[1])) {
            List<String> notes = new ArrayList<>();
            NPlusOneWorkload.KeyColumn key = keyColumn(before, change.parentKey(), notes);
            if (change.groupedBatch()) {
                notes.add("the batch statement returns no group for an id without rows; the ids are compared, the row"
                        + " count only as an upper bound");
            }
            SynthesizedStatement parent = ParameterSynthesizer.synthesize(before, change.parent(), synthesis);
            Workload w0 = new NPlusOneWorkload(parent, key, change.childSql(), change.batchSqlTemplate(),
                    change.batchForm(), change.batchSize(), NPlusOneWorkload.Mode.BEFORE);
            Workload w1 = new NPlusOneWorkload(parent, key, change.childSql(), change.batchSqlTemplate(),
                    change.batchForm(), change.batchSize(), NPlusOneWorkload.Mode.AFTER);
            String description = "before: one child statement per parent row: " + change.childSql()
                    + " | after (" + change.batchForm()
                    + (change.batchSize() > 0 ? ", at most " + change.batchSize() + " ids per statement" : "")
                    + "): one statement per parent execution" + (change.batchSize() > 0 ? " and batch" : "") + ": "
                    + change.batchSqlTemplate();
            return measure(VerificationResult.Kind.N_PLUS_ONE, names, before, w0, after, w1, description,
                    List.of(evidenceOf(parent, change.parent())),
                    notes, started, (b, a) -> {
                        // a grouped batch returns no group for an id without rows, where the child returned one row
                        boolean sameRows = change.groupedBatch() ? a.rows() <= b.rows() : a.rows() == b.rows();
                        if (!b.keysDigest().equals(a.keysDigest()) || !sameRows) {
                            throw new IllegalStateException("N+1 variants read different ids or rows: " + b + " vs " + a);
                        }
                    });
        }
    }

    /**
     * Method W (ADR 0066): the same rows written one statement each and as one JDBC batch, each run rolled back. The
     * rows are copies of existing rows of the table (the first {@code change.rows()}), so foreign keys hold. A whole
     * number that has to be unique, such as an id from a sequence, gets the next free values; any other unique
     * constraint on a written column fails the probe and refuses the verification.
     */
    public VerificationResult verifyBatchWrite(BatchWriteChange change) throws SQLException {
        Instant started = Instant.now();
        progress.preparing();
        InsertShape shape = InsertShape.of(change.sql()).orElseThrow(() -> new ReplayRefusedException(
                "not a single-row INSERT with one placeholder per column: " + change.sql()));
        String[] names = variantNames();
        snapshot.createVariant(names[0]);
        snapshot.createVariant(names[1]);
        try (Connection before = snapshot.connect(names[0]); Connection after = snapshot.connect(names[1])) {
            List<Object[]> rows = sampleRows(before, shape, change.rows());
            List<String> notes = new ArrayList<>();
            List<Integer> keys = giveFreeKeys(before, shape, rows);
            keys.forEach(k -> notes.add("new values for the unique column " + shape.columns().get(k)));
            notes.add(change.rows() + " rows copied from the first rows of " + shape.table()
                    + "; every run is rolled back");
            Workload w0 = new BatchWriteWorkload(change.sql(), rows, BatchWriteWorkload.Mode.ONE_BY_ONE, keys);
            Workload w1 = new BatchWriteWorkload(change.sql(), rows, BatchWriteWorkload.Mode.BATCH, keys);
            String description = "before: " + rows.size() + " single INSERTs | after: one JDBC batch of "
                    + rows.size() + " rows: " + change.sql();
            return measure(VerificationResult.Kind.BATCH_WRITE, names, before, w0, after, w1, description, List.of(),
                    notes, started, (b, a) -> {
                        if (b.rows() != a.rows()) {
                            throw new IllegalStateException("variants wrote different rows: " + b + " vs " + a);
                        }
                    });
        }
    }

    /** {@code rows} existing rows of the table, repeated when it has fewer; refused when it has none. */
    static List<Object[]> sampleRows(Connection c, InsertShape shape, int rows) throws SQLException {
        List<Object[]> sample = new ArrayList<>();
        try (PreparedStatement ps = c.prepareStatement(shape.sampleSql())) {
            ps.setInt(1, rows);
            try (ResultSet rs = ps.executeQuery()) {
                int n = rs.getMetaData().getColumnCount();
                while (rs.next()) {
                    Object[] row = new Object[n];
                    for (int i = 0; i < n; i++) {
                        Object v = rs.getObject(i + 1);
                        row[i] = v == null ? new SqlNull(rs.getMetaData().getColumnType(i + 1)) : v;
                    }
                    sample.add(row);
                }
            }
        } catch (SQLException e) {
            if (e.getSQLState() != null && e.getSQLState().startsWith("08")) {
                throw e;
            }
            throw new ReplayRefusedException("cannot read rows of " + shape.table() + ": " + e.getMessage(), e);
        }
        if (sample.isEmpty()) {
            throw new ReplayRefusedException("the copy has no rows in " + shape.table() + " to write again");
        }
        List<Object[]> result = new ArrayList<>(rows);
        for (int i = 0; i < rows; i++) {
            result.add(sample.get(i % sample.size()).clone());
        }
        return result;
    }

    /**
     * Continues every whole-number column that is unique on its own after its largest value, as a sequence would, so
     * that the copied rows do not collide with the rows they come from. A foreign key keeps its value.
     *
     * @return the positions of the columns that got new values
     */
    static List<Integer> giveFreeKeys(Connection c, InsertShape shape, List<Object[]> rows) throws SQLException {
        List<Integer> changed = new ArrayList<>();
        try (PreparedStatement ps = c.prepareStatement("""
                select a.attname
                from pg_index i
                join pg_attribute a on a.attrelid = i.indrelid and a.attnum = i.indkey[0]
                where i.indrelid = ?::regclass and i.indisunique and i.indnkeyatts = 1
                  and a.atttypid in ('int2'::regtype, 'int4'::regtype, 'int8'::regtype)
                  and not exists (select 1 from pg_constraint k
                                  where k.conrelid = i.indrelid and k.contype = 'f' and a.attnum = any (k.conkey))
                group by a.attname
                order by a.attname""")) {
            ps.setString(1, shape.quotedTable());
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    int at = shape.columns().indexOf(rs.getString(1));
                    if (at >= 0) {
                        changed.add(at);
                    }
                }
            }
        }
        for (int at : changed) {
            try (Statement st = c.createStatement();
                 ResultSet rs = st.executeQuery(shape.largestValueSql(shape.columns().get(at)))) {
                rs.next();
                long next = rs.getLong(1);
                for (Object[] row : rows) {
                    row[at] = ++next;
                }
            }
        }
        return changed;
    }

    /**
     * The parent result column with the child id. For a foreign key: the column it references in the copy's catalog;
     * for a child read by its own key (a to-one association), the foreign key column of the parent table that
     * references it; without a foreign key, the single-column primary key of the parent table; otherwise the replay is
     * refused.
     */
    static NPlusOneWorkload.KeyColumn keyColumn(Connection c, NPlusOneChange.ParentKey key, List<String> notes)
            throws SQLException {
        if (key.label() != null) {
            notes.add("child ids read from column " + key.label() + " of the first statement");
            return NPlusOneWorkload.KeyColumn.label(key.label());
        }
        try (PreparedStatement ps = c.prepareStatement("""
                select pt.relname, pa.attname
                from pg_constraint k
                join pg_class ct on ct.oid = k.conrelid
                join pg_attribute ca on ca.attrelid = k.conrelid and ca.attnum = k.conkey[1]
                join pg_class pt on pt.oid = k.confrelid
                join pg_attribute pa on pa.attrelid = k.confrelid and pa.attnum = k.confkey[1]
                where k.contype = 'f' and cardinality(k.conkey) = 1 and pg_table_is_visible(ct.oid)
                  and ct.relname = ? and ca.attname = ?
                order by k.oid""")) {
            ps.setString(1, key.childTable());
            ps.setString(2, key.fkColumn());
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    NPlusOneWorkload.KeyColumn column = new NPlusOneWorkload.KeyColumn(rs.getString(1), rs.getString(2));
                    notes.add("child id read from parent column " + column + " (foreign key " + key.childTable() + "."
                            + key.fkColumn() + " in the copy)");
                    return column;
                }
            }
        }
        if (key.parentTable() != null) {
            List<String> toOne = new ArrayList<>();
            try (PreparedStatement ps = c.prepareStatement("""
                    select ca.attname
                    from pg_constraint k
                    join pg_class pt on pt.oid = k.conrelid
                    join pg_attribute ca on ca.attrelid = k.conrelid and ca.attnum = k.conkey[1]
                    join pg_class ct on ct.oid = k.confrelid
                    join pg_attribute pa on pa.attrelid = k.confrelid and pa.attnum = k.confkey[1]
                    where k.contype = 'f' and cardinality(k.conkey) = 1 and pg_table_is_visible(pt.oid)
                      and pg_table_is_visible(ct.oid) and pt.relname = ? and ct.relname = ? and pa.attname = ?
                    order by k.oid""")) {
                ps.setString(1, key.parentTable());
                ps.setString(2, key.childTable());
                ps.setString(3, key.fkColumn());
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        toOne.add(rs.getString(1));
                    }
                }
            }
            if (toOne.size() == 1) {
                NPlusOneWorkload.KeyColumn column = new NPlusOneWorkload.KeyColumn(key.parentTable(), toOne.get(0));
                notes.add("child id read from parent column " + column + " (foreign key " + column + " to "
                        + key.childTable() + "." + key.fkColumn() + " in the copy)");
                return column;
            }
            // the child is read by its own primary key: the ids are not the primary key of the parent table
            if (toOne.size() > 1 || key.fkColumn().equals(primaryKey(c, key.childTable()))) {
                throw new ReplayRefusedException("the copy has no single foreign key from " + key.parentTable() + " to "
                        + key.childTable() + "." + key.fkColumn()
                        + ", so the parent column holding the child ids is unknown");
            }
            String primaryKey = primaryKey(c, key.parentTable());
            if (primaryKey != null) {
                NPlusOneWorkload.KeyColumn column = new NPlusOneWorkload.KeyColumn(key.parentTable(), primaryKey);
                notes.add("child id read from parent column " + column + " (primary key of " + key.parentTable()
                        + "; the copy has no foreign key on " + key.childTable() + "." + key.fkColumn() + ")");
                return column;
            }
        }
        throw new ReplayRefusedException("the copy has no foreign key on " + key.childTable() + "." + key.fkColumn()
                + (key.parentTable() == null ? "" : " and no single-column primary key on " + key.parentTable())
                + ", so the parent column holding the child ids is unknown");
    }

    /** The single-column primary key of a table, or null. */
    private static String primaryKey(Connection c, String table) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("""
                select a.attname
                from pg_index i
                join pg_class t on t.oid = i.indrelid
                join pg_attribute a on a.attrelid = t.oid and a.attnum = i.indkey[0]
                where i.indisprimary and i.indnkeyatts = 1 and pg_table_is_visible(t.oid) and t.relname = ?""")) {
            ps.setString(1, table);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getString(1) : null;
            }
        }
    }

    private interface ProbeCheck {
        void check(WorkloadStats before, WorkloadStats after);
    }

    private VerificationResult measure(VerificationResult.Kind kind, String[] names, Connection beforeConn, Workload beforeWorkload,
                                       Connection afterConn, Workload afterWorkload, String change,
                                       List<StatementEvidence> statements, List<String> notes, Instant started,
                                       ProbeCheck check) throws SQLException {
        JdbcRunExecutor before = new JdbcRunExecutor(beforeConn, beforeWorkload, measurement.latencyPerStatementNanos());
        JdbcRunExecutor after = new JdbcRunExecutor(afterConn, afterWorkload, measurement.latencyPerStatementNanos());
        WorkloadStats beforeStats;
        WorkloadStats afterStats;
        try {
            beforeStats = before.probe();
            afterStats = after.probe();
        } catch (SQLException e) {
            if (isConnectionFailure(e, beforeConn, afterConn)) {
                throw e;
            }
            throw new ReplayRefusedException("workload failed on the snapshot: " + e.getMessage(), e);
        }
        check.check(beforeStats, afterStats);
        long emptyQuery = before.emptyQueryNanos();
        Measurement m;
        try {
            m = MeasurementRunner.run(before, after, measurement, progress::measuring);
        } catch (SQLException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
        progress.judging();
        // ADR 0044: EXPLAIN ANALYZE executes the statements, so it runs after the measured runs and cannot change them
        List<Workload.Plan> beforePlans = List.of();
        List<Workload.Plan> afterPlans = List.of();
        List<String> planNotes = new ArrayList<>();
        try {
            beforePlans = before.explain();
            afterPlans = after.explain();
        } catch (SQLException e) {
            if (isConnectionFailure(e, beforeConn, afterConn)) {
                throw e;
            }
            beforePlans = List.of();
            afterPlans = List.of();
            planNotes.add("execution plans not recorded: " + e.getMessage());
        }
        VerdictResult result = VerdictCalculator.evaluate(m.millis(Variant.BEFORE), m.millis(Variant.AFTER), verdict);
        List<String> allNotes = new ArrayList<>(snapshot.evidence().notes());
        allNotes.addAll(m.notes());
        roundTripNote(m, emptyQuery).ifPresent(allNotes::add);
        allNotes.addAll(notes);
        allNotes.addAll(planNotes);
        Evidence evidence = new Evidence(snapshot.evidence(), measurement, synthesis, m.repetitions(),
                m.calibrationNanos(), emptyQuery, m.order(), names[0], names[1], change, statements, beforeStats, afterStats,
                beforePlans, afterPlans, QueryTime.perExecution(m.runs(), Variant.BEFORE),
                QueryTime.perExecution(m.runs(), Variant.AFTER), allNotes, started, Instant.now());
        return new VerificationResult(kind, m.runs(), result, evidence);
    }

    /** Warns when the way to the database, which no change can shorten, is a large part of the faster variant. */
    static Optional<String> roundTripNote(Measurement m, long emptyQueryNanos) {
        double statement = Double.POSITIVE_INFINITY;
        for (Variant v : Variant.values()) {
            double[] perStatement = m.runs().stream().filter(r -> !r.warmup() && r.variant() == v)
                    .filter(r -> r.sample().statements() > 0)
                    .mapToDouble(r -> (double) (r.sample().wallNanos() - r.sample().waitedLatencyNanos())
                            / r.sample().statements()).sorted().toArray();
            if (perStatement.length > 0) {
                statement = Math.min(statement, perStatement[perStatement.length / 2]);
            }
        }
        if (Double.isInfinite(statement) || emptyQueryNanos < LARGE_ROUND_TRIP * statement) {
            return Optional.empty();
        }
        return Optional.of(String.format(Locale.ROOT, "an empty query takes %.2f ms, a measured one %.2f ms: the way to"
                + " the database hides a part of the difference", emptyQueryNanos / 1e6, statement / 1e6));
    }

    private static StatementEvidence evidenceOf(SynthesizedStatement s, FocusedStatement source) {
        Map<Integer, String> fixed = new TreeMap<>();
        source.fixedValues().forEach((k, v) -> fixed.put(k, String.valueOf(v)));
        return new StatementEvidence(s.sql(), s.parameterSets().size(), s.bindings(), s.notes(), s.valuesDigest(), fixed);
    }

    /** SQLSTATE class 08 or a closed connection: an infrastructure failure, not a property of the workload. */
    private static boolean isConnectionFailure(SQLException e, Connection... connections) throws SQLException {
        if (e.getSQLState() != null && e.getSQLState().startsWith("08")) {
            return true;
        }
        for (Connection c : connections) {
            if (c.isClosed()) {
                return true;
            }
        }
        return false;
    }

    private static void analyze(Connection c) throws SQLException {
        try (Statement st = c.createStatement()) {
            st.execute("analyze");
        }
    }

    private static String[] variantNames() {
        int n = SEQUENCE.incrementAndGet();
        return new String[] {"v" + n + "_before", "v" + n + "_after"};
    }
}
