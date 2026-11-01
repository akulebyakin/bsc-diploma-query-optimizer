package io.github.akulebyakin.qopt.sample;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Statement;
import javax.sql.DataSource;

/** Stands in for application code: it lives outside the collector package, so code location can find it. */
public class SampleDao {

    public static final String EMAIL = "secret.person@example.org";
    public static final String CARD = "4111111111111111";
    public static final String LONG_TEXT = "confidential-" + "x".repeat(400);

    private final DataSource dataSource;

    public SampleDao(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    /** Prepared statement with marker values bound as parameters. */
    public void findPerson() throws SQLException {
        try (Connection c = dataSource.getConnection();
                PreparedStatement ps = c.prepareStatement(
                        "select * from person where email = ? and card = ? and note = ? and id = ?")) {
            ps.setString(1, EMAIL);
            ps.setString(2, CARD);
            ps.setString(3, LONG_TEXT);
            ps.setLong(4, 42L);
            ps.executeQuery().close();
        }
    }

    /** Plain statement with the same marker values as inline literals. */
    public void findPersonInline() throws SQLException {
        try (Connection c = dataSource.getConnection(); Statement st = c.createStatement()) {
            st.executeQuery("select * from person where email = '" + EMAIL + "' and card = " + CARD
                    + " and note = '" + LONG_TEXT + "' /* " + EMAIL + " */").close();
        }
    }

    /** Batch insert with two parameter sets. */
    public void insertBatch() throws SQLException {
        try (Connection c = dataSource.getConnection();
                PreparedStatement ps = c.prepareStatement("insert into person(email) values (?)")) {
            ps.setString(1, EMAIL);
            ps.addBatch();
            ps.setString(1, CARD);
            ps.addBatch();
            ps.executeBatch();
        }
    }

    /** A statement that the database rejects. */
    public void failing() throws SQLException {
        try (Connection c = dataSource.getConnection(); Statement st = c.createStatement()) {
            st.executeUpdate("update fail_me set x = 1");
        }
    }
}
