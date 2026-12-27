package io.github.akulebyakin.qopt.collector;

import java.io.InputStream;
import java.io.Reader;
import java.math.BigDecimal;
import java.net.URL;
import java.sql.Array;
import java.sql.Blob;
import java.sql.Clob;
import java.sql.Date;
import java.sql.NClob;
import java.sql.Ref;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.RowId;
import java.sql.SQLException;
import java.sql.SQLType;
import java.sql.SQLWarning;
import java.sql.SQLXML;
import java.sql.Statement;
import java.sql.Time;
import java.sql.Timestamp;
import java.util.Calendar;
import java.util.Map;
import net.ttddyy.dsproxy.proxy.ProxyConfig;
import net.ttddyy.dsproxy.proxy.ProxyJdbcObject;

/**
 * Passes every call on to the {@link ResultSet} of the driver and tells its {@link RowCounter} what was read. Written
 * out instead of a reflection proxy, because it is called for every row and column (ADR 0094). Every method below
 * {@link #getProxyConfig} only delegates.
 */
@SuppressWarnings("deprecation")
final class CountedResultSet implements ResultSet, ProxyJdbcObject {

    private final ResultSet target;
    private final RowCounter counter;
    private final ProxyConfig proxyConfig;

    CountedResultSet(ResultSet target, ProxyConfig proxyConfig) {
        this.target = target;
        this.counter = new RowCounter(target);
        this.proxyConfig = proxyConfig;
    }

    @Override
    public boolean next() throws SQLException {
        long start = counter.streamed() ? System.nanoTime() : 0;
        boolean more;
        try {
            more = target.next();
        } finally {
            if (counter.streamed()) {
                counter.waited(System.nanoTime() - start);
            }
        }
        counter.moved(more);
        return more;
    }

    @Override
    public void close() throws SQLException {
        counter.closed();
        target.close();
    }

    @Override
    public boolean absolute(int row) throws SQLException {
        counter.scrolled();
        return target.absolute(row);
    }

    @Override
    public boolean relative(int rows) throws SQLException {
        counter.scrolled();
        return target.relative(rows);
    }

    @Override
    public boolean first() throws SQLException {
        counter.scrolled();
        return target.first();
    }

    @Override
    public boolean last() throws SQLException {
        counter.scrolled();
        return target.last();
    }

    @Override
    public boolean previous() throws SQLException {
        counter.scrolled();
        return target.previous();
    }

    @Override
    public void beforeFirst() throws SQLException {
        counter.scrolled();
        target.beforeFirst();
    }

    @Override
    public void afterLast() throws SQLException {
        counter.scrolled();
        target.afterLast();
    }

    @Override
    public boolean isWrapperFor(Class<?> type) throws SQLException {
        return type == RowCounter.class || target.isWrapperFor(type);
    }

    @Override
    public <T> T unwrap(Class<T> type) throws SQLException {
        return type == RowCounter.class ? type.cast(counter) : target.unwrap(type);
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
    public void cancelRowUpdates() throws SQLException {
        target.cancelRowUpdates();
    }

    @Override
    public void clearWarnings() throws SQLException {
        target.clearWarnings();
    }

    @Override
    public void deleteRow() throws SQLException {
        target.deleteRow();
    }

    @Override
    public int findColumn(String label) throws SQLException {
        return target.findColumn(label);
    }

    @Override
    public Array getArray(String label) throws SQLException {
        return counter.kept(target.getArray(label));
    }

    @Override
    public Array getArray(int index) throws SQLException {
        return counter.kept(target.getArray(index));
    }

    @Override
    public InputStream getAsciiStream(String label) throws SQLException {
        return counter.kept(target.getAsciiStream(label));
    }

    @Override
    public InputStream getAsciiStream(int index) throws SQLException {
        return counter.kept(target.getAsciiStream(index));
    }

    @Deprecated
    @Override
    public BigDecimal getBigDecimal(String label, int scale) throws SQLException {
        return counter.kept(target.getBigDecimal(label, scale));
    }

    @Override
    public BigDecimal getBigDecimal(String label) throws SQLException {
        return counter.kept(target.getBigDecimal(label));
    }

    @Deprecated
    @Override
    public BigDecimal getBigDecimal(int index, int scale) throws SQLException {
        return counter.kept(target.getBigDecimal(index, scale));
    }

    @Override
    public BigDecimal getBigDecimal(int index) throws SQLException {
        return counter.kept(target.getBigDecimal(index));
    }

    @Override
    public InputStream getBinaryStream(String label) throws SQLException {
        return counter.kept(target.getBinaryStream(label));
    }

    @Override
    public InputStream getBinaryStream(int index) throws SQLException {
        return counter.kept(target.getBinaryStream(index));
    }

    @Override
    public Blob getBlob(String label) throws SQLException {
        return counter.kept(target.getBlob(label));
    }

    @Override
    public Blob getBlob(int index) throws SQLException {
        return counter.kept(target.getBlob(index));
    }

    @Override
    public boolean getBoolean(String label) throws SQLException {
        return counter.kept(target.getBoolean(label));
    }

    @Override
    public boolean getBoolean(int index) throws SQLException {
        return counter.kept(target.getBoolean(index));
    }

    @Override
    public byte getByte(String label) throws SQLException {
        return counter.kept(target.getByte(label));
    }

    @Override
    public byte getByte(int index) throws SQLException {
        return counter.kept(target.getByte(index));
    }

    @Override
    public byte[] getBytes(String label) throws SQLException {
        return counter.kept(target.getBytes(label));
    }

    @Override
    public byte[] getBytes(int index) throws SQLException {
        return counter.kept(target.getBytes(index));
    }

    @Override
    public Reader getCharacterStream(String label) throws SQLException {
        return counter.kept(target.getCharacterStream(label));
    }

    @Override
    public Reader getCharacterStream(int index) throws SQLException {
        return counter.kept(target.getCharacterStream(index));
    }

    @Override
    public Clob getClob(String label) throws SQLException {
        return counter.kept(target.getClob(label));
    }

    @Override
    public Clob getClob(int index) throws SQLException {
        return counter.kept(target.getClob(index));
    }

    @Override
    public int getConcurrency() throws SQLException {
        return target.getConcurrency();
    }

    @Override
    public String getCursorName() throws SQLException {
        return target.getCursorName();
    }

    @Override
    public Date getDate(String label, Calendar calendar) throws SQLException {
        return counter.kept(target.getDate(label, calendar));
    }

    @Override
    public Date getDate(String label) throws SQLException {
        return counter.kept(target.getDate(label));
    }

    @Override
    public Date getDate(int index, Calendar calendar) throws SQLException {
        return counter.kept(target.getDate(index, calendar));
    }

    @Override
    public Date getDate(int index) throws SQLException {
        return counter.kept(target.getDate(index));
    }

    @Override
    public double getDouble(String label) throws SQLException {
        return counter.kept(target.getDouble(label));
    }

    @Override
    public double getDouble(int index) throws SQLException {
        return counter.kept(target.getDouble(index));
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
    public float getFloat(String label) throws SQLException {
        return counter.kept(target.getFloat(label));
    }

    @Override
    public float getFloat(int index) throws SQLException {
        return counter.kept(target.getFloat(index));
    }

    @Override
    public int getHoldability() throws SQLException {
        return target.getHoldability();
    }

    @Override
    public int getInt(String label) throws SQLException {
        return counter.kept(target.getInt(label));
    }

    @Override
    public int getInt(int index) throws SQLException {
        return counter.kept(target.getInt(index));
    }

    @Override
    public long getLong(String label) throws SQLException {
        return counter.kept(target.getLong(label));
    }

    @Override
    public long getLong(int index) throws SQLException {
        return counter.kept(target.getLong(index));
    }

    @Override
    public ResultSetMetaData getMetaData() throws SQLException {
        return target.getMetaData();
    }

    @Override
    public Reader getNCharacterStream(String label) throws SQLException {
        return counter.kept(target.getNCharacterStream(label));
    }

    @Override
    public Reader getNCharacterStream(int index) throws SQLException {
        return counter.kept(target.getNCharacterStream(index));
    }

    @Override
    public NClob getNClob(String label) throws SQLException {
        return counter.kept(target.getNClob(label));
    }

    @Override
    public NClob getNClob(int index) throws SQLException {
        return counter.kept(target.getNClob(index));
    }

    @Override
    public String getNString(String label) throws SQLException {
        return counter.kept(target.getNString(label));
    }

    @Override
    public String getNString(int index) throws SQLException {
        return counter.kept(target.getNString(index));
    }

    @Override
    public <T> T getObject(String label, Class<T> type) throws SQLException {
        return counter.kept(target.getObject(label, type));
    }

    @Override
    public Object getObject(String label, Map<String, Class<?>> types) throws SQLException {
        return counter.kept(target.getObject(label, types));
    }

    @Override
    public Object getObject(String label) throws SQLException {
        return counter.kept(target.getObject(label));
    }

    @Override
    public <T> T getObject(int index, Class<T> type) throws SQLException {
        return counter.kept(target.getObject(index, type));
    }

    @Override
    public Object getObject(int index, Map<String, Class<?>> types) throws SQLException {
        return counter.kept(target.getObject(index, types));
    }

    @Override
    public Object getObject(int index) throws SQLException {
        return counter.kept(target.getObject(index));
    }

    @Override
    public Ref getRef(String label) throws SQLException {
        return counter.kept(target.getRef(label));
    }

    @Override
    public Ref getRef(int index) throws SQLException {
        return counter.kept(target.getRef(index));
    }

    @Override
    public int getRow() throws SQLException {
        return target.getRow();
    }

    @Override
    public RowId getRowId(String label) throws SQLException {
        return counter.kept(target.getRowId(label));
    }

    @Override
    public RowId getRowId(int index) throws SQLException {
        return counter.kept(target.getRowId(index));
    }

    @Override
    public SQLXML getSQLXML(String label) throws SQLException {
        return counter.kept(target.getSQLXML(label));
    }

    @Override
    public SQLXML getSQLXML(int index) throws SQLException {
        return counter.kept(target.getSQLXML(index));
    }

    @Override
    public short getShort(String label) throws SQLException {
        return counter.kept(target.getShort(label));
    }

    @Override
    public short getShort(int index) throws SQLException {
        return counter.kept(target.getShort(index));
    }

    @Override
    public Statement getStatement() throws SQLException {
        return target.getStatement();
    }

    @Override
    public String getString(String label) throws SQLException {
        return counter.kept(target.getString(label));
    }

    @Override
    public String getString(int index) throws SQLException {
        return counter.kept(target.getString(index));
    }

    @Override
    public Time getTime(String label, Calendar calendar) throws SQLException {
        return counter.kept(target.getTime(label, calendar));
    }

    @Override
    public Time getTime(String label) throws SQLException {
        return counter.kept(target.getTime(label));
    }

    @Override
    public Time getTime(int index, Calendar calendar) throws SQLException {
        return counter.kept(target.getTime(index, calendar));
    }

    @Override
    public Time getTime(int index) throws SQLException {
        return counter.kept(target.getTime(index));
    }

    @Override
    public Timestamp getTimestamp(String label, Calendar calendar) throws SQLException {
        return counter.kept(target.getTimestamp(label, calendar));
    }

    @Override
    public Timestamp getTimestamp(String label) throws SQLException {
        return counter.kept(target.getTimestamp(label));
    }

    @Override
    public Timestamp getTimestamp(int index, Calendar calendar) throws SQLException {
        return counter.kept(target.getTimestamp(index, calendar));
    }

    @Override
    public Timestamp getTimestamp(int index) throws SQLException {
        return counter.kept(target.getTimestamp(index));
    }

    @Override
    public int getType() throws SQLException {
        return target.getType();
    }

    @Override
    public URL getURL(String label) throws SQLException {
        return counter.kept(target.getURL(label));
    }

    @Override
    public URL getURL(int index) throws SQLException {
        return counter.kept(target.getURL(index));
    }

    @Deprecated
    @Override
    public InputStream getUnicodeStream(String label) throws SQLException {
        return counter.kept(target.getUnicodeStream(label));
    }

    @Deprecated
    @Override
    public InputStream getUnicodeStream(int index) throws SQLException {
        return counter.kept(target.getUnicodeStream(index));
    }

    @Override
    public SQLWarning getWarnings() throws SQLException {
        return target.getWarnings();
    }

    @Override
    public void insertRow() throws SQLException {
        target.insertRow();
    }

    @Override
    public boolean isAfterLast() throws SQLException {
        return target.isAfterLast();
    }

    @Override
    public boolean isBeforeFirst() throws SQLException {
        return target.isBeforeFirst();
    }

    @Override
    public boolean isClosed() throws SQLException {
        return target.isClosed();
    }

    @Override
    public boolean isFirst() throws SQLException {
        return target.isFirst();
    }

    @Override
    public boolean isLast() throws SQLException {
        return target.isLast();
    }

    @Override
    public void moveToCurrentRow() throws SQLException {
        target.moveToCurrentRow();
    }

    @Override
    public void moveToInsertRow() throws SQLException {
        target.moveToInsertRow();
    }

    @Override
    public void refreshRow() throws SQLException {
        target.refreshRow();
    }

    @Override
    public boolean rowDeleted() throws SQLException {
        return target.rowDeleted();
    }

    @Override
    public boolean rowInserted() throws SQLException {
        return target.rowInserted();
    }

    @Override
    public boolean rowUpdated() throws SQLException {
        return target.rowUpdated();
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
    public void updateArray(String label, Array value) throws SQLException {
        target.updateArray(label, value);
    }

    @Override
    public void updateArray(int index, Array value) throws SQLException {
        target.updateArray(index, value);
    }

    @Override
    public void updateAsciiStream(String label, InputStream value, int length) throws SQLException {
        target.updateAsciiStream(label, value, length);
    }

    @Override
    public void updateAsciiStream(String label, InputStream value, long length) throws SQLException {
        target.updateAsciiStream(label, value, length);
    }

    @Override
    public void updateAsciiStream(String label, InputStream value) throws SQLException {
        target.updateAsciiStream(label, value);
    }

    @Override
    public void updateAsciiStream(int index, InputStream value, int length) throws SQLException {
        target.updateAsciiStream(index, value, length);
    }

    @Override
    public void updateAsciiStream(int index, InputStream value, long length) throws SQLException {
        target.updateAsciiStream(index, value, length);
    }

    @Override
    public void updateAsciiStream(int index, InputStream value) throws SQLException {
        target.updateAsciiStream(index, value);
    }

    @Override
    public void updateBigDecimal(String label, BigDecimal value) throws SQLException {
        target.updateBigDecimal(label, value);
    }

    @Override
    public void updateBigDecimal(int index, BigDecimal value) throws SQLException {
        target.updateBigDecimal(index, value);
    }

    @Override
    public void updateBinaryStream(String label, InputStream value, int length) throws SQLException {
        target.updateBinaryStream(label, value, length);
    }

    @Override
    public void updateBinaryStream(String label, InputStream value, long length) throws SQLException {
        target.updateBinaryStream(label, value, length);
    }

    @Override
    public void updateBinaryStream(String label, InputStream value) throws SQLException {
        target.updateBinaryStream(label, value);
    }

    @Override
    public void updateBinaryStream(int index, InputStream value, int length) throws SQLException {
        target.updateBinaryStream(index, value, length);
    }

    @Override
    public void updateBinaryStream(int index, InputStream value, long length) throws SQLException {
        target.updateBinaryStream(index, value, length);
    }

    @Override
    public void updateBinaryStream(int index, InputStream value) throws SQLException {
        target.updateBinaryStream(index, value);
    }

    @Override
    public void updateBlob(String label, InputStream value, long length) throws SQLException {
        target.updateBlob(label, value, length);
    }

    @Override
    public void updateBlob(String label, InputStream value) throws SQLException {
        target.updateBlob(label, value);
    }

    @Override
    public void updateBlob(String label, Blob value) throws SQLException {
        target.updateBlob(label, value);
    }

    @Override
    public void updateBlob(int index, InputStream value, long length) throws SQLException {
        target.updateBlob(index, value, length);
    }

    @Override
    public void updateBlob(int index, InputStream value) throws SQLException {
        target.updateBlob(index, value);
    }

    @Override
    public void updateBlob(int index, Blob value) throws SQLException {
        target.updateBlob(index, value);
    }

    @Override
    public void updateBoolean(String label, boolean value) throws SQLException {
        target.updateBoolean(label, value);
    }

    @Override
    public void updateBoolean(int index, boolean value) throws SQLException {
        target.updateBoolean(index, value);
    }

    @Override
    public void updateByte(String label, byte value) throws SQLException {
        target.updateByte(label, value);
    }

    @Override
    public void updateByte(int index, byte value) throws SQLException {
        target.updateByte(index, value);
    }

    @Override
    public void updateBytes(String label, byte[] value) throws SQLException {
        target.updateBytes(label, value);
    }

    @Override
    public void updateBytes(int index, byte[] value) throws SQLException {
        target.updateBytes(index, value);
    }

    @Override
    public void updateCharacterStream(String label, Reader value, int length) throws SQLException {
        target.updateCharacterStream(label, value, length);
    }

    @Override
    public void updateCharacterStream(String label, Reader value, long length) throws SQLException {
        target.updateCharacterStream(label, value, length);
    }

    @Override
    public void updateCharacterStream(String label, Reader value) throws SQLException {
        target.updateCharacterStream(label, value);
    }

    @Override
    public void updateCharacterStream(int index, Reader value, int length) throws SQLException {
        target.updateCharacterStream(index, value, length);
    }

    @Override
    public void updateCharacterStream(int index, Reader value, long length) throws SQLException {
        target.updateCharacterStream(index, value, length);
    }

    @Override
    public void updateCharacterStream(int index, Reader value) throws SQLException {
        target.updateCharacterStream(index, value);
    }

    @Override
    public void updateClob(String label, Reader value, long length) throws SQLException {
        target.updateClob(label, value, length);
    }

    @Override
    public void updateClob(String label, Reader value) throws SQLException {
        target.updateClob(label, value);
    }

    @Override
    public void updateClob(String label, Clob value) throws SQLException {
        target.updateClob(label, value);
    }

    @Override
    public void updateClob(int index, Reader value, long length) throws SQLException {
        target.updateClob(index, value, length);
    }

    @Override
    public void updateClob(int index, Reader value) throws SQLException {
        target.updateClob(index, value);
    }

    @Override
    public void updateClob(int index, Clob value) throws SQLException {
        target.updateClob(index, value);
    }

    @Override
    public void updateDate(String label, Date value) throws SQLException {
        target.updateDate(label, value);
    }

    @Override
    public void updateDate(int index, Date value) throws SQLException {
        target.updateDate(index, value);
    }

    @Override
    public void updateDouble(String label, double value) throws SQLException {
        target.updateDouble(label, value);
    }

    @Override
    public void updateDouble(int index, double value) throws SQLException {
        target.updateDouble(index, value);
    }

    @Override
    public void updateFloat(String label, float value) throws SQLException {
        target.updateFloat(label, value);
    }

    @Override
    public void updateFloat(int index, float value) throws SQLException {
        target.updateFloat(index, value);
    }

    @Override
    public void updateInt(String label, int value) throws SQLException {
        target.updateInt(label, value);
    }

    @Override
    public void updateInt(int index, int value) throws SQLException {
        target.updateInt(index, value);
    }

    @Override
    public void updateLong(String label, long value) throws SQLException {
        target.updateLong(label, value);
    }

    @Override
    public void updateLong(int index, long value) throws SQLException {
        target.updateLong(index, value);
    }

    @Override
    public void updateNCharacterStream(String label, Reader value, long length) throws SQLException {
        target.updateNCharacterStream(label, value, length);
    }

    @Override
    public void updateNCharacterStream(String label, Reader value) throws SQLException {
        target.updateNCharacterStream(label, value);
    }

    @Override
    public void updateNCharacterStream(int index, Reader value, long length) throws SQLException {
        target.updateNCharacterStream(index, value, length);
    }

    @Override
    public void updateNCharacterStream(int index, Reader value) throws SQLException {
        target.updateNCharacterStream(index, value);
    }

    @Override
    public void updateNClob(String label, Reader value, long length) throws SQLException {
        target.updateNClob(label, value, length);
    }

    @Override
    public void updateNClob(String label, Reader value) throws SQLException {
        target.updateNClob(label, value);
    }

    @Override
    public void updateNClob(String label, NClob value) throws SQLException {
        target.updateNClob(label, value);
    }

    @Override
    public void updateNClob(int index, Reader value, long length) throws SQLException {
        target.updateNClob(index, value, length);
    }

    @Override
    public void updateNClob(int index, Reader value) throws SQLException {
        target.updateNClob(index, value);
    }

    @Override
    public void updateNClob(int index, NClob value) throws SQLException {
        target.updateNClob(index, value);
    }

    @Override
    public void updateNString(String label, String value) throws SQLException {
        target.updateNString(label, value);
    }

    @Override
    public void updateNString(int index, String value) throws SQLException {
        target.updateNString(index, value);
    }

    @Override
    public void updateNull(String label) throws SQLException {
        target.updateNull(label);
    }

    @Override
    public void updateNull(int index) throws SQLException {
        target.updateNull(index);
    }

    @Override
    public void updateObject(String label, Object value, int scale) throws SQLException {
        target.updateObject(label, value, scale);
    }

    @Override
    public void updateObject(String label, Object value, SQLType type, int scale) throws SQLException {
        target.updateObject(label, value, type, scale);
    }

    @Override
    public void updateObject(String label, Object value, SQLType type) throws SQLException {
        target.updateObject(label, value, type);
    }

    @Override
    public void updateObject(String label, Object value) throws SQLException {
        target.updateObject(label, value);
    }

    @Override
    public void updateObject(int index, Object value, int scale) throws SQLException {
        target.updateObject(index, value, scale);
    }

    @Override
    public void updateObject(int index, Object value, SQLType type, int scale) throws SQLException {
        target.updateObject(index, value, type, scale);
    }

    @Override
    public void updateObject(int index, Object value, SQLType type) throws SQLException {
        target.updateObject(index, value, type);
    }

    @Override
    public void updateObject(int index, Object value) throws SQLException {
        target.updateObject(index, value);
    }

    @Override
    public void updateRef(String label, Ref value) throws SQLException {
        target.updateRef(label, value);
    }

    @Override
    public void updateRef(int index, Ref value) throws SQLException {
        target.updateRef(index, value);
    }

    @Override
    public void updateRow() throws SQLException {
        target.updateRow();
    }

    @Override
    public void updateRowId(String label, RowId value) throws SQLException {
        target.updateRowId(label, value);
    }

    @Override
    public void updateRowId(int index, RowId value) throws SQLException {
        target.updateRowId(index, value);
    }

    @Override
    public void updateSQLXML(String label, SQLXML value) throws SQLException {
        target.updateSQLXML(label, value);
    }

    @Override
    public void updateSQLXML(int index, SQLXML value) throws SQLException {
        target.updateSQLXML(index, value);
    }

    @Override
    public void updateShort(String label, short value) throws SQLException {
        target.updateShort(label, value);
    }

    @Override
    public void updateShort(int index, short value) throws SQLException {
        target.updateShort(index, value);
    }

    @Override
    public void updateString(String label, String value) throws SQLException {
        target.updateString(label, value);
    }

    @Override
    public void updateString(int index, String value) throws SQLException {
        target.updateString(index, value);
    }

    @Override
    public void updateTime(String label, Time value) throws SQLException {
        target.updateTime(label, value);
    }

    @Override
    public void updateTime(int index, Time value) throws SQLException {
        target.updateTime(index, value);
    }

    @Override
    public void updateTimestamp(String label, Timestamp value) throws SQLException {
        target.updateTimestamp(label, value);
    }

    @Override
    public void updateTimestamp(int index, Timestamp value) throws SQLException {
        target.updateTimestamp(index, value);
    }

    @Override
    public boolean wasNull() throws SQLException {
        return target.wasNull();
    }
}
