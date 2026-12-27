package io.github.akulebyakin.qopt.collector;

import java.io.InputStream;
import java.io.Reader;
import java.math.BigDecimal;
import java.net.URL;
import java.sql.Array;
import java.sql.Blob;
import java.sql.Clob;
import java.sql.Connection;
import java.sql.Date;
import java.sql.NClob;
import java.sql.ParameterMetaData;
import java.sql.PreparedStatement;
import java.sql.Ref;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.RowId;
import java.sql.SQLException;
import java.sql.SQLType;
import java.sql.SQLWarning;
import java.sql.SQLXML;
import java.sql.Time;
import java.sql.Timestamp;
import java.util.Calendar;
import net.ttddyy.dsproxy.proxy.ProxyConfig;
import net.ttddyy.dsproxy.proxy.ProxyJdbcObject;

/**
 * Passes every call on to the {@link PreparedStatement} of the pool and tells {@link StatementListener} about every
 * execution. Written out instead of the reflection proxy of datasource-proxy, because nearly every statement of an
 * application goes through it (ADR 0094). The setters note what {@link ParamShapes} needs, every method below them only
 * delegates.
 */
@SuppressWarnings("deprecation")
final class CollectedPreparedStatement implements PreparedStatement, ProxyJdbcObject {

    /** Stands for a primitive value: only that it is there matters. */
    private static final Object PRESENT = new Object();

    private final PreparedStatement target;
    private final String query;
    private final String connectionId;
    private final Connection connection;
    private final ProxyConfig proxyConfig;
    private final StatementListener listener;
    private final BoundParameters parameters = new BoundParameters();

    CollectedPreparedStatement(PreparedStatement target, String query, String connectionId, Connection connection,
                               ProxyConfig proxyConfig, StatementListener listener) {
        this.target = target;
        this.query = query;
        this.connectionId = connectionId;
        this.connection = connection;
        this.proxyConfig = proxyConfig;
        this.listener = listener;
    }

    /** One call of the driver that executes SQL. */
    private final class Execution {
        private final long startMillis = System.currentTimeMillis();
        private final long startNanos = System.nanoTime();
        private boolean success;
        private ResultSet result;

        void ended(String sql, BoundParameters bound, int batchSize) {
            listener.executed(connectionId, sql, bound, batchSize, startMillis, startNanos, result, success);
        }
    }

    private ResultSet counted(ResultSet result) {
        return result != null && proxyConfig.isResultSetProxyEnabled() ? new CountedResultSet(result, proxyConfig)
                : result;
    }

    @Override
    public ResultSet executeQuery() throws SQLException {
        Execution run = new Execution();
        try {
            run.result = counted(target.executeQuery());
            run.success = true;
            return run.result;
        } finally {
            run.ended(query, parameters, 1);
        }
    }

    @Override
    public ResultSet executeQuery(String text) throws SQLException {
        Execution run = new Execution();
        try {
            run.result = counted(target.executeQuery(text));
            run.success = true;
            return run.result;
        } finally {
            run.ended(text, null, 1);
        }
    }

    @Override
    public int executeUpdate() throws SQLException {
        Execution run = new Execution();
        try {
            int result = target.executeUpdate();
            run.success = true;
            return result;
        } finally {
            run.ended(query, parameters, 1);
        }
    }

    @Override
    public int executeUpdate(String text) throws SQLException {
        Execution run = new Execution();
        try {
            int result = target.executeUpdate(text);
            run.success = true;
            return result;
        } finally {
            run.ended(text, null, 1);
        }
    }

    @Override
    public int executeUpdate(String text, int keys) throws SQLException {
        Execution run = new Execution();
        try {
            int result = target.executeUpdate(text, keys);
            run.success = true;
            return result;
        } finally {
            run.ended(text, null, 1);
        }
    }

    @Override
    public int executeUpdate(String text, int[] keys) throws SQLException {
        Execution run = new Execution();
        try {
            int result = target.executeUpdate(text, keys);
            run.success = true;
            return result;
        } finally {
            run.ended(text, null, 1);
        }
    }

    @Override
    public int executeUpdate(String text, String[] keys) throws SQLException {
        Execution run = new Execution();
        try {
            int result = target.executeUpdate(text, keys);
            run.success = true;
            return result;
        } finally {
            run.ended(text, null, 1);
        }
    }

    @Override
    public long executeLargeUpdate() throws SQLException {
        Execution run = new Execution();
        try {
            long result = target.executeLargeUpdate();
            run.success = true;
            return result;
        } finally {
            run.ended(query, parameters, 1);
        }
    }

    @Override
    public long executeLargeUpdate(String text) throws SQLException {
        Execution run = new Execution();
        try {
            long result = target.executeLargeUpdate(text);
            run.success = true;
            return result;
        } finally {
            run.ended(text, null, 1);
        }
    }

    @Override
    public long executeLargeUpdate(String text, int keys) throws SQLException {
        Execution run = new Execution();
        try {
            long result = target.executeLargeUpdate(text, keys);
            run.success = true;
            return result;
        } finally {
            run.ended(text, null, 1);
        }
    }

    @Override
    public long executeLargeUpdate(String text, int[] keys) throws SQLException {
        Execution run = new Execution();
        try {
            long result = target.executeLargeUpdate(text, keys);
            run.success = true;
            return result;
        } finally {
            run.ended(text, null, 1);
        }
    }

    @Override
    public long executeLargeUpdate(String text, String[] keys) throws SQLException {
        Execution run = new Execution();
        try {
            long result = target.executeLargeUpdate(text, keys);
            run.success = true;
            return result;
        } finally {
            run.ended(text, null, 1);
        }
    }

    @Override
    public boolean execute() throws SQLException {
        Execution run = new Execution();
        try {
            boolean result = target.execute();
            run.success = true;
            return result;
        } finally {
            run.ended(query, parameters, 1);
        }
    }

    @Override
    public boolean execute(String text) throws SQLException {
        Execution run = new Execution();
        try {
            boolean result = target.execute(text);
            run.success = true;
            return result;
        } finally {
            run.ended(text, null, 1);
        }
    }

    @Override
    public boolean execute(String text, int keys) throws SQLException {
        Execution run = new Execution();
        try {
            boolean result = target.execute(text, keys);
            run.success = true;
            return result;
        } finally {
            run.ended(text, null, 1);
        }
    }

    @Override
    public boolean execute(String text, int[] keys) throws SQLException {
        Execution run = new Execution();
        try {
            boolean result = target.execute(text, keys);
            run.success = true;
            return result;
        } finally {
            run.ended(text, null, 1);
        }
    }

    @Override
    public boolean execute(String text, String[] keys) throws SQLException {
        Execution run = new Execution();
        try {
            boolean result = target.execute(text, keys);
            run.success = true;
            return result;
        } finally {
            run.ended(text, null, 1);
        }
    }

    @Override
    public int[] executeBatch() throws SQLException {
        Execution run = new Execution();
        try {
            int[] result = target.executeBatch();
            run.success = true;
            return result;
        } finally {
            run.ended(query, parameters, parameters.endBatch());
        }
    }

    @Override
    public long[] executeLargeBatch() throws SQLException {
        Execution run = new Execution();
        try {
            long[] result = target.executeLargeBatch();
            run.success = true;
            return result;
        } finally {
            run.ended(query, parameters, parameters.endBatch());
        }
    }

    @Override
    public void addBatch() throws SQLException {
        parameters.addBatch();
        target.addBatch();
    }

    @Override
    public void clearBatch() throws SQLException {
        parameters.endBatch();
        target.clearBatch();
    }

    @Override
    public void clearParameters() throws SQLException {
        parameters.clear();
        target.clearParameters();
    }

    @Override
    public ResultSet getResultSet() throws SQLException {
        return counted(target.getResultSet());
    }

    @Override
    public Connection getConnection() {
        return connection;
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
    public void addBatch(String text) throws SQLException {
        target.addBatch(text);
    }

    @Override
    public void cancel() throws SQLException {
        target.cancel();
    }

    @Override
    public void clearWarnings() throws SQLException {
        target.clearWarnings();
    }

    @Override
    public void closeOnCompletion() throws SQLException {
        target.closeOnCompletion();
    }

    @Override
    public void close() throws SQLException {
        target.close();
    }

    @Override
    public String enquoteIdentifier(String text, boolean alwaysQuote) throws SQLException {
        return target.enquoteIdentifier(text, alwaysQuote);
    }

    @Override
    public String enquoteLiteral(String text) throws SQLException {
        return target.enquoteLiteral(text);
    }

    @Override
    public String enquoteNCharLiteral(String text) throws SQLException {
        return target.enquoteNCharLiteral(text);
    }

    @Override
    public int getFetchDirection() throws SQLException {
        return target.getFetchDirection();
    }

    @Override
    public int getFetchSize() throws SQLException {
        return target.getFetchSize();
    }

    @Override
    public ResultSet getGeneratedKeys() throws SQLException {
        return target.getGeneratedKeys();
    }

    @Override
    public long getLargeMaxRows() throws SQLException {
        return target.getLargeMaxRows();
    }

    @Override
    public long getLargeUpdateCount() throws SQLException {
        return target.getLargeUpdateCount();
    }

    @Override
    public int getMaxFieldSize() throws SQLException {
        return target.getMaxFieldSize();
    }

    @Override
    public int getMaxRows() throws SQLException {
        return target.getMaxRows();
    }

    @Override
    public ResultSetMetaData getMetaData() throws SQLException {
        return target.getMetaData();
    }

    @Override
    public boolean getMoreResults() throws SQLException {
        return target.getMoreResults();
    }

    @Override
    public boolean getMoreResults(int value) throws SQLException {
        return target.getMoreResults(value);
    }

    @Override
    public ParameterMetaData getParameterMetaData() throws SQLException {
        return target.getParameterMetaData();
    }

    @Override
    public int getQueryTimeout() throws SQLException {
        return target.getQueryTimeout();
    }

    @Override
    public int getResultSetConcurrency() throws SQLException {
        return target.getResultSetConcurrency();
    }

    @Override
    public int getResultSetHoldability() throws SQLException {
        return target.getResultSetHoldability();
    }

    @Override
    public int getResultSetType() throws SQLException {
        return target.getResultSetType();
    }

    @Override
    public int getUpdateCount() throws SQLException {
        return target.getUpdateCount();
    }

    @Override
    public SQLWarning getWarnings() throws SQLException {
        return target.getWarnings();
    }

    @Override
    public boolean isCloseOnCompletion() throws SQLException {
        return target.isCloseOnCompletion();
    }

    @Override
    public boolean isClosed() throws SQLException {
        return target.isClosed();
    }

    @Override
    public boolean isPoolable() throws SQLException {
        return target.isPoolable();
    }

    @Override
    public boolean isSimpleIdentifier(String text) throws SQLException {
        return target.isSimpleIdentifier(text);
    }

    @Override
    public void setArray(int index, Array value) throws SQLException {
        parameters.set(index, "setArray", value, null);
        target.setArray(index, value);
    }

    @Override
    public void setAsciiStream(int index, InputStream value, int length) throws SQLException {
        parameters.set(index, "setAsciiStream", value, null);
        target.setAsciiStream(index, value, length);
    }

    @Override
    public void setAsciiStream(int index, InputStream value, long length) throws SQLException {
        parameters.set(index, "setAsciiStream", value, null);
        target.setAsciiStream(index, value, length);
    }

    @Override
    public void setAsciiStream(int index, InputStream value) throws SQLException {
        parameters.set(index, "setAsciiStream", value, null);
        target.setAsciiStream(index, value);
    }

    @Override
    public void setBigDecimal(int index, BigDecimal value) throws SQLException {
        parameters.set(index, "setBigDecimal", value, null);
        target.setBigDecimal(index, value);
    }

    @Override
    public void setBinaryStream(int index, InputStream value, int length) throws SQLException {
        parameters.set(index, "setBinaryStream", value, null);
        target.setBinaryStream(index, value, length);
    }

    @Override
    public void setBinaryStream(int index, InputStream value, long length) throws SQLException {
        parameters.set(index, "setBinaryStream", value, null);
        target.setBinaryStream(index, value, length);
    }

    @Override
    public void setBinaryStream(int index, InputStream value) throws SQLException {
        parameters.set(index, "setBinaryStream", value, null);
        target.setBinaryStream(index, value);
    }

    @Override
    public void setBlob(int index, InputStream value, long length) throws SQLException {
        parameters.set(index, "setBlob", value, null);
        target.setBlob(index, value, length);
    }

    @Override
    public void setBlob(int index, InputStream value) throws SQLException {
        parameters.set(index, "setBlob", value, null);
        target.setBlob(index, value);
    }

    @Override
    public void setBlob(int index, Blob value) throws SQLException {
        parameters.set(index, "setBlob", value, null);
        target.setBlob(index, value);
    }

    @Override
    public void setBoolean(int index, boolean value) throws SQLException {
        parameters.set(index, "setBoolean", PRESENT, null);
        target.setBoolean(index, value);
    }

    @Override
    public void setByte(int index, byte value) throws SQLException {
        parameters.set(index, "setByte", PRESENT, null);
        target.setByte(index, value);
    }

    @Override
    public void setBytes(int index, byte[] value) throws SQLException {
        parameters.set(index, "setBytes", value, null);
        target.setBytes(index, value);
    }

    @Override
    public void setCharacterStream(int index, Reader value, int length) throws SQLException {
        parameters.set(index, "setCharacterStream", value, null);
        target.setCharacterStream(index, value, length);
    }

    @Override
    public void setCharacterStream(int index, Reader value, long length) throws SQLException {
        parameters.set(index, "setCharacterStream", value, null);
        target.setCharacterStream(index, value, length);
    }

    @Override
    public void setCharacterStream(int index, Reader value) throws SQLException {
        parameters.set(index, "setCharacterStream", value, null);
        target.setCharacterStream(index, value);
    }

    @Override
    public void setClob(int index, Reader value, long length) throws SQLException {
        parameters.set(index, "setClob", value, null);
        target.setClob(index, value, length);
    }

    @Override
    public void setClob(int index, Reader value) throws SQLException {
        parameters.set(index, "setClob", value, null);
        target.setClob(index, value);
    }

    @Override
    public void setClob(int index, Clob value) throws SQLException {
        parameters.set(index, "setClob", value, null);
        target.setClob(index, value);
    }

    @Override
    public void setCursorName(String text) throws SQLException {
        target.setCursorName(text);
    }

    @Override
    public void setDate(int index, Date value, Calendar calendar) throws SQLException {
        parameters.set(index, "setDate", value, null);
        target.setDate(index, value, calendar);
    }

    @Override
    public void setDate(int index, Date value) throws SQLException {
        parameters.set(index, "setDate", value, null);
        target.setDate(index, value);
    }

    @Override
    public void setDouble(int index, double value) throws SQLException {
        parameters.set(index, "setDouble", PRESENT, null);
        target.setDouble(index, value);
    }

    @Override
    public void setEscapeProcessing(boolean flag) throws SQLException {
        target.setEscapeProcessing(flag);
    }

    @Override
    public void setFetchDirection(int value) throws SQLException {
        target.setFetchDirection(value);
    }

    @Override
    public void setFetchSize(int value) throws SQLException {
        target.setFetchSize(value);
    }

    @Override
    public void setFloat(int index, float value) throws SQLException {
        parameters.set(index, "setFloat", PRESENT, null);
        target.setFloat(index, value);
    }

    @Override
    public void setInt(int index, int value) throws SQLException {
        parameters.set(index, "setInt", PRESENT, null);
        target.setInt(index, value);
    }

    @Override
    public void setLargeMaxRows(long value) throws SQLException {
        target.setLargeMaxRows(value);
    }

    @Override
    public void setLong(int index, long value) throws SQLException {
        parameters.set(index, "setLong", PRESENT, null);
        target.setLong(index, value);
    }

    @Override
    public void setMaxFieldSize(int value) throws SQLException {
        target.setMaxFieldSize(value);
    }

    @Override
    public void setMaxRows(int value) throws SQLException {
        target.setMaxRows(value);
    }

    @Override
    public void setNCharacterStream(int index, Reader value, long length) throws SQLException {
        parameters.set(index, "setNCharacterStream", value, null);
        target.setNCharacterStream(index, value, length);
    }

    @Override
    public void setNCharacterStream(int index, Reader value) throws SQLException {
        parameters.set(index, "setNCharacterStream", value, null);
        target.setNCharacterStream(index, value);
    }

    @Override
    public void setNClob(int index, Reader value, long length) throws SQLException {
        parameters.set(index, "setNClob", value, null);
        target.setNClob(index, value, length);
    }

    @Override
    public void setNClob(int index, Reader value) throws SQLException {
        parameters.set(index, "setNClob", value, null);
        target.setNClob(index, value);
    }

    @Override
    public void setNClob(int index, NClob value) throws SQLException {
        parameters.set(index, "setNClob", value, null);
        target.setNClob(index, value);
    }

    @Override
    public void setNString(int index, String value) throws SQLException {
        parameters.set(index, "setNString", value, null);
        target.setNString(index, value);
    }

    @Override
    public void setNull(int index, int type, String typeName) throws SQLException {
        parameters.set(index, "setNull", null, type);
        target.setNull(index, type, typeName);
    }

    @Override
    public void setNull(int index, int type) throws SQLException {
        parameters.set(index, "setNull", null, type);
        target.setNull(index, type);
    }

    @Override
    public void setObject(int index, Object value, int type, int scale) throws SQLException {
        parameters.set(index, "setObject", value, type);
        target.setObject(index, value, type, scale);
    }

    @Override
    public void setObject(int index, Object value, int type) throws SQLException {
        parameters.set(index, "setObject", value, type);
        target.setObject(index, value, type);
    }

    @Override
    public void setObject(int index, Object value, SQLType type, int scale) throws SQLException {
        parameters.set(index, "setObject", value, type);
        target.setObject(index, value, type, scale);
    }

    @Override
    public void setObject(int index, Object value, SQLType type) throws SQLException {
        parameters.set(index, "setObject", value, type);
        target.setObject(index, value, type);
    }

    @Override
    public void setObject(int index, Object value) throws SQLException {
        parameters.set(index, "setObject", value, null);
        target.setObject(index, value);
    }

    @Override
    public void setPoolable(boolean flag) throws SQLException {
        target.setPoolable(flag);
    }

    @Override
    public void setQueryTimeout(int value) throws SQLException {
        target.setQueryTimeout(value);
    }

    @Override
    public void setRef(int index, Ref value) throws SQLException {
        parameters.set(index, "setRef", value, null);
        target.setRef(index, value);
    }

    @Override
    public void setRowId(int index, RowId value) throws SQLException {
        parameters.set(index, "setRowId", value, null);
        target.setRowId(index, value);
    }

    @Override
    public void setSQLXML(int index, SQLXML value) throws SQLException {
        parameters.set(index, "setSQLXML", value, null);
        target.setSQLXML(index, value);
    }

    @Override
    public void setShort(int index, short value) throws SQLException {
        parameters.set(index, "setShort", PRESENT, null);
        target.setShort(index, value);
    }

    @Override
    public void setString(int index, String value) throws SQLException {
        parameters.set(index, "setString", value, null);
        target.setString(index, value);
    }

    @Override
    public void setTime(int index, Time value, Calendar calendar) throws SQLException {
        parameters.set(index, "setTime", value, null);
        target.setTime(index, value, calendar);
    }

    @Override
    public void setTime(int index, Time value) throws SQLException {
        parameters.set(index, "setTime", value, null);
        target.setTime(index, value);
    }

    @Override
    public void setTimestamp(int index, Timestamp value, Calendar calendar) throws SQLException {
        parameters.set(index, "setTimestamp", value, null);
        target.setTimestamp(index, value, calendar);
    }

    @Override
    public void setTimestamp(int index, Timestamp value) throws SQLException {
        parameters.set(index, "setTimestamp", value, null);
        target.setTimestamp(index, value);
    }

    @Override
    public void setURL(int index, URL value) throws SQLException {
        parameters.set(index, "setURL", value, null);
        target.setURL(index, value);
    }

    @Deprecated
    @Override
    public void setUnicodeStream(int index, InputStream value, int length) throws SQLException {
        parameters.set(index, "setUnicodeStream", value, null);
        target.setUnicodeStream(index, value, length);
    }
}
