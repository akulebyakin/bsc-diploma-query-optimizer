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

        /**
         * {@code EXPLAIN (GENERIC_PLAN, VERBOSE, FORMAT JSON)} of one statement written with {@code $1..$n}; one
         * trailing {@code ;} is removed, any other {@code ;} is refused.
         */
        String explainGenericPlan(String positionalSql);

        /**
         * The table named by a plan node: by schema and name when the plan gives the schema ({@code EXPLAIN VERBOSE}),
         * otherwise ({@code schema} null) as the name resolves under the session's search path.
         */
        Optional<Table> table(String schema, String relationName);

        /** Columns of the table with their base type and effective collation. */
        Map<String, Column> columns(long tableOid);

        /** Indexes of the table. */
        List<Index> indexes(long tableOid);

        /** Table referenced by a single-column foreign key on {@code table.column}, if one exists. */
        Optional<String> referencedTable(long tableOid, String column);

        @Override
        void close();
    }

    /** A table; {@code estimatedRows} is {@code pg_class.reltuples}, -1 if the table was never analyzed. */
    record Table(long oid, String schema, String name, double estimatedRows) {

        boolean analyzed() {
            return estimatedRows >= 0;
        }

        String qualifiedName() {
            return schema + "." + name;
        }
    }

    /**
     * A column: {@code baseType} is the {@code pg_type.typname} of its type (e.g. {@code text}, {@code varchar},
     * {@code bpchar}, {@code citext}); {@code collationProvider} is {@code c} (libc), {@code i} (ICU), {@code b}
     * (builtin) or null for a non-collatable type; {@code collationLocale} the locale of the effective collation (the
     * database default resolved).
     */
    record Column(String name, String baseType, String collationProvider, String collationLocale) {

        /** True if the collation sorts by bytes or code points, so a default btree serves a prefix LIKE. */
        boolean cLikeCollation() {
            return "b".equals(collationProvider)
                    || ("c".equals(collationProvider) && ("C".equals(collationLocale) || "POSIX".equals(collationLocale)));
        }
    }

    /**
     * An index; {@code columns} are the key columns in order (null for an expression), {@code opclasses} their
     * operator classes.
     */
    record Index(String name, String accessMethod, boolean valid, boolean partial, List<String> columns,
                 List<String> opclasses) {
    }
}
