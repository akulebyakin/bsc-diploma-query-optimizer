package io.github.akulebyakin.qopt.compare;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;

/**
 * The same next id in the database of every version. A version can take ids before the first run, for example when a
 * scheduled job runs once more in a version that starts slowly; without this its later rows would have other ids and
 * look like a different result.
 */
final class Sequences {

    /** @param last null when no value was taken yet */
    private record State(Long last, boolean ascending) {
    }

    private Sequences() {
    }

    /** Moves every sequence to the furthest value that one of the databases has reached. */
    static void align(Collection<Connection> databases) throws SQLException {
        Map<String, Long> furthest = new HashMap<>();
        for (Connection c : databases) {
            read(c).forEach((name, s) -> {
                if (s.last() != null) {
                    furthest.merge(name, s.last(), s.ascending() ? Math::max : Math::min);
                }
            });
        }
        for (Connection c : databases) {
            Map<String, State> own = read(c);
            try (PreparedStatement st = c.prepareStatement("select setval(?::regclass, ?)")) {
                for (Map.Entry<String, Long> f : furthest.entrySet()) {
                    State s = own.get(f.getKey());
                    // a sequence that only one version has stays as it is
                    if (s != null && !f.getValue().equals(s.last())) {
                        st.setString(1, f.getKey());
                        st.setLong(2, f.getValue());
                        st.execute();
                    }
                }
            }
        }
    }

    private static Map<String, State> read(Connection c) throws SQLException {
        Map<String, State> sequences = new HashMap<>();
        try (Statement st = c.createStatement(); ResultSet rs = st.executeQuery("""
                select format('%I.%I', schemaname, sequencename), last_value, increment_by > 0 from pg_sequences
                where schemaname not like 'pg\\_%'
                """)) {
            while (rs.next()) {
                sequences.put(rs.getString(1), new State(rs.getObject(2, Long.class), rs.getBoolean(3)));
            }
        }
        return sequences;
    }
}
