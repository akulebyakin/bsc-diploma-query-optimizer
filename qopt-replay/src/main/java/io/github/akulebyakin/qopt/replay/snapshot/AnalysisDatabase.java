package io.github.akulebyakin.qopt.replay.snapshot;

import org.postgresql.ds.PGSimpleDataSource;

import javax.sql.DataSource;

/**
 * Copy of the snapshot for {@code EXPLAIN} (US2.2), read-only by privileges: the role is not a superuser, has only
 * {@code pg_read_all_data} and may connect only to this database. {@code default_transaction_read_only} is also on,
 * but a session could switch that off; the privileges still block every write.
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
