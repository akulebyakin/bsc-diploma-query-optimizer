package io.github.akulebyakin.qopt.collector;

import java.sql.CallableStatement;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;
import net.ttddyy.dsproxy.ConnectionIdManager;
import net.ttddyy.dsproxy.ConnectionInfo;
import net.ttddyy.dsproxy.listener.MethodExecutionListener;
import net.ttddyy.dsproxy.proxy.ProxyConfig;
import net.ttddyy.dsproxy.proxy.Stopwatch;
import net.ttddyy.dsproxy.proxy.jdk.JdkJdbcProxyFactory;

/**
 * The proxies of datasource-proxy without costs that the collector does not need (ADR 0094): reflection for prepared
 * statements and for every row and column, a clock read twice for every JDBC call, the method listener for calls that are not about a connection,
 * and a locked set of the open connections.
 */
final class LightProxyFactory extends JdkJdbcProxyFactory {

    private final StatementListener listener;
    private ProxyConfig statements;

    private LightProxyFactory(StatementListener listener) {
        this.listener = listener;
    }

    /** {@code base} with these proxies; {@code connections} hears about calls of data sources and connections only. */
    static ProxyConfig configure(ProxyConfig base, StatementListener listener, MethodExecutionListener connections) {
        LightProxyFactory factory = new LightProxyFactory(listener);
        factory.statements = ProxyConfig.Builder.from(base).jdbcProxyFactory(factory)
                .stopwatchFactory(NoStopwatch::new).connectionIdManager(new ConnectionNumbers()).build();
        return ProxyConfig.Builder.from(factory.statements).methodListener(connections).build();
    }

    @Override
    public Statement createStatement(Statement statement, ConnectionInfo connectionInfo, Connection proxyConnection,
                                     ProxyConfig proxyConfig) {
        return super.createStatement(statement, connectionInfo, proxyConnection, statements);
    }

    @Override
    public PreparedStatement createPreparedStatement(PreparedStatement statement, String query,
                                                     ConnectionInfo connectionInfo, Connection proxyConnection,
                                                     ProxyConfig proxyConfig, boolean generateKey) {
        return new CollectedPreparedStatement(statement, query, connectionInfo.getConnectionId(), proxyConnection,
                statements, listener);
    }

    @Override
    public CallableStatement createCallableStatement(CallableStatement statement, String query,
                                                     ConnectionInfo connectionInfo, Connection proxyConnection,
                                                     ProxyConfig proxyConfig) {
        return super.createCallableStatement(statement, query, connectionInfo, proxyConnection, statements);
    }

    @Override
    public ResultSet createResultSet(ResultSet resultSet, ConnectionInfo connectionInfo, ProxyConfig proxyConfig) {
        return new CountedResultSet(resultSet, proxyConfig);
    }

    /** {@link StatementListener} and {@link ConnectionListener} read the clock themselves, only where it matters. */
    private static final class NoStopwatch implements Stopwatch {
        @Override
        public Stopwatch start() {
            return this;
        }

        @Override
        public long getElapsedTime() {
            return 0;
        }
    }

    /** Numbers the connections and keeps none of them. */
    private static final class ConnectionNumbers implements ConnectionIdManager {
        private final AtomicLong last = new AtomicLong();

        @Override
        public String getId(Connection connection) {
            return Long.toString(last.incrementAndGet());
        }

        @Override
        public void addClosedId(String closedId) {
            // not kept
        }

        @Override
        public Set<String> getOpenConnectionIds() {
            return Set.of();
        }
    }
}
