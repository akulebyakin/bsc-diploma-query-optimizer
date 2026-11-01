package io.github.akulebyakin.qopt.replay;

import java.util.List;
import java.util.Objects;
import java.util.regex.Pattern;

/**
 * An index recommendation (US3.1) to verify: the DDL applied to the after-variant and the focused SELECT statements.
 *
 * @param ddl        a single {@code CREATE [UNIQUE] INDEX} statement
 * @param statements captured statements touching the indexed table, in captured order
 */
public record IndexChange(String ddl, List<FocusedStatement> statements) {

    private static final Pattern CREATE_INDEX = Pattern.compile("(?is)\\s*create\\s+(unique\\s+)?index\\s[^;]*;?\\s*");

    public IndexChange {
        Objects.requireNonNull(ddl, "ddl");
        statements = List.copyOf(statements);
        if (!CREATE_INDEX.matcher(ddl).matches()) {
            throw new ReplayRefusedException("the index variant accepts one CREATE INDEX statement, got: " + ddl);
        }
        if (statements.isEmpty()) {
            throw new ReplayRefusedException("no statements to replay");
        }
        for (FocusedStatement s : statements) {
            Workloads.requireSelect(s.sql());
        }
    }
}
