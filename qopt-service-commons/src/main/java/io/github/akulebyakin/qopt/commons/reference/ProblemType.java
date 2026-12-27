package io.github.akulebyakin.qopt.commons.reference;

/**
 * Kind of a detected problem (US2.1, US2.2; the checks of ADR 0050 and the mapping checks of ADR 0064, {@code docs/checks/README.md}). Codes of the
 * reference table {@code problem_type}; ReferenceDataIT checks that both sets are equal.
 */
public enum ProblemType {
    N_PLUS_ONE, FULL_SCAN, REPEATED_QUERY, CHATTY_REQUEST, WRITE_ONE_BY_ONE, SEQUENCE_PER_ROW, PAGE_COUNT_SCAN,
    UNBOUNDED_RESULT, DUPLICATE_INDEX, EAGER_FETCH, IN_MEMORY_PAGINATION, OPEN_SESSION_IN_VIEW, HELD_CONNECTION,
    ROWS_READ_AGAIN, FK_WITHOUT_INDEX
}
