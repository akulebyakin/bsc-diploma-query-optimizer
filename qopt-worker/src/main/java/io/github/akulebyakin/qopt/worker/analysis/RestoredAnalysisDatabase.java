package io.github.akulebyakin.qopt.worker.analysis;

import java.nio.file.Path;
import java.sql.SQLException;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import io.github.akulebyakin.qopt.replay.snapshot.ContainerSettings;
import io.github.akulebyakin.qopt.replay.snapshot.SnapshotDatabase;
import io.github.akulebyakin.qopt.worker.analysis.JdbcAnalysisDatabase.AnalysisDatabaseException;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * An analysis copy restored from a registered snapshot for one run (ADR 0005): {@link #open()} starts a fresh
 * PostgreSQL container with {@code qopt-replay}'s {@link SnapshotDatabase}, restores the dump, and connects with the
 * copy's read-only analysis role; closing the session stops and removes the container. A failed restore is reported
 * as an {@link AnalysisDatabaseException}, so the run still stores the N+1 findings and says why plans are missing.
 */
final class RestoredAnalysisDatabase implements AnalysisDatabase {

    private static final Logger log = LoggerFactory.getLogger(RestoredAnalysisDatabase.class);

    private final long snapshotId;
    private final Path file;
    private final ContainerSettings settings;
    private final Duration statementTimeout;

    RestoredAnalysisDatabase(long snapshotId, Path file, ContainerSettings settings, Duration statementTimeout) {
        this.snapshotId = snapshotId;
        this.file = file;
        this.settings = settings;
        this.statementTimeout = statementTimeout;
    }

    @Override
    public boolean configured() {
        return true;
    }

    @Override
    public Long snapshotId() {
        return snapshotId;
    }

    Path file() {
        return file;
    }

    @Override
    public Session open() {
        long started = System.nanoTime();
        SnapshotDatabase copy;
        try {
            copy = SnapshotDatabase.start(file, settings);
        } catch (RuntimeException e) {
            throw new AnalysisDatabaseException("cannot restore the snapshot into an analysis copy ("
                    + e.getClass().getSimpleName() + ")", e);
        }
        try {
            io.github.akulebyakin.qopt.replay.snapshot.AnalysisDatabase role = copy.analysisDatabase();
            log.info("Analysis copy of snapshot {} restored in {} ms", snapshotId,
                    (System.nanoTime() - started) / 1_000_000);
            // the session goes straight into the returned wrapper, which closes it together with the copy
            return new ContainerSession(JdbcAnalysisDatabase.openSession(role.jdbcUrl(), role.user(), role.password(),
                    statementTimeout), copy);
        } catch (SQLException | RuntimeException e) {
            copy.close();
            throw e instanceof AnalysisDatabaseException a ? a
                    : new AnalysisDatabaseException("cannot open the restored analysis copy", e);
        }
    }

    /** Delegates to the JDBC session; closing it also removes the container with the copy. */
    private record ContainerSession(Session session, SnapshotDatabase copy) implements Session {

        @Override
        public int serverMajorVersion() {
            return session.serverMajorVersion();
        }

        @Override
        public String explainGenericPlan(String positionalSql) {
            return session.explainGenericPlan(positionalSql);
        }

        @Override
        public Optional<Table> table(String schema, String relationName) {
            return session.table(schema, relationName);
        }

        @Override
        public Map<String, Column> columns(long tableOid) {
            return session.columns(tableOid);
        }

        @Override
        public List<Index> indexes(long tableOid) {
            return session.indexes(tableOid);
        }

        @Override
        public Optional<String> referencedTable(long tableOid, String column) {
            return session.referencedTable(tableOid, column);
        }

        @Override
        public Optional<String> primaryKey(long tableOid) {
            return session.primaryKey(tableOid);
        }

        @Override
        public boolean references(long tableOid, long referencedOid) {
            return session.references(tableOid, referencedOid);
        }

        @Override
        public List<IndexEntry> indexCatalog() {
            return session.indexCatalog();
        }

        @Override
        public List<ForeignKey> foreignKeysWithoutIndex() {
            return session.foreignKeysWithoutIndex();
        }

        @Override
        public void close() {
            try {
                session.close();
            } finally {
                copy.close();
            }
        }
    }
}
