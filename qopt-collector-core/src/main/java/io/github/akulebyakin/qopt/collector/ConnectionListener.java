package io.github.akulebyakin.qopt.collector;

import java.sql.Connection;
import javax.sql.DataSource;
import net.ttddyy.dsproxy.listener.MethodExecutionContext;
import net.ttddyy.dsproxy.listener.MethodExecutionListener;

/**
 * Tells the current request or run when it gets a connection, gives it back, commits or rolls back (ADR 0087). Runs on
 * the application thread inside the JDBC call, so it catches everything (NFR6).
 */
final class ConnectionListener implements MethodExecutionListener {

    private static final String START_NANOS = "qopt.startNanos";

    @Override
    public void beforeMethod(MethodExecutionContext context) {
        if (context.getTarget() instanceof Connection && endsTransaction(context.getMethod().getName())) {
            context.addCustomValue(START_NANOS, System.nanoTime());
        }
    }

    @Override
    public void afterMethod(MethodExecutionContext context) {
        try {
            boolean source = context.getTarget() instanceof DataSource;
            if (!source && !(context.getTarget() instanceof Connection)) {
                return;
            }
            RequestContext.Info run = RequestContext.current();
            if (run == null || !run.sampled || context.getConnectionInfo() == null) {
                return;
            }
            String method = context.getMethod().getName();
            // connection ids are counted per data source
            String id = System.identityHashCode(context.getProxyConfig()) + "-"
                    + context.getConnectionInfo().getConnectionId();
            if (source) {
                if ("getConnection".equals(method) && context.getThrown() == null) {
                    run.connections.opened(id);
                }
            } else if ("close".equals(method) || "abort".equals(method)) {
                run.connections.closed(id);
            } else if (endsTransaction(method)) {
                Long start = context.getCustomValue(START_NANOS, Long.class);
                if (start != null) {
                    run.connections.worked(System.nanoTime() - start);
                }
            }
        } catch (VirtualMachineError e) {
            throw e;
        } catch (Throwable t) {
            CollectorDiagnostics.internalError(t);
        }
    }

    private static boolean endsTransaction(String method) {
        return "commit".equals(method) || "rollback".equals(method);
    }
}
