package io.github.akulebyakin.qopt.platform.analysis;

import java.util.List;

/**
 * A recommendation as stored and listed (US3.1, US3.2); status {@code UNVERIFIED} until verification (US4.1).
 * {@code id} and {@code problemId} are null before it is stored.
 *
 * @param indexDdl         {@code CREATE_INDEX}: the index to verify; {@code N_PLUS_ONE_FIX}: a supporting index on the
 *                         foreign key when the analysis database shows none
 * @param beforeSql        the flagged statement (normalized, {@code ?} placeholders)
 * @param afterSqlTemplate {@code N_PLUS_ONE_FIX}: {@code beforeSql} with {@code fk = ?} replaced by
 *                         {@code fk in ({ids})}, see {@link NPlusOneAdvisor#expand}
 */
public record Recommendation(
        Long id,
        Long problemId,
        String kind,
        String status,
        String summary,
        String indexDdl,
        String beforeSql,
        String afterSqlTemplate,
        String parentSql,
        String childTable,
        String fkColumn,
        String parentTable,
        String association,
        Integer batchSize,
        List<NPlusOneAdvisor.OrmChange> ormChanges) {

    public static final String CREATE_INDEX = "CREATE_INDEX";
    public static final String N_PLUS_ONE_FIX = "N_PLUS_ONE_FIX";
    public static final String UNVERIFIED = "UNVERIFIED";
}
