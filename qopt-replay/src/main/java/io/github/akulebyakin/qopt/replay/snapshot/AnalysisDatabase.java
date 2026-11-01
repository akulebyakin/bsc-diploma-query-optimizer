package io.github.akulebyakin.qopt.replay.snapshot;

import org.postgresql.ds.PGSimpleDataSource;

import javax.sql.DataSource;

/**
 * Read-only copy of the snapshot for {@code EXPLAIN} (US2.2). The role has only {@code pg_read_all_data} and
 * {@code default_transaction_read_only}; it cannot change data or schema.
 */
public record AnalysisDatabase(String jdbcUrl, String user, String password) {

    public DataSource dataSource() {
        PGSimpleDataSource ds = new PGSimpleDataSource();
        ds.setUrl(jdbcUrl);
        ds.setUser(user);
        ds.setPassword(password);
        ds.setReadOnly(true);
        return ds;
    }

    @Override
    public String toString() {
        return "AnalysisDatabase[" + jdbcUrl + ", user=" + user + "]";
    }
}
