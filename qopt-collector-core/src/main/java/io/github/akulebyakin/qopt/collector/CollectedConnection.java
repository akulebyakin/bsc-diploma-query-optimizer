package io.github.akulebyakin.qopt.collector;

import java.sql.Array;
import java.sql.Blob;
import java.sql.CallableStatement;
import java.sql.Clob;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.NClob;
import java.sql.PreparedStatement;
import java.sql.SQLClientInfoException;
import java.sql.SQLException;
import java.sql.SQLWarning;
import java.sql.SQLXML;
import java.sql.Savepoint;
import java.sql.ShardingKey;
import java.sql.Statement;
import java.sql.Struct;
import java.util.Map;
import java.util.Properties;
import java.util.concurrent.Executor;
import java.util.function.Consumer;
import net.ttddyy.dsproxy.ConnectionInfo;
import net.ttddyy.dsproxy.proxy.ProxyConfig;
import net.ttddyy.dsproxy.proxy.ProxyJdbcObject;

/**
 * Passes every call on to the {@link Connection} of the pool, wraps the statements it creates, and tells the current
 * request or run when the connection is taken, given back, committed or rolled back (ADR 0087). Written out instead of
 * the reflection proxy of datasource-proxy, because every request goes through it several times (ADR 0094). The methods
 * after {@link #getProxyConfig} only delegate.
 */
final class CollectedConnection implements Connection, ProxyJdbcObject {

    private final Connection target;
    private final String connectionId;
    private final ProxyConfig proxyConfig;
    private final StatementListener listener;

    /** @param connectionId unique in the application */
    CollectedConnection(Connection target, String connectionId, ProxyConfig proxyConfig, StatementListener listener) {
        this.target = target;
        this.connectionId = connectionId;
        this.proxyConfig = proxyConfig;
        this.listener = listener;
        tell(connections -> connections.opened(connectionId, manualCommit(target)));
    }

    private static boolean manualCommit(Connection connection) {
        try {
            return !connection.getAutoCommit();
        } catch (SQLException e) {
            return false;
        }
    }

    private static RequestContext.Info sampledRun() {
        RequestContext.Info run = RequestContext.current();
        return run != null && run.sampled ? run : null;
    }

    /** Runs on the application thread inside the JDBC call, so it catches everything (NFR6). */
    private static void tell(Consumer<HeldConnections> event) {
        try {
            RequestContext.Info run = sampledRun();
            if (run != null) {
                event.accept(run.connections);
            }
        } catch (VirtualMachineError e) {
            throw e;
        } catch (Throwable t) {
            CollectorDiagnostics.internalError(t);
        }
    }

    private static void worked(long startNanos) {
        tell(connections -> connections.worked(System.nanoTime() - startNanos));
    }

    private void ended(long startNanos) {
        tell(connections -> connections.ended(connectionId, System.nanoTime() - startNanos));
    }

    private void givenBack() {
        tell(connections -> connections.closed(connectionId));
    }

    private PreparedStatement collected(PreparedStatement statement, String query) {
        return new CollectedPreparedStatement(statement, query, connectionId, this, proxyConfig, listener);
    }

    /** Rare in applications, so these stay with datasource-proxy. */
    private Statement collected(Statement statement) {
        return proxyConfig.getJdbcProxyFactory().createStatement(statement, info(), this, proxyConfig);
    }

    private CallableStatement collected(CallableStatement statement, String query) {
        return proxyConfig.getJdbcProxyFactory().createCallableStatement(statement, query, info(), this, proxyConfig);
    }

    private ConnectionInfo info() {
        ConnectionInfo info = new ConnectionInfo();
        info.setConnectionId(connectionId);
        info.setDataSourceName(proxyConfig.getDataSourceName());
        return info;
    }

    @Override
    public void commit() throws SQLException {
        long start = System.nanoTime();
        try {
            target.commit();
        } finally {
            ended(start);
        }
    }

    @Override
    public void rollback() throws SQLException {
        long start = System.nanoTime();
        try {
            target.rollback();
        } finally {
            ended(start);
        }
    }

    @Override
    public void rollback(Savepoint savepoint) throws SQLException {
        long start = System.nanoTime();
        try {
            target.rollback(savepoint);
        } finally {
            worked(start);
        }
    }

    @Override
    public void close() throws SQLException {
        try {
            target.close();
        } finally {
            givenBack();
        }
    }

    @Override
    public void abort(Executor executor) throws SQLException {
        try {
            target.abort(executor);
        } finally {
            givenBack();
        }
    }

    @Override
    public Statement createStatement() throws SQLException {
        return collected(target.createStatement());
    }

    @Override
    public Statement createStatement(int type, int concurrency) throws SQLException {
        return collected(target.createStatement(type, concurrency));
    }

    @Override
    public Statement createStatement(int type, int concurrency, int holdability) throws SQLException {
        return collected(target.createStatement(type, concurrency, holdability));
    }

    @Override
    public PreparedStatement prepareStatement(String sql) throws SQLException {
        return collected(target.prepareStatement(sql), sql);
    }

    @Override
    public PreparedStatement prepareStatement(String sql, int type, int concurrency) throws SQLException {
        return collected(target.prepareStatement(sql, type, concurrency), sql);
    }

    @Override
    public PreparedStatement prepareStatement(String sql, int type, int concurrency, int holdability) throws SQLException {
        return collected(target.prepareStatement(sql, type, concurrency, holdability), sql);
    }

    @Override
    public PreparedStatement prepareStatement(String sql, int generatedKeys) throws SQLException {
        return collected(target.prepareStatement(sql, generatedKeys), sql);
    }

    @Override
    public PreparedStatement prepareStatement(String sql, int[] columnIndexes) throws SQLException {
        return collected(target.prepareStatement(sql, columnIndexes), sql);
    }

    @Override
    public PreparedStatement prepareStatement(String sql, String[] columnNames) throws SQLException {
        return collected(target.prepareStatement(sql, columnNames), sql);
    }

    @Override
    public CallableStatement prepareCall(String sql) throws SQLException {
        return collected(target.prepareCall(sql), sql);
    }

    @Override
    public CallableStatement prepareCall(String sql, int type, int concurrency) throws SQLException {
        return collected(target.prepareCall(sql, type, concurrency), sql);
    }

    @Override
    public CallableStatement prepareCall(String sql, int type, int concurrency, int holdability) throws SQLException {
        return collected(target.prepareCall(sql, type, concurrency, holdability), sql);
    }

    @Override
    public boolean isWrapperFor(Class<?> type) throws SQLException {
        return target.isWrapperFor(type);
    }

    @Override
    public <T> T unwrap(Class<T> type) throws SQLException {
        return target.unwrap(type);
    }

    @Override
    public boolean equals(Object other) {
        return target.equals(other instanceof ProxyJdbcObject proxy ? proxy.getTarget() : other);
    }

    @Override
    public int hashCode() {
        return target.hashCode();
    }

    @Override
    public String toString() {
        return target.getClass().getSimpleName() + " [" + target + "]";
    }

    @Override
    public Object getTarget() {
        return target;
    }

    @Override
    public ProxyConfig getProxyConfig() {
        return proxyConfig;
    }

    @Override
    public void beginRequest() throws SQLException {
        target.beginRequest();
    }

    @Override
    public void clearWarnings() throws SQLException {
        target.clearWarnings();
    }

    @Override
    public Array createArrayOf(String value, Object[] second) throws SQLException {
        return target.createArrayOf(value, second);
    }

    @Override
    public Blob createBlob() throws SQLException {
        return target.createBlob();
    }

    @Override
    public Clob createClob() throws SQLException {
        return target.createClob();
    }

    @Override
    public NClob createNClob() throws SQLException {
        return target.createNClob();
    }

    @Override
    public SQLXML createSQLXML() throws SQLException {
        return target.createSQLXML();
    }

    @Override
    public Struct createStruct(String value, Object[] second) throws SQLException {
        return target.createStruct(value, second);
    }

    @Override
    public void endRequest() throws SQLException {
        target.endRequest();
    }

    @Override
    public boolean getAutoCommit() throws SQLException {
        return target.getAutoCommit();
    }

    @Override
    public String getCatalog() throws SQLException {
        return target.getCatalog();
    }

    @Override
    public String getClientInfo(String value) throws SQLException {
        return target.getClientInfo(value);
    }

    @Override
    public Properties getClientInfo() throws SQLException {
        return target.getClientInfo();
    }

    @Override
    public int getHoldability() throws SQLException {
        return target.getHoldability();
    }

    @Override
    public DatabaseMetaData getMetaData() throws SQLException {
        return target.getMetaData();
    }

    @Override
    public int getNetworkTimeout() throws SQLException {
        return target.getNetworkTimeout();
    }

    @Override
    public String getSchema() throws SQLException {
        return target.getSchema();
    }

    @Override
    public int getTransactionIsolation() throws SQLException {
        return target.getTransactionIsolation();
    }

    @Override
    public Map<String, Class<?>> getTypeMap() throws SQLException {
        return target.getTypeMap();
    }

    @Override
    public SQLWarning getWarnings() throws SQLException {
        return target.getWarnings();
    }

    @Override
    public boolean isClosed() throws SQLException {
        return target.isClosed();
    }

    @Override
    public boolean isReadOnly() throws SQLException {
        return target.isReadOnly();
    }

    @Override
    public boolean isValid(int value) throws SQLException {
        return target.isValid(value);
    }

    @Override
    public String nativeSQL(String value) throws SQLException {
        return target.nativeSQL(value);
    }

    @Override
    public void releaseSavepoint(Savepoint value) throws SQLException {
        target.releaseSavepoint(value);
    }

    @Override
    public void setAutoCommit(boolean value) throws SQLException {
        target.setAutoCommit(value);
        tell(connections -> connections.autoCommit(connectionId, value));
    }

    @Override
    public void setCatalog(String value) throws SQLException {
        target.setCatalog(value);
    }

    @Override
    public void setClientInfo(String value, String second) throws SQLClientInfoException {
        target.setClientInfo(value, second);
    }

    @Override
    public void setClientInfo(Properties value) throws SQLClientInfoException {
        target.setClientInfo(value);
    }

    @Override
    public void setHoldability(int value) throws SQLException {
        target.setHoldability(value);
    }

    @Override
    public void setNetworkTimeout(Executor value, int second) throws SQLException {
        target.setNetworkTimeout(value, second);
    }

    @Override
    public void setReadOnly(boolean value) throws SQLException {
        target.setReadOnly(value);
    }

    @Override
    public Savepoint setSavepoint() throws SQLException {
        return target.setSavepoint();
    }

    @Override
    public Savepoint setSavepoint(String value) throws SQLException {
        return target.setSavepoint(value);
    }

    @Override
    public void setSchema(String value) throws SQLException {
        target.setSchema(value);
    }

    @Override
    public void setShardingKey(ShardingKey value) throws SQLException {
        target.setShardingKey(value);
    }

    @Override
    public void setShardingKey(ShardingKey value, ShardingKey second) throws SQLException {
        target.setShardingKey(value, second);
    }

    @Override
    public boolean setShardingKeyIfValid(ShardingKey value, int second) throws SQLException {
        return target.setShardingKeyIfValid(value, second);
    }

    @Override
    public boolean setShardingKeyIfValid(ShardingKey value, ShardingKey second, int third) throws SQLException {
        return target.setShardingKeyIfValid(value, second, third);
    }

    @Override
    public void setTransactionIsolation(int value) throws SQLException {
        target.setTransactionIsolation(value);
    }

    @Override
    public void setTypeMap(Map<String, Class<?>> value) throws SQLException {
        target.setTypeMap(value);
    }
}
