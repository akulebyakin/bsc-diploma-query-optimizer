package io.github.akulebyakin.qopt.api.testsupport;

import static org.assertj.core.api.Assertions.assertThat;

import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.RequestBuilder;
import org.springframework.test.web.servlet.ResultActions;

/**
 * Statement-count assertion for endpoint tests (ADR 0016, implementation plan B6): runs one request and fails when it
 * sent more JDBC statements than allowed. Lists check the same maximum for 1 and for 50 rows, which catches N+1.
 */
public final class StatementCounts {

    private StatementCounts() {
    }

    /** Runs the request and asserts at most {@code max} statement executions; returns the result for more checks. */
    public static ResultActions assertStatementCount(MockMvc mvc, StatementCounter counter, RequestBuilder request,
            int max) throws Exception {
        counter.reset();
        ResultActions result = mvc.perform(request);
        assertThat(counter.count()).as("JDBC statements of the request").isLessThanOrEqualTo(max);
        return result;
    }
}
