package io.github.akulebyakin.qopt.collector;

import io.github.akulebyakin.qopt.protocol.CodeLocation;
import io.github.akulebyakin.qopt.protocol.ParamShape;
import io.github.akulebyakin.qopt.protocol.StatementEvent;
import java.util.List;
import java.util.function.Consumer;
import net.ttddyy.dsproxy.ExecutionInfo;
import net.ttddyy.dsproxy.QueryInfo;
import net.ttddyy.dsproxy.listener.QueryExecutionListener;
import net.ttddyy.dsproxy.proxy.ParameterSetOperation;

/**
 * datasource-proxy listener that turns every executed statement into a {@link StatementEvent}.
 *
 * <p>Runs on the application thread inside the JDBC call, so both methods catch everything (NFR6). Bind values are
 * read only through {@link ParamShapes}; the event holds the normalized SQL and the shapes, never a value.
 * A JDBC batch of a {@code PreparedStatement} becomes one event with {@code batchSize} = number of parameter sets and
 * the shapes of the first set. A {@code Statement} batch with several SQL strings becomes one event per string; the
 * measured time is split evenly between them.
 */
final class StatementListener implements QueryExecutionListener {

    private static final String START_NANOS = "qopt.startNanos";
    private static final String START_MILLIS = "qopt.startMillis";

    private final CodeLocator locator;
    private final Consumer<StatementEvent> sink;

    StatementListener(CodeLocator locator, Consumer<StatementEvent> sink) {
        this.locator = locator;
        this.sink = sink;
    }

    @Override
    public void beforeQuery(ExecutionInfo execInfo, List<QueryInfo> queryInfoList) {
        try {
            execInfo.addCustomValue(START_MILLIS, System.currentTimeMillis());
            execInfo.addCustomValue(START_NANOS, System.nanoTime());
        } catch (VirtualMachineError e) {
            throw e;
        } catch (Throwable t) {
            CollectorDiagnostics.internalError(t);
        }
    }

    @Override
    public void afterQuery(ExecutionInfo execInfo, List<QueryInfo> queryInfoList) {
        try {
            long endNanos = System.nanoTime();
            RequestContext.Info request = RequestContext.current();
            if (request != null && !request.sampled) {
                return;
            }
            if (queryInfoList == null || queryInfoList.isEmpty()) {
                return;
            }
            Long startNanos = execInfo.getCustomValue(START_NANOS, Long.class);
            Long startMillis = execInfo.getCustomValue(START_MILLIS, Long.class);
            long duration = startNanos != null
                    ? Math.max(0, endNanos - startNanos)
                    : Math.max(0, execInfo.getElapsedTime()) * 1_000_000L;
            long startedAt = startMillis != null ? startMillis : System.currentTimeMillis() - duration / 1_000_000L;
            long share = duration / queryInfoList.size();
            if (request != null) {
                request.addDatabaseTime(duration, queryInfoList.size());
            }
            CodeLocation location = locator.locate();
            String requestId = request == null ? null : request.requestId;
            String endpoint = request == null ? null : request.endpoint;
            for (QueryInfo query : queryInfoList) {
                List<List<ParameterSetOperation>> sets = query.getParametersList();
                List<ParamShape> params = sets == null || sets.isEmpty() ? List.of() : ParamShapes.of(sets.get(0));
                int batchSize = execInfo.isBatch() && sets != null && sets.size() > 1 ? sets.size() : 1;
                String sql = SqlNormalizer.normalize(query.getQuery() == null ? "" : query.getQuery());
                sink.accept(new StatementEvent(requestId, endpoint, startedAt, share, sql, params, location,
                        batchSize, execInfo.isSuccess()));
            }
        } catch (VirtualMachineError e) {
            throw e;
        } catch (Throwable t) {
            CollectorDiagnostics.internalError(t);
        }
    }
}
