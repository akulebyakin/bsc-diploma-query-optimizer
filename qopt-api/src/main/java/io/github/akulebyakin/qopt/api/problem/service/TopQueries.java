package io.github.akulebyakin.qopt.api.problem.service;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import io.github.akulebyakin.qopt.api.problem.persistence.ProblemFactRow;
import io.github.akulebyakin.qopt.api.problem.persistence.TopStatementRow;

/**
 * Reads the {@code top_1}..{@code top_5} facts of a CHATTY_REQUEST finding, which the worker writes as
 * {@code "21.0 per request: select ..."} (ChattyRequestCheck), and matches them with the findings of those queries
 * (ADR 0081).
 */
final class TopQueries {

    private static final Pattern NAME = Pattern.compile("top_\\d+");
    private static final Pattern VALUE = Pattern.compile("(\\d+(?:\\.\\d+)?) per request: (.+)", Pattern.DOTALL);

    private TopQueries() {
    }

    /** One fact: average executions per request and the shortened SQL. */
    record Top(double perRequest, String text) {
    }

    /** The top facts in display order; a value in another form is left out. */
    static List<Top> parse(List<ProblemFactRow> facts) {
        List<Top> tops = new ArrayList<>();
        for (ProblemFactRow fact : facts) {
            if (NAME.matcher(fact.name()).matches() && fact.value() != null) {
                Matcher value = VALUE.matcher(fact.value());
                if (value.matches()) {
                    tops.add(new Top(Double.parseDouble(value.group(1)), value.group(2)));
                }
            }
        }
        return tops;
    }

    /** The rows of the one query behind {@code text}; empty when the cut text fits several queries of the endpoint. */
    static List<TopStatementRow> matches(String text, List<TopStatementRow> statements) {
        List<TopStatementRow> matches = statements.stream().filter(s -> s.text().equals(text)).toList();
        return matches.stream().map(TopStatementRow::fingerprintId).distinct().count() == 1 ? matches : List.of();
    }
}
