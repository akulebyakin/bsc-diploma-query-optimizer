package io.github.akulebyakin.qopt.compare;

import java.util.List;

/** The comparison document is not valid; nothing was started. */
public final class InvalidComparisonException extends Exception {

    private static final long serialVersionUID = 1L;

    private final transient List<String> problems;

    InvalidComparisonException(List<String> problems) {
        super(String.join("; ", problems));
        this.problems = List.copyOf(problems);
    }

    public List<String> problems() {
        return problems;
    }
}
