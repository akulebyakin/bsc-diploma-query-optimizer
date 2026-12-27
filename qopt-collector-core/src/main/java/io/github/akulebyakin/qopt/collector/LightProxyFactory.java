package io.github.akulebyakin.qopt.collector;

import java.sql.ResultSet;
import net.ttddyy.dsproxy.ConnectionInfo;
import net.ttddyy.dsproxy.proxy.ProxyConfig;
import net.ttddyy.dsproxy.proxy.Stopwatch;
import net.ttddyy.dsproxy.proxy.jdk.JdkJdbcProxyFactory;

/**
 * The proxies of datasource-proxy for {@code Statement} and {@code CallableStatement}, without costs that the collector
 * does not need (ADR 0094): reflection for every row and column, and a clock read twice for every JDBC call.
 * Connections and prepared statements have their own wrappers.
 */
final class LightProxyFactory extends JdkJdbcProxyFactory {

    private LightProxyFactory() {
    }

    /** {@code base} with these proxies. */
    static ProxyConfig configure(ProxyConfig base) {
        return ProxyConfig.Builder.from(base).jdbcProxyFactory(new LightProxyFactory())
                .stopwatchFactory(NoStopwatch::new).build();
    }

    @Override
    public ResultSet createResultSet(ResultSet resultSet, ConnectionInfo connectionInfo, ProxyConfig proxyConfig) {
        return new CountedResultSet(resultSet, proxyConfig);
    }

    /** {@link StatementListener} reads the clock itself. */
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
}
