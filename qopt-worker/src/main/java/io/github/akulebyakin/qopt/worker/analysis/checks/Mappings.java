package io.github.akulebyakin.qopt.worker.analysis.checks;

import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.function.Predicate;

import io.github.akulebyakin.qopt.protocol.MappingReport;
import io.github.akulebyakin.qopt.protocol.MappingReport.AssociationMapping;
import io.github.akulebyakin.qopt.protocol.MappingReport.EntityMapping;
import io.github.akulebyakin.qopt.worker.analysis.AnalysisRepository.FingerprintGroup;
import io.github.akulebyakin.qopt.worker.analysis.Fingerprints;

/** Helpers of the mapping checks (ADR 0064): matching the mapping to observed statements. */
public final class Mappings {

    static final String NO_SUGGESTION = "The fix changes the mapping or a setting; the replay runs the recorded SQL,"
            + " so it cannot measure it. Restart the application with the fix: the next analysis reads the new"
            + " mapping and shows whether the statements went down.";

    private Mappings() {
    }

    /** True for a reading statement (SELECT or WITH), not a sequence call. */
    static boolean read(String sql) {
        return Fingerprints.isQuery(sql) && !SqlShapes.nextval(sql);
    }

    /** The most expensive group that matches. */
    static Optional<FingerprintGroup> costliest(List<FingerprintGroup> groups, Predicate<FingerprintGroup> filter) {
        return groups.stream().filter(filter).max(Comparator.comparingLong(FingerprintGroup::durationNanos));
    }

    /** The entity stored in {@code table} (case-insensitive, as PostgreSQL folds unquoted names). */
    static Optional<EntityMapping> entityOf(MappingReport report, String table) {
        String bare = SqlShapes.bareName(SqlShapes.unquote(table)).toLowerCase(Locale.ROOT);
        return report.entities().stream()
                .filter(e -> SqlShapes.bareName(e.table()).toLowerCase(Locale.ROOT).equals(bare))
                .findFirst();
    }

    /** Whether two names of a table are the same without schema, quotes and case. */
    static boolean sameTable(String a, String b) {
        return SqlShapes.bareName(SqlShapes.unquote(a)).equalsIgnoreCase(SqlShapes.bareName(SqlShapes.unquote(b)));
    }

    /**
     * The one-to-one association without the foreign key that the statement loads for one owner (ADR 0105): it reads
     * the table that holds the foreign key by that key. Empty for a report of an older collector.
     */
    public static Optional<AssociationMapping> inverseOneToOne(MappingReport report, String sql) {
        return SqlShapes.firstTable(sql).flatMap(table -> report.associations().stream()
                .filter(a -> a.inverseOneToOne() && a.keyColumn() != null && sameTable(a.targetTable(), table)
                        && SqlShapes.filteredBy(sql, a.keyColumn()))
                .findFirst());
    }

    /** A setting of the report, or "not set". */
    static String setting(MappingReport report, String key) {
        return report.settings().getOrDefault(key, "not set");
    }

    /** True if the setting is a number above 1. */
    static boolean batching(MappingReport report) {
        try {
            return Integer.parseInt(report.settings().getOrDefault("hibernate.jdbc.batch_size", "0").trim()) > 1;
        } catch (NumberFormatException e) {
            return false;
        }
    }

    /** Short name of an entity: {@code Model$Owner} becomes {@code Owner}. */
    static String simple(String entity) {
        int cut = Math.max(entity.lastIndexOf('$'), entity.lastIndexOf('.'));
        return entity.substring(cut + 1);
    }
}
