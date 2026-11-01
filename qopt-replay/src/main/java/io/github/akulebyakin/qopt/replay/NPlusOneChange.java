package io.github.akulebyakin.qopt.replay;

import io.github.akulebyakin.qopt.replay.workload.NPlusOneWorkload;

import java.util.Objects;

/**
 * An N+1 fix (US3.2) to verify as SQL (ADR 0005): the parent statement, the child statement issued once per parent row,
 * and the batch statement the fix would emit.
 *
 * @param parent           parent statement; its parameters are synthesized like any focused statement
 * @param parentKeyColumn  label of the parent result column holding the child id (e.g. {@code id} of {@code pets})
 * @param childSql         child statement with one placeholder, e.g. {@code select ... from visits v where v.pet_id = ?}
 * @param batchSqlTemplate after-variant with {@code IN (?)}, e.g. {@code select ... from visits v where v.pet_id in (?)}
 */
public record NPlusOneChange(FocusedStatement parent, String parentKeyColumn, String childSql, String batchSqlTemplate) {

    public NPlusOneChange {
        Objects.requireNonNull(parent, "parent");
        Objects.requireNonNull(parentKeyColumn, "parentKeyColumn");
        Objects.requireNonNull(childSql, "childSql");
        Objects.requireNonNull(batchSqlTemplate, "batchSqlTemplate");
        Workloads.requireSelect(parent.sql());
        Workloads.requireSelect(childSql);
        Workloads.requireSelect(batchSqlTemplate);
        if (childSql.chars().filter(c -> c == '?').count() != 1) {
            throw new ReplayRefusedException("child SQL must have exactly one placeholder (the id)");
        }
        try {
            NPlusOneWorkload.expandInList(batchSqlTemplate, 1);
        } catch (IllegalArgumentException e) {
            throw new ReplayRefusedException(e.getMessage());
        }
    }

    /** Uses the batch statement derived from {@code childSql} by replacing {@code = ?} with {@code in (?)}. */
    public static NPlusOneChange batchFetch(FocusedStatement parent, String parentKeyColumn, String childSql) {
        return new NPlusOneChange(parent, parentKeyColumn, childSql, NPlusOneWorkload.batchTemplateOf(childSql));
    }
}
