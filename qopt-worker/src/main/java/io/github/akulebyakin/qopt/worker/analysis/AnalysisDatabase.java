package io.github.akulebyakin.qopt.worker.analysis;

import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * The database on which US2.2 takes execution plans and US3.1 reads the catalog. It must be a copy restored from a
 * project snapshot (ADR 0005), never the target database: the platform never connects to the target database. The
 * worker restores the project's latest registered snapshot with {@code qopt-replay} ({@link RestoredAnalysisDatabase});
 * a configured {@code qopt.analysis.jdbc-url} overrides that (tests, {@link JdbcAnalysisDatabase}).
 */
public interface AnalysisDatabase {

    /** False when no analysis database is configured; US2.2 and US3.1 are then skipped. */
    boolean configured();

    /** Opens a read-only session; the caller closes it. */
    Session open();

    /** Why there is no analysis database, for the note of a run whose full-scan step was skipped. */
    default String unavailableReason() {
        return "no analysis database configured (qopt.analysis.jdbc-url); full-scan detection and index"
                + " recommendations need a copy restored from a snapshot";
    }

    /** The registered snapshot the copy was restored from ({@code analysis_run.snapshot_id}); null if none. */
    default Long snapshotId() {
        return null;
    }

    interface Session extends AutoCloseable {

        /** Major version of the server; a generic plan needs 12 or later. */
        int serverMajorVersion();

        /**
         * {@code EXPLAIN (GENERIC_PLAN, VERBOSE, FORMAT JSON)} of one statement written with {@code $1..$n}; before
         * PostgreSQL 16 the same plan comes from a prepared statement. One trailing {@code ;} is removed, any other
         * {@code ;} is refused.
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

        /** The primary key column of the table, if the key has exactly one. */
        Optional<String> primaryKey(long tableOid);

        /** Whether a single-column foreign key of the table references {@code referencedOid}. */
        boolean references(long tableOid, long referencedOid);

        /**
         * Every valid index of the user schemas with the signature that decides whether two indexes are the same
         * (check C09, ADR 0050).
         */
        List<IndexEntry> indexCatalog();

        /**
         * Every foreign key of the user schemas without a usable index that starts with its columns (check C21, ADR
         * 0098).
         */
        List<ForeignKey> foreignKeysWithoutIndex();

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
     * database default resolved); {@code enumType} is true for a PostgreSQL enum. {@code blockingCasts} are the
     * implicit casts from the enum type to another one, as {@code visit_state AS text}, if they make PostgreSQL refuse
     * the comparison of the column with a value of its own type ("operator is not unique"); empty otherwise.
     * {@code shares} describe how even the values are.
     */
    record Column(String name, String baseType, String collationProvider, String collationLocale, boolean enumType,
                  List<String> blockingCasts, Shares shares) {

        /**
         * Parts of the table that the most common and the rarest known value fill, from {@code pg_stats} (ADR 0105);
         * null if not known.
         */
        record Shares(double mostCommon, double rarest) {
        }

        public Column(String name, String baseType, String collationProvider, String collationLocale, boolean enumType,
                      List<String> blockingCasts) {
            this(name, baseType, collationProvider, collationLocale, enumType, blockingCasts, null);
        }

        /** Names {@code format_type} prints where they differ from {@code pg_type.typname}. */
        private static final Map<String, String> SQL_NAMES = Map.of("int2", "smallint", "int4", "integer",
                "int8", "bigint", "bool", "boolean", "float4", "real", "float8", "double precision",
                "bpchar", "character", "timestamp", "timestamp without time zone",
                "timestamptz", "timestamp with time zone");

        Column(String name, String baseType, String collationProvider, String collationLocale) {
            this(name, baseType, collationProvider, collationLocale, false);
        }

        public Column(String name, String baseType, String collationProvider, String collationLocale,
                      boolean enumType) {
            this(name, baseType, collationProvider, collationLocale, enumType, List.of());
        }

        /**
         * True if an index on the column still serves a filter that shows it as {@code (column)::castType}:
         * {@code varchar} to {@code text} only relabels the value and both use the same operator class. Every other
         * cast converts the value, so the planner cannot look it up in an index on the plain column.
         */
        boolean indexableAs(String castType) {
            return castType == null || castType.equals(SQL_NAMES.getOrDefault(baseType, baseType))
                    || ("varchar".equals(baseType) && (castType.equals("text")
                            || castType.startsWith("character varying")));
        }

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

    /** A foreign key: its {@code table} (the child) points to {@code referencedTable}. */
    record ForeignKey(String name, Table table, List<String> columns, String referencedTable) {
    }

    /**
     * An index for the duplicate check: two indexes of one table with equal {@code signature} (access method, key and
     * included columns, operator classes, collations, options, expressions and predicate) answer the same queries.
     *
     * @param constraint the index backs a constraint (primary key, unique, exclusion)
     * @param definition {@code pg_get_indexdef}
     */
    record IndexEntry(String schema, String table, String name, boolean primary, boolean unique, boolean constraint,
                      String definition, String signature) {
    }
}
