package io.github.akulebyakin.qopt.replay;

import io.github.akulebyakin.qopt.replay.params.ColumnInference;

import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * An index recommendation (US3.1) to verify: the DDL applied to the after-variant and the focused SELECT statements.
 *
 * @param ddl        a single {@code CREATE [UNIQUE] INDEX} statement
 * @param statements captured statements touching the indexed table, in captured order
 */
public record IndexChange(String ddl, List<FocusedStatement> statements) {

    private static final Pattern CREATE_INDEX = Pattern.compile("(?is)\\s*create\\s+(unique\\s+)?index\\s[^;]*;?\\s*");
    private static final Pattern ON_TABLE = Pattern.compile("(?is)\\bon\\s+(?:only\\s+)?((?:\"[^\"]+\"|[\\w$]+)(?:\\.(?:\"[^\"]+\"|[\\w$]+))?)");

    public IndexChange {
        Objects.requireNonNull(ddl, "ddl");
        statements = List.copyOf(statements);
        if (!CREATE_INDEX.matcher(ddl).matches()) {
            throw new ReplayRefusedException("the index variant accepts one CREATE INDEX statement, got: " + ddl);
        }
        if (statements.isEmpty()) {
            throw new ReplayRefusedException("no statements to replay");
        }
        Matcher on = ON_TABLE.matcher(ddl);
        if (!on.find()) {
            throw new ReplayRefusedException("cannot find the indexed table in: " + ddl);
        }
        String table = indexedTable(on.group(1));
        for (FocusedStatement s : statements) {
            Workloads.requireSelect(s.sql());
            if (!ColumnInference.tables(s.sql()).contains(table)) {
                throw new ReplayRefusedException("statement does not read the indexed table " + table + ": " + s.sql());
            }
        }
    }

    /** Last part of a possibly schema-qualified name, case-folded unless quoted. */
    private static String indexedTable(String name) {
        int dot = name.endsWith("\"") ? name.lastIndexOf(".\"") : name.lastIndexOf('.');
        String last = name.substring(dot + 1);
        return last.startsWith("\"") ? last.substring(1, last.length() - 1) : last.toLowerCase(Locale.ROOT);
    }
}
