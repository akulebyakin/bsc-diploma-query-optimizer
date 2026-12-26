package io.github.akulebyakin.qopt.collector;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import org.junit.jupiter.api.Test;

class RowCounterTest {

    private static final String SQL = "select * from three_rows";

    private final List<String> sent = new CopyOnWriteArrayList<>();

    private interface Reader {
        void read(ResultSet rs) throws SQLException;
    }

    private JsonNode statementAfter(CollectorConfig config, Reader reader) throws Exception {
        try (Collector collector = Collector.start(config, sent::add);
             Connection c = collector.wrap(StubJdbc.dataSource()).getConnection();
             Statement s = c.createStatement()) {
            reader.read(s.executeQuery(SQL));
        }
        return new ObjectMapper().readTree(sent.get(0)).get("statements").get(0);
    }

    private JsonNode statementAfter(Reader reader) throws Exception {
        return statementAfter(TestConfigs.config(100, 50, Duration.ofSeconds(30)), reader);
    }

    @Test
    void countsTheRowsThatWereRead() throws Exception {
        JsonNode statement = statementAfter(rs -> {
            while (rs.next()) {
                assertThat(rs.getInt(1)).isZero();
            }
        });
        assertThat(statement.get("rowsRead").asLong()).isEqualTo(3);
    }

    @Test
    void countsUntilTheResultIsClosed() throws Exception {
        assertThat(statementAfter(rs -> {
            rs.next();
            rs.close();
        }).get("rowsRead").asLong()).isEqualTo(1);
    }

    @Test
    void sendsNoNumberForAnOpenOrScrolledResult() throws Exception {
        assertThat(statementAfter(ResultSet::next).has("rowsRead")).isFalse();
        sent.clear();
        assertThat(statementAfter(rs -> {
            rs.absolute(2);
            rs.close();
        }).has("rowsRead")).isFalse();
    }

    @Test
    void keepsTheExceptionsAndWrappersOfTheDriver() throws Exception {
        statementAfter(rs -> {
            assertThatThrownBy(() -> rs.getString("x")).isInstanceOf(SQLException.class).hasMessage("no such column");
            assertThat(rs.isWrapperFor(String.class)).isFalse();
            assertThat(rs).isEqualTo(rs).hasSameHashCodeAs(rs);
        });
    }

    @Test
    void canBeSwitchedOff() throws Exception {
        assertThat(statementAfter(TestConfigs.withoutRows(), rs -> {
            while (rs.next()) {
                assertThat(RowCounter.of(rs)).isNull();
            }
        }).has("rowsRead")).isFalse();
    }
}
