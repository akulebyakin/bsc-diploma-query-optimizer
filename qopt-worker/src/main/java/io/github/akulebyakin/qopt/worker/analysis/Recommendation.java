package io.github.akulebyakin.qopt.worker.analysis;

import io.github.akulebyakin.qopt.commons.reference.RecommendationKind;
import io.github.akulebyakin.qopt.commons.reference.RecommendationStatus;
import io.github.akulebyakin.qopt.commons.suggestion.OrmChange;
import io.github.akulebyakin.qopt.commons.workload.StatementFingerprint;

import java.util.List;

/**
 * A recommendation as stored and listed (US3.1, US3.2); status {@code UNVERIFIED} until verification (US4.1).
 * {@code id} and {@code problemId} are null before it is stored; the id stays the same across runs ({@link #key}) and
 * the status is kept.
 *
 * @param indexDdl         {@code CREATE_INDEX}: the index to verify; {@code N_PLUS_ONE_FIX}: a supporting index on the
 *                         foreign key when the analysis database shows none
 * @param beforeSql        the flagged statement (normalized, {@code ?} placeholders)
 * @param batchSize        {@code N_PLUS_ONE_FIX}: ids per batch load; {@code BATCH_WRITE}: rows one request writes
 * @param afterSqlTemplate {@code N_PLUS_ONE_FIX}: {@code beforeSql} with {@code fk = ?} replaced by
 *                         {@code fk in ({ids})}, see {@link NPlusOneAdvisor#expand}; null when the rewrite is not
 *                         safe, with the reason in {@code afterSqlNote}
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
        String afterSqlNote,
        String parentSql,
        String childTable,
        String fkColumn,
        String parentTable,
        String association,
        Integer batchSize,
        List<OrmChange> ormChanges) {

    public static final String CREATE_INDEX = RecommendationKind.CREATE_INDEX.name();
    public static final String N_PLUS_ONE_FIX = RecommendationKind.N_PLUS_ONE_FIX.name();
    public static final String BATCH_WRITE = RecommendationKind.BATCH_WRITE.name();
    public static final String UNVERIFIED = RecommendationStatus.UNVERIFIED.name();

    /**
     * Identity across runs and problems. {@code CREATE_INDEX}: SHA-256 of kind and DDL only, so the same index is one
     * recommendation per project whichever problems it addresses (ADR 0034). Other kinds: SHA-256 of the problem key
     * and kind (the supporting index of an N+1 fix may come and go without changing the fix).
     */
    String key(String problemKey) {
        if (isIndex()) {
            return StatementFingerprint.sha256(kind + "\n" + indexDdl);
        }
        return StatementFingerprint.sha256(problemKey + "\n" + kind + "\n");
    }

    /** A {@code BATCH_WRITE} suggestion (ADR 0066): the single-row INSERT and the rows one request or run writes. */
    public static Recommendation batchWrite(String insertSql, int rows, String unit) {
        return new Recommendation(null, null, BATCH_WRITE, UNVERIFIED,
                "Send the " + rows + " INSERTs of one " + unit + " as one JDBC batch: hibernate.jdbc.batch_size=" + rows
                        + " for the whole application, or session.setJdbcBatchSize(" + rows + ") for this place only",
                null, insertSql, null, null, null,
                null, null, null, null, rows, null);
    }

    /** A {@code CREATE_INDEX} recommendation with its DDL: one per project and DDL (ADR 0034). */
    boolean isIndex() {
        return CREATE_INDEX.equals(kind) && indexDdl != null;
    }
}
