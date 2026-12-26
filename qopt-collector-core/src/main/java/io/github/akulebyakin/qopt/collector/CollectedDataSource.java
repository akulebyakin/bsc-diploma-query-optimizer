package io.github.akulebyakin.qopt.collector;

import java.sql.Connection;
import java.sql.SQLException;
import javax.sql.DataSource;
import net.ttddyy.dsproxy.support.ProxyDataSource;

/**
 * The collecting proxy of one data source. A request or run that is not sampled gets the connection of the application
 * without a proxy, so it costs nothing (ADR 0094).
 */
final class CollectedDataSource extends ProxyDataSource {

    CollectedDataSource(DataSource dataSource) {
        super(dataSource);
    }

    @Override
    public Connection getConnection() throws SQLException {
        return notSampled() ? getDataSource().getConnection() : super.getConnection();
    }

    @Override
    public Connection getConnection(String username, String password) throws SQLException {
        return notSampled() ? getDataSource().getConnection(username, password)
                : super.getConnection(username, password);
    }

    private static boolean notSampled() {
        RequestContext.Info run = RequestContext.current();
        return run != null && !run.sampled;
    }
}
