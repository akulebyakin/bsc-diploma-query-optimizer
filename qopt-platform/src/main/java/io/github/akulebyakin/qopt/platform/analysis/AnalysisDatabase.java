package io.github.akulebyakin.qopt.platform.analysis;

import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * The database on which US2.2 takes execution plans and US3.1 reads the catalog. It must be a copy restored from a
 * project snapshot (ADR 0005), never the target database: the platform never connects to the target database. In the
 * MVP it is configured by {@code qopt.analysis.*}; wave 3 replaces that with the snapshot restore of {@code qopt-replay}.
 */
public interface AnalysisDatabase {

    /** False when no analysis database is configured; US2.2 and US3.1 are then skipped. */
    boolean configured();

    /** Opens a read-only session; the caller closes it. */
    Session open();

    interface Session extends AutoCloseable {

        /** Major version of the server; {@code EXPLAIN (GENERIC_PLAN)} needs 16 or later. */
        int serverMajorVersion();

        /** {@code EXPLAIN (GENERIC_PLAN, FORMAT JSON)} of one statement written with {@code $1..$n}. */
        String explainGenericPlan(String positionalSql);

        /** The table a plan's relation name resolves to under the session's search path. */
        Optional<Table> table(String relationName);

        /** Columns of the table with their type name and effective collation (null for non-collatable types). */
        Map<String, Column> columns(long tableOid);

        /** Indexes of the table. */
        List<Index> indexes(long tableOid);

        /** Table referenced by a single-column foreign key on {@code table.column}, if one exists. */
        Optional<String> referencedTable(long tableOid, String column);

        @Override
        void close();
    }

    record Table(long oid, String schema, String name, double estimatedRows) {
    }

    record Column(String name, String type, String collation) {
    }

    /**
     * An index; {@code columns} are the key columns in order (null for an expression), {@code opclasses} their
     * operator classes.
     */
    record Index(String name, String accessMethod, boolean valid, boolean partial, List<String> columns,
                 List<String> opclasses) {
    }
}
