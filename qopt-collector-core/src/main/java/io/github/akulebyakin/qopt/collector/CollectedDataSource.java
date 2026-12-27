package io.github.akulebyakin.qopt.collector;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.concurrent.atomic.AtomicLong;
import javax.sql.DataSource;
import net.ttddyy.dsproxy.proxy.ProxyConfig;
import net.ttddyy.dsproxy.support.ProxyDataSource;

/**
 * The collecting proxy of one data source. A request or run that is not sampled gets the connection of the application
 * without a proxy, so it costs nothing (ADR 0094).
 */
final class CollectedDataSource extends ProxyDataSource {

    /** Numbers the connections of all data sources, so that two of them never share a number. */
    private static final AtomicLong CONNECTIONS = new AtomicLong();

    private final StatementListener listener;

    CollectedDataSource(DataSource dataSource, ProxyConfig proxyConfig, StatementListener listener) {
        super(dataSource);
        this.listener = listener;
        setProxyConfig(proxyConfig);
    }

    @Override
    public Connection getConnection() throws SQLException {
        return collected(getDataSource().getConnection());
    }

    @Override
    public Connection getConnection(String username, String password) throws SQLException {
        return collected(getDataSource().getConnection(username, password));
    }

    private Connection collected(Connection connection) {
        RequestContext.Info run = RequestContext.current();
        return connection == null || run != null && !run.sampled ? connection
                : new CollectedConnection(connection, Long.toString(CONNECTIONS.incrementAndGet()), getProxyConfig(),
                        listener);
    }
}
