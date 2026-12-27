package io.github.akulebyakin.qopt.replay.params;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.IntStream;

/**
 * Relates each {@code ?} of a normalized statement to the column it is compared with (ADR 0005, parameter synthesis).
 *
 * <p>Supported predicates, with aliases resolved from {@code FROM} and {@code JOIN}:
 * {@code col = ?}, {@code col <op> ?} for {@code < > <= >= <> !=}, {@code ? = col}, {@code col [not] like|ilike ?},
 * {@code col [not] between ? and ?}, {@code col [not] in (?, ...)}, {@code col = any (?)} with one array parameter (the
 * form Hibernate uses on PostgreSQL for batch loads and multi-valued parameters); and the pagination clauses {@code LIMIT ?},
 * {@code OFFSET ?}, {@code FETCH FIRST|NEXT ? ROWS}. Everything else, for example a function or cast around the column,
 * arithmetic, an unqualified column with several tables, or an alias bound to two tables, is {@link
 * ParameterBinding.Unresolved}: the caller must refuse verification rather than guess.
 *
 * <p>The collector masks inline literals too ({@code escape '\'} arrives as {@code escape ?}). A masked {@code ESCAPE}
 * literal is restored as {@code '\'}: the synthesized LIKE patterns are escaped with a backslash, so the escape
 * character belongs to the generated value, not to the captured one. Any other masked literal makes the number of
 * placeholders differ from the number of parameter shapes and is refused by the synthesizer.
 */
public final class ColumnInference {

    private static final Set<String> COMPARISONS = Set.of("=", "<", ">", "<=", ">=", "<>", "!=");
    private static final Set<String> PREDICATE_STARTS = Set.of("where", "and", "or", "on", "not", "having", "when");
    private static final Set<String> RESERVED_AFTER_TABLE = Set.of(
            "where", "join", "inner", "left", "right", "full", "cross", "outer", "natural", "on", "using", "group",
            "order", "limit", "offset", "fetch", "union", "intersect", "except", "having", "window", "for",
            "returning", "set", "values", "as", "lateral", "tablesample");

    /** Marker for an alias that names a derived table or function, or two different tables. */
    private static final TableName UNRESOLVABLE = new TableName(null, "");

    private ColumnInference() {
    }

    public static InferredStatement infer(String normalizedSql) {
        List<SqlToken> tokens = SqlLexer.tokenize(normalizedSql);
        List<String> notes = new ArrayList<>();
        Set<Integer> escapeLiterals = new HashSet<>();
        for (int i = 0; i + 1 < tokens.size(); i++) {
            if (tokens.get(i).isKeyword("escape") && tokens.get(i + 1).kind() == SqlToken.Kind.PLACEHOLDER) {
                escapeLiterals.add(i + 1);
            }
        }
        StringBuilder executable = new StringBuilder(normalizedSql);
        boolean locks = false;
        for (int i = tokens.size() - 1; i >= 0; i--) {
            int lockEnd = lockClauseEnd(tokens, i);
            if (escapeLiterals.contains(i)) {
                executable.replace(tokens.get(i).start(), tokens.get(i).end(), "'\\'");
            } else if (lockEnd > i) {
                executable.delete(tokens.get(i).start(), tokens.get(lockEnd - 1).end());
                locks = true;
            }
        }
        if (locks) {
            notes.add("row lock left out (SELECT ... FOR UPDATE or SHARE): the replay only reads, so the time of the"
                    + " lock is not measured");
        }
        if (!escapeLiterals.isEmpty()) {
            notes.add("masked ESCAPE literal restored as '\\' (" + escapeLiterals.size() + "x); synthesized LIKE "
                    + "patterns are escaped with a backslash");
        }

        Scope scope = Scope.of(tokens);
        Map<Integer, ParameterBinding> byToken = new HashMap<>();
        List<ParameterBinding> bindings = new ArrayList<>();
        int index = 0;
        for (int p = 0; p < tokens.size(); p++) {
            if (tokens.get(p).kind() != SqlToken.Kind.PLACEHOLDER || escapeLiterals.contains(p)) {
                continue;
            }
            index++;
            ParameterBinding binding;
            try {
                binding = bind(tokens, p, index, scope, byToken);
            } catch (Unresolvable e) {
                binding = new ParameterBinding.Unresolved(index, e.getMessage() + " near '" + snippet(normalizedSql, tokens, p) + "'");
            }
            byToken.put(p, binding);
            bindings.add(binding);
        }
        return new InferredStatement(locks ? executable.toString().strip() : executable.toString(), bindings,
                notes);
    }

    /** Whether the statement locks the rows it reads, so that a read-only transaction refuses it. */
    public static boolean locksRows(String sql) {
        List<SqlToken> tokens = SqlLexer.tokenize(sql);
        return IntStream.range(0, tokens.size()).anyMatch(i -> lockClauseEnd(tokens, i) > i);
    }

    /**
     * Index after the lock clause that starts at token {@code i}, or {@code i} if none does: {@code FOR} with
     * {@code UPDATE}, {@code NO KEY UPDATE}, {@code SHARE} or {@code KEY SHARE}, then optionally {@code OF} names and
     * {@code NOWAIT} or {@code SKIP LOCKED}.
     */
    private static int lockClauseEnd(List<SqlToken> t, int i) {
        if (!keywords(t, i, "for")) {
            return i;
        }
        int end;
        if (keywords(t, i + 1, "update") || keywords(t, i + 1, "share")) {
            end = i + 2;
        } else if (keywords(t, i + 1, "key", "share")) {
            end = i + 3;
        } else if (keywords(t, i + 1, "no", "key", "update")) {
            end = i + 4;
        } else {
            return i;
        }
        if (keywords(t, end, "of")) {
            end++;
            while (at(t, end) != null && at(t, end).isName() && !keywords(t, end, "nowait")
                    && !keywords(t, end, "skip", "locked")) {
                end++;
                while (at(t, end) != null && (at(t, end).is(",") || at(t, end).is("."))) {
                    end += 2;
                }
            }
        }
        return keywords(t, end, "nowait") ? end + 1 : keywords(t, end, "skip", "locked") ? end + 2 : end;
    }

    private static boolean keywords(List<SqlToken> t, int from, String... words) {
        return IntStream.range(0, words.length)
                .allMatch(k -> at(t, from + k) != null && at(t, from + k).isKeyword(words[k]));
    }

    /** Names of the tables in {@code FROM} and {@code JOIN} clauses (case-folded like PostgreSQL, without schema). */
    public static Set<String> tables(String sql) {
        Set<String> names = new HashSet<>();
        for (TableName table : Scope.of(SqlLexer.tokenize(sql)).tables) {
            names.add(table.table());
        }
        return names;
    }

    private static ParameterBinding bind(List<SqlToken> t, int p, int index, Scope scope,
                                         Map<Integer, ParameterBinding> previous) throws Unresolvable {
        SqlToken after = at(t, p + 1);
        if (after != null && (after.is("::") || after.is("||")
                || (after.kind() == SqlToken.Kind.PUNCTUATION && "+-*/%^".contains(after.text())))) {
            throw new Unresolvable("placeholder is part of an expression");
        }
        SqlToken prev = at(t, p - 1);
        if (prev == null) {
            throw new Unresolvable("placeholder at statement start");
        }
        if (prev.kind() == SqlToken.Kind.OPERATOR && COMPARISONS.contains(prev.text())) {
            ColumnRef col = scope.resolve(nameEndingAt(t, p - 2));
            return new ParameterBinding.Column(index, col, operatorOf(prev.text()), 0);
        }
        if (prev.isKeyword("like") || prev.isKeyword("ilike")) {
            int end = p - 2;
            if (at(t, end) != null && at(t, end).isKeyword("not")) {
                end--;
            }
            return new ParameterBinding.Column(index, scope.resolve(nameEndingAt(t, end)), ParameterBinding.Operator.LIKE, 0);
        }
        if (prev.isKeyword("between")) {
            int end = p - 2;
            if (at(t, end) != null && at(t, end).isKeyword("not")) {
                end--;
            }
            return new ParameterBinding.Column(index, scope.resolve(nameEndingAt(t, end)), ParameterBinding.Operator.BETWEEN, 0);
        }
        if (prev.isKeyword("and") && isPlaceholder(t, p - 2) && at(t, p - 3) != null && at(t, p - 3).isKeyword("between")) {
            if (previous.get(p - 2) instanceof ParameterBinding.Column low) {
                return new ParameterBinding.Column(index, low.column(), ParameterBinding.Operator.BETWEEN, 1);
            }
            throw new Unresolvable("lower BETWEEN bound unresolved");
        }
        SqlToken next = at(t, p + 1);
        if (next != null && next.kind() == SqlToken.Kind.OPERATOR && COMPARISONS.contains(next.text())
                && (prev.is("(") || PREDICATE_STARTS.contains(prev.text().toLowerCase()))) {
            return new ParameterBinding.Column(index, scope.resolve(nameStartingAt(t, p + 2)), operatorOf(next.text()), 0);
        }
        if (prev.is("(") && at(t, p - 2) != null && at(t, p - 2).isKeyword("any") && next != null && next.is(")")) {
            SqlToken op = at(t, p - 3);
            if (op == null || op.kind() != SqlToken.Kind.OPERATOR || !"=".equals(op.text())) {
                throw new Unresolvable("ANY (?) without '=' before it");
            }
            return new ParameterBinding.Column(index, scope.resolve(nameEndingAt(t, p - 4)), ParameterBinding.Operator.ANY, 0);
        }
        if (prev.is("(") || prev.is(",")) {
            return inList(t, p, index, scope);
        }
        if (prev.isKeyword("limit")) {
            return new ParameterBinding.Pagination(index, "LIMIT");
        }
        if (prev.isKeyword("offset")) {
            return new ParameterBinding.Pagination(index, "OFFSET");
        }
        if ((prev.isKeyword("first") || prev.isKeyword("next")) && at(t, p - 2) != null && at(t, p - 2).isKeyword("fetch")) {
            return new ParameterBinding.Pagination(index, "FETCH FIRST");
        }
        throw new Unresolvable("unsupported placeholder context");
    }

    private static ParameterBinding inList(List<SqlToken> t, int p, int index, Scope scope) throws Unresolvable {
        int first = p;
        while (at(t, first - 1) != null && at(t, first - 1).is(",") && isPlaceholder(t, first - 2)) {
            first -= 2;
        }
        int last = p;
        while (at(t, last + 1) != null && at(t, last + 1).is(",") && isPlaceholder(t, last + 2)) {
            last += 2;
        }
        SqlToken open = at(t, first - 1);
        SqlToken in = at(t, first - 2);
        SqlToken close = at(t, last + 1);
        if (open == null || !open.is("(") || in == null || !in.isKeyword("in") || close == null || !close.is(")")) {
            throw new Unresolvable("placeholder in a list or function call that is not 'col IN (?, ...)'");
        }
        int end = first - 3;
        if (at(t, end) != null && at(t, end).isKeyword("not")) {
            end--;
        }
        return new ParameterBinding.Column(index, scope.resolve(nameEndingAt(t, end)), ParameterBinding.Operator.IN, (p - first) / 2);
    }

    private static ParameterBinding.Operator operatorOf(String op) {
        return "=".equals(op) ? ParameterBinding.Operator.EQUALS : ParameterBinding.Operator.COMPARISON;
    }

    /** Qualified name {@code a.b.c} whose last part is token {@code end}; must be a plain column operand. */
    private static List<SqlToken> nameEndingAt(List<SqlToken> t, int end) throws Unresolvable {
        SqlToken last = at(t, end);
        if (last == null || !last.isName()) {
            throw new Unresolvable("operand is not a plain column");
        }
        int start = end;
        while (at(t, start - 1) != null && at(t, start - 1).is(".") && at(t, start - 2) != null && at(t, start - 2).isName()) {
            start -= 2;
        }
        SqlToken before = at(t, start - 1);
        if (before != null && !before.is("(") && !before.is(",")
                && !(before.kind() == SqlToken.Kind.IDENTIFIER && PREDICATE_STARTS.contains(before.text().toLowerCase()))) {
            throw new Unresolvable("column is part of an expression");
        }
        return parts(t, start, end);
    }

    /** Qualified name starting at token {@code start}; must not continue as a call, cast or expression. */
    private static List<SqlToken> nameStartingAt(List<SqlToken> t, int start) throws Unresolvable {
        if (at(t, start) == null || !at(t, start).isName()) {
            throw new Unresolvable("operand is not a plain column");
        }
        int end = start;
        while (at(t, end + 1) != null && at(t, end + 1).is(".") && at(t, end + 2) != null && at(t, end + 2).isName()) {
            end += 2;
        }
        SqlToken after = at(t, end + 1);
        if (after != null && (after.is("(") || after.is("::") || after.is(".") || after.is("||")
                || (after.kind() == SqlToken.Kind.PUNCTUATION && "+-*/%".contains(after.text())))) {
            throw new Unresolvable("column is part of an expression");
        }
        return parts(t, start, end);
    }

    private static List<SqlToken> parts(List<SqlToken> t, int start, int end) {
        List<SqlToken> parts = new ArrayList<>();
        for (int i = start; i <= end; i += 2) {
            parts.add(t.get(i));
        }
        return parts;
    }

    private static boolean isPlaceholder(List<SqlToken> t, int i) {
        return at(t, i) != null && at(t, i).kind() == SqlToken.Kind.PLACEHOLDER;
    }

    private static SqlToken at(List<SqlToken> t, int i) {
        return i >= 0 && i < t.size() ? t.get(i) : null;
    }

    private static String snippet(String sql, List<SqlToken> t, int p) {
        int from = t.get(Math.max(0, p - 8)).start();
        int to = t.get(Math.min(t.size() - 1, p + 1)).end();
        return sql.substring(from, to);
    }

    private record TableName(String schema, String table) {
    }

    /** Aliases and table names of the whole statement (nested scopes are flattened; conflicts are unresolvable). */
    private static final class Scope {
        private final Map<String, TableName> names = new HashMap<>();
        private final Set<TableName> tables = new HashSet<>();
        private boolean derived;

        static Scope of(List<SqlToken> t) {
            Scope scope = new Scope();
            for (int i = 0; i < t.size(); i++) {
                boolean from = t.get(i).isKeyword("from");
                if (!from && !t.get(i).isKeyword("join")) {
                    continue;
                }
                int j = i + 1;
                while (j < t.size()) {
                    if (t.get(j).isKeyword("lateral")) {
                        j++;
                    }
                    if (j >= t.size()) {
                        break;
                    }
                    if (t.get(j).is("(")) {
                        j = skipParens(t, j);
                        scope.derived = true;
                        j = scope.alias(t, j, UNRESOLVABLE);
                    } else if (t.get(j).isName() && !RESERVED_AFTER_TABLE.contains(t.get(j).text().toLowerCase())) {
                        int end = j;
                        while (end + 2 < t.size() && t.get(end + 1).is(".") && t.get(end + 2).isName()) {
                            end += 2;
                        }
                        if (end + 1 < t.size() && t.get(end + 1).is("(")) {
                            j = skipParens(t, end + 1);
                            scope.derived = true;
                            j = scope.alias(t, j, UNRESOLVABLE);
                        } else {
                            List<SqlToken> p = parts(t, j, end);
                            TableName table = p.size() == 1
                                    ? new TableName(null, p.get(0).name())
                                    : new TableName(p.get(p.size() - 2).name(), p.get(p.size() - 1).name());
                            scope.tables.add(table);
                            scope.register(table.table(), table);
                            j = scope.alias(t, end + 1, table);
                        }
                    } else {
                        break;
                    }
                    if (from && j < t.size() && t.get(j).is(",")) {
                        j++;
                    } else {
                        break;
                    }
                }
            }
            return scope;
        }

        /** Reads an optional {@code [AS] alias} at {@code j}; returns the index after it. */
        private int alias(List<SqlToken> t, int j, TableName table) {
            if (j < t.size() && t.get(j).isKeyword("as")) {
                j++;
            }
            if (j < t.size() && t.get(j).isName() && !RESERVED_AFTER_TABLE.contains(t.get(j).text().toLowerCase())) {
                register(t.get(j).name(), table);
                return j + 1;
            }
            return j;
        }

        private void register(String name, TableName table) {
            names.merge(name, table, (a, b) -> a.equals(b) ? a : UNRESOLVABLE);
        }

        ColumnRef resolve(List<SqlToken> parts) throws Unresolvable {
            String column = parts.get(parts.size() - 1).name();
            if (parts.size() == 1) {
                if (tables.size() != 1 || derived) {
                    throw new Unresolvable("unqualified column '" + column + "' with several or derived tables");
                }
                TableName only = tables.iterator().next();
                return new ColumnRef(only.schema(), only.table(), column);
            }
            if (parts.size() == 3) {
                return new ColumnRef(parts.get(0).name(), parts.get(1).name(), column);
            }
            if (parts.size() != 2) {
                throw new Unresolvable("column name with more than three parts");
            }
            String qualifier = parts.get(0).name();
            TableName table = names.get(qualifier);
            if (table == null) {
                throw new Unresolvable("unknown table or alias '" + qualifier + "'");
            }
            if (table == UNRESOLVABLE) {
                throw new Unresolvable("alias '" + qualifier + "' names a derived table or two different tables");
            }
            return new ColumnRef(table.schema(), table.table(), column);
        }

        private static int skipParens(List<SqlToken> t, int open) {
            int depth = 0;
            for (int i = open; i < t.size(); i++) {
                if (t.get(i).is("(")) {
                    depth++;
                } else if (t.get(i).is(")") && --depth == 0) {
                    return i + 1;
                }
            }
            return t.size();
        }
    }

    private static final class Unresolvable extends Exception {
        Unresolvable(String reason) {
            super(reason, null, false, false);
        }
    }
}
