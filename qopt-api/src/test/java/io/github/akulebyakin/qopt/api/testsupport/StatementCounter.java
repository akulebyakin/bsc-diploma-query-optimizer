package io.github.akulebyakin.qopt.api.testsupport;

import java.util.List;
import java.util.concurrent.atomic.AtomicLong;

import net.ttddyy.dsproxy.ExecutionInfo;
import net.ttddyy.dsproxy.QueryInfo;
import net.ttddyy.dsproxy.listener.QueryExecutionListener;

/**
 * Counts the JDBC statement executions (round trips to the database) of the service's data source, through
 * datasource-proxy (ADR 0016: every endpoint has a statement-count test). A batch counts once. Not thread-bound: a
 * test resets it, runs one request and reads it.
 */
public class StatementCounter implements QueryExecutionListener {

    private final AtomicLong executions = new AtomicLong();

    @Override
    public void beforeQuery(ExecutionInfo execInfo, List<QueryInfo> queryInfoList) {
        // counted after the execution
    }

    @Override
    public void afterQuery(ExecutionInfo execInfo, List<QueryInfo> queryInfoList) {
        executions.incrementAndGet();
    }

    public void reset() {
        executions.set(0);
    }

    public long count() {
        return executions.get();
    }
}
