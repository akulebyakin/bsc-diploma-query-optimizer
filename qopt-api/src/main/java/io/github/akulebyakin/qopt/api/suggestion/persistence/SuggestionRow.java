package io.github.akulebyakin.qopt.api.suggestion.persistence;

/**
 * One suggestion as the lists and details read it: the row of {@code v_recommendation_overview} (status, latest
 * verification), the recommendation with its kind-specific columns (JOINED inheritance; null in list rows), and the
 * facts of its problem that its title is built from.
 *
 * @param problemSql   normalized query of the problem ({@code v_problem_list.statement_sql})
 * @param scannedTable table of the latest full-scan evidence of the problem, null for other problem types
 * @param scanFilter   filter of the same evidence
 * @param subject      what a finding of a catalog check is about ({@code v_problem_list.subject})
 */
public record SuggestionRow(RecommendationOverviewView overview, RecommendationEntity recommendation,
        String problemSql, String scannedTable, String scanFilter, String subject) {

    /** List row without the kind-specific columns. */
    public SuggestionRow(RecommendationOverviewView overview, String problemSql, String scannedTable, String scanFilter, String subject) {
        this(overview, null, problemSql, scannedTable, scanFilter, subject);
    }
}
