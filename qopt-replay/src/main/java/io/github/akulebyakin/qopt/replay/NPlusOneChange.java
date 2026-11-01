package io.github.akulebyakin.qopt.replay;

import io.github.akulebyakin.qopt.replay.workload.NPlusOneWorkload;
import io.github.akulebyakin.qopt.replay.workload.NPlusOneWorkload.BatchForm;

import java.util.Objects;

/**
 * An N+1 fix (US3.2) to verify as SQL (ADR 0005): the parent statement, the child statement issued once per parent row,
 * and the batch statement the fix would emit.
 *
 * @param parent           parent statement; its parameters are synthesized like any focused statement
 * @param parentKeyColumn  label of the parent result column holding the child id (e.g. {@code id} of {@code pets})
 * @param childSql         child statement with one placeholder, e.g. {@code select ... from visits v where v.pet_id = ?}
 * @param batchSqlTemplate after-variant, e.g. {@code ... where v.pet_id = any (?)} or {@code ... where v.pet_id in (?)}
 * @param batchForm        form of {@code batchSqlTemplate}
 */
public record NPlusOneChange(FocusedStatement parent, String parentKeyColumn, String childSql, String batchSqlTemplate,
                             BatchForm batchForm) {

    public NPlusOneChange {
        Objects.requireNonNull(parent, "parent");
        Objects.requireNonNull(parentKeyColumn, "parentKeyColumn");
        Objects.requireNonNull(childSql, "childSql");
        Objects.requireNonNull(batchSqlTemplate, "batchSqlTemplate");
        Objects.requireNonNull(batchForm, "batchForm");
        Workloads.requireSelect(parent.sql());
        Workloads.requireSelect(childSql);
        Workloads.requireSelect(batchSqlTemplate);
        if (childSql.chars().filter(c -> c == '?').count() != 1) {
            throw new ReplayRefusedException("child SQL must have exactly one placeholder (the id)");
        }
        try {
            NPlusOneWorkload.validateTemplate(batchSqlTemplate, batchForm);
        } catch (IllegalArgumentException e) {
            throw new ReplayRefusedException(e.getMessage());
        }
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
        String template;
        try {
            template = NPlusOneWorkload.batchTemplateOf(childSql, form);
        } catch (IllegalArgumentException e) {
            throw new ReplayRefusedException(e.getMessage());
        }
        return new NPlusOneChange(parent, parentKeyColumn, childSql, template, form);
    }
}
