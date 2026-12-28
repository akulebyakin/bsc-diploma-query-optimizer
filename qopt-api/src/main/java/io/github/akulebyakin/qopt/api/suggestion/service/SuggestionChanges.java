package io.github.akulebyakin.qopt.api.suggestion.service;

import java.util.ArrayList;
import java.util.List;

import io.github.akulebyakin.qopt.api.suggestion.persistence.BatchWriteRecommendation;
import io.github.akulebyakin.qopt.api.suggestion.persistence.IndexRecommendation;
import io.github.akulebyakin.qopt.api.suggestion.persistence.OrmFixRecommendation;
import io.github.akulebyakin.qopt.api.suggestion.persistence.RecommendationEntity;
import io.github.akulebyakin.qopt.api.suggestion.persistence.RewriteRecommendation;
import io.github.akulebyakin.qopt.commons.suggestion.OrmChange;

/**
 * The proposed change of a suggestion as text, from the columns of its kind table (ported from the platform's
 * {@code ProblemBrowser.suggestion}). The diff is a list of removed and added lines, not a patch of a source file:
 * the platform does not know the application's files.
 */
final class SuggestionChanges {

    private SuggestionChanges() {
    }

    /** The change in one line: the index DDL, the first ORM change ("snippet on target") or the rewritten query. */
    static String change(RecommendationEntity recommendation) {
        return switch (recommendation) {
            case IndexRecommendation index -> index.getIndexDdl();
            case RewriteRecommendation rewrite -> rewrite.getRewrittenSql();
            case OrmFixRecommendation orm -> ormChange(orm);
            case BatchWriteRecommendation batch -> batchChange(batch);
            default -> recommendation.getSummary();
        };
    }

    /** Removed ({@code -}) and added ({@code +}) lines of the change. */
    static String diff(RecommendationEntity recommendation) {
        return switch (recommendation) {
            case IndexRecommendation index -> added(withSemicolon(index.getIndexDdl()));
            case RewriteRecommendation rewrite -> removed(recommendation.getBeforeSql()) + "\n"
                    + added(rewrite.getRewrittenSql());
            case OrmFixRecommendation orm -> ormDiff(orm);
            case BatchWriteRecommendation batch -> added(batchChange(batch) + "\n// or for this place only:\nsession.setJdbcBatchSize("
                    + batch.getBatchRows() + ");");
            default -> "";
        };
    }

    /** The effect the generator stated: the explanation of a rewrite; nothing for the other kinds. */
    static String expectedEffect(RecommendationEntity recommendation) {
        return recommendation instanceof RewriteRecommendation rewrite ? rewrite.getExplanation() : null;
    }

    /** The JDBC settings that let Hibernate send the INSERTs as one batch (ADR 0066). */
    static String batchChange(BatchWriteRecommendation batch) {
        return "hibernate.jdbc.batch_size=" + batch.getBatchRows();
    }

    private static String ormChange(OrmFixRecommendation orm) {
        List<OrmChange> changes = orm.getOrmChanges();
        if (!changes.isEmpty()) {
            OrmChange first = changes.getFirst();
            String snippet = blankToNull(first.snippet());
            String target = blankToNull(first.target());
            if (snippet != null) {
                return target == null ? snippet : snippet + " on " + target;
            }
        }
        if (orm.getSupportingIndexDdl() != null) {
            return orm.getSupportingIndexDdl();
        }
        return orm.getAfterSqlTemplate() != null ? orm.getAfterSqlTemplate() : orm.getSummary();
    }

    private static String ormDiff(OrmFixRecommendation orm) {
        List<String> lines = new ArrayList<>();
        for (OrmChange change : orm.getOrmChanges()) {
            String snippet = blankToNull(change.snippet());
            if (snippet != null) {
                lines.add(added(snippet));
            }
        }
        if (orm.getAfterSqlTemplate() != null) {
            lines.add(removed(orm.getBeforeSql()));
            lines.add(added(orm.getAfterSqlTemplate()));
        }
        if (orm.getSupportingIndexDdl() != null) {
            lines.add(added(withSemicolon(orm.getSupportingIndexDdl())));
        }
        return String.join("\n", lines);
    }

    static String added(String text) {
        return prefixLines("+", text);
    }

    static String removed(String text) {
        return prefixLines("-", text);
    }

    private static String prefixLines(String prefix, String text) {
        return prefix + String.join("\n" + prefix, text.strip().split("\\R"));
    }

    private static String withSemicolon(String ddl) {
        String stripped = ddl.strip();
        return stripped.endsWith(";") ? stripped : stripped + ";";
    }

    private static String blankToNull(String text) {
        return text == null || text.isBlank() ? null : text;
    }
}
