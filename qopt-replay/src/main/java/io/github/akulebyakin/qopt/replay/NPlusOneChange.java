package io.github.akulebyakin.qopt.replay;

import io.github.akulebyakin.qopt.replay.workload.NPlusOneWorkload;
import io.github.akulebyakin.qopt.replay.workload.NPlusOneWorkload.BatchForm;

import java.util.Objects;
import java.util.regex.Pattern;

/**
 * An N+1 fix (US3.2) to verify as SQL (ADR 0005): the parent statement, the child statement issued once per parent row,
 * and the batch statement the fix would emit.
 *
 * @param parent           parent statement; its parameters are synthesized like any focused statement
 * @param parentKey        where the child id is in the parent result
 * @param childSql         child statement with one placeholder, e.g. {@code select ... from visits v where v.pet_id = ?}
 * @param batchSqlTemplate after-variant, e.g. {@code ... where v.pet_id = any (?)} or {@code ... where v.pet_id in (?)}
 * @param batchForm        form of {@code batchSqlTemplate}
 * @param batchSize        largest number of ids per batch statement ({@code @BatchSize(size = n)}); 0 for all ids of
 *                         one parent execution in one statement
 */
public record NPlusOneChange(FocusedStatement parent, ParentKey parentKey, String childSql, String batchSqlTemplate,
                             BatchForm batchForm, int batchSize) {

    private static final Pattern GROUP_BY = Pattern.compile("\\bgroup\\s+by\\b", Pattern.CASE_INSENSITIVE);

    /**
     * Where the child id is in the parent result: a column label, or the foreign key of the child statement, resolved
     * on the database copy before the replay (the referenced column; without a foreign key in the copy, the
     * single-column primary key of the parent table).
     *
     * @param label       column label, or null for a foreign key
     * @param childTable  table of the child statement (foreign key form)
     * @param fkColumn    foreign key column compared with the id in the child statement
     * @param parentTable table of the parent statement when known; used without a foreign key in the copy
     */
    public record ParentKey(String label, String childTable, String fkColumn, String parentTable) {

        public ParentKey {
            if (label == null && (childTable == null || fkColumn == null)) {
                throw new IllegalArgumentException("a parent key needs a label or a child table and foreign key column");
            }
        }

        public static ParentKey label(String label) {
            return new ParentKey(Objects.requireNonNull(label, "label"), null, null, null);
        }

        public static ParentKey foreignKey(String childTable, String fkColumn, String parentTable) {
            return new ParentKey(null, childTable, fkColumn, parentTable);
        }

        @Override
        public String toString() {
            return label != null ? label : "column referenced by " + childTable + "." + fkColumn;
        }
    }

    public NPlusOneChange {
        Objects.requireNonNull(parent, "parent");
        Objects.requireNonNull(parentKey, "parentKey");
        Objects.requireNonNull(childSql, "childSql");
        Objects.requireNonNull(batchSqlTemplate, "batchSqlTemplate");
        Objects.requireNonNull(batchForm, "batchForm");
        Workloads.requireSelect(parent.sql());
        Workloads.requireSelect(childSql);
        Workloads.requireSelect(batchSqlTemplate);
        if (childSql.chars().filter(c -> c == '?').count() != 1) {
            throw new ReplayRefusedException("child SQL must have exactly one placeholder (the id)");
        }
        if (batchSize < 0) {
            throw new ReplayRefusedException("batch size must not be negative");
        }
        try {
            NPlusOneWorkload.validateTemplate(batchSqlTemplate, batchForm);
        } catch (IllegalArgumentException e) {
            throw new ReplayRefusedException(e.getMessage());
        }
    }

    /** Whether the batch statement returns one row per group instead of the rows of the child statements (ADR 0071). */
    public boolean groupedBatch() {
        return GROUP_BY.matcher(batchSqlTemplate).find();
    }

    /** All ids of a parent execution in one batch statement; the id read by column label. */
    public NPlusOneChange(FocusedStatement parent, String parentKeyColumn, String childSql, String batchSqlTemplate,
                          BatchForm batchForm) {
        this(parent, ParentKey.label(parentKeyColumn), childSql, batchSqlTemplate, batchForm, 0);
    }

    /**
     * Batch fetch in the form Hibernate 6.6 emits for {@code @BatchSize} on PostgreSQL: {@code = ?} of the child
     * statement becomes {@code = any (?)} with one array parameter (ADR 0005 amendment).
     */
    public static NPlusOneChange batchFetch(FocusedStatement parent, String parentKeyColumn, String childSql) {
        return batchFetch(parent, parentKeyColumn, childSql, BatchForm.ANY_ARRAY);
    }

    /** Batch fetch in the given form; {@link BatchForm#IN_LIST} gives {@code in (?, ..., ?)}. */
    public static NPlusOneChange batchFetch(FocusedStatement parent, String parentKeyColumn, String childSql, BatchForm form) {
        return batchFetch(parent, ParentKey.label(parentKeyColumn), childSql, form, 0);
    }

    /** Batch fetch with the given parent key, form and batch size (0 for no limit). */
    public static NPlusOneChange batchFetch(FocusedStatement parent, ParentKey parentKey, String childSql,
                                            BatchForm form, int batchSize) {
        String template;
        try {
            template = NPlusOneWorkload.batchTemplateOf(childSql, form);
        } catch (IllegalArgumentException e) {
            throw new ReplayRefusedException(e.getMessage());
        }
        return new NPlusOneChange(parent, parentKey, childSql, template, form, batchSize);
    }
}
