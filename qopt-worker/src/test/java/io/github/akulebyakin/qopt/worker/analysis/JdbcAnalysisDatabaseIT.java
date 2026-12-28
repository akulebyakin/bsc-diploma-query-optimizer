package io.github.akulebyakin.qopt.worker.analysis;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.Statement;
import java.time.Duration;
import java.util.List;
import java.util.Map;

import io.github.akulebyakin.qopt.worker.analysis.AnalysisDatabase.Column;
import io.github.akulebyakin.qopt.worker.analysis.AnalysisDatabase.Session;
import io.github.akulebyakin.qopt.worker.analysis.AnalysisDatabase.Table;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.testcontainers.postgresql.PostgreSQLContainer;

/**
 * Plans and column metadata of the servers that an application can have (ADR 0105): the oldest supported version, where
 * the generic plan comes from a prepared statement, and a new one with {@code EXPLAIN (GENERIC_PLAN)}. Needs Docker.
 */
class JdbcAnalysisDatabaseIT {

    private static final String FIND = "select o.id from visits o where o.status = %s and (o.kind = $2 or o.kind = $3)";

    @ParameterizedTest
    @ValueSource(strings = {"postgres:12.22", "postgres:18.0"})
    void readsAPlanWithoutValuesAndHowTheColumnIsCompared(String image) throws Exception {
        try (PostgreSQLContainer postgres = new PostgreSQLContainer(image)) {
            postgres.start();
            sql(postgres, """
                    CREATE TYPE visit_state AS ENUM ('DONE', 'PLANNED');
                    CREATE TABLE visits (id bigserial PRIMARY KEY, status visit_state NOT NULL, kind text NOT NULL);
                    CREATE TABLE visit_notes (id bigserial PRIMARY KEY, visit_id bigint REFERENCES visits);
                    INSERT INTO visits (status, kind)
                    SELECT (CASE WHEN i % 50 = 0 THEN 'PLANNED' ELSE 'DONE' END)::visit_state, 'k' || i % 3
                    FROM generate_series(1, 5000) i;
                    ANALYZE visits;""");
            AnalysisDatabase database = new JdbcAnalysisDatabase(new AnalysisProperties(postgres.getJdbcUrl(),
                    postgres.getUsername(), postgres.getPassword(), 10, 1000, Duration.ofSeconds(5),
                    Duration.ofMinutes(1), 1000, Duration.ofHours(24)));

            try (Session session = database.open()) {
                PlanParser.SeqScan scan = scan(session, FIND.formatted("$1"));
                assertThat(FilterPredicates.parse(scan.filter(), scan.alias())).singleElement()
                        .satisfies(p -> assertThat(p.column()).isEqualTo("status"));
                Column status = status(session);
                assertThat(status.blockingCasts()).isEmpty();
                assertThat(status.shares().mostCommon()).isBetween(0.95, 0.995);
                assertThat(status.shares().rarest()).isBetween(0.005, 0.05);
                assertThat(session.explainGenericPlan("select count(*) from visits")).as("no parameter")
                        .contains("Seq Scan");
                long visits = session.table("public", "visits").orElseThrow().oid();
                long items = session.table("public", "visit_notes").orElseThrow().oid();
                assertThat(session.columns(visits).get("kind").collationProvider()).isEqualTo("c");
                assertThat(session.indexes(visits)).hasSize(1);
                assertThat(session.primaryKey(visits)).contains("id");
                assertThat(session.references(items, visits)).isTrue();
                assertThat(session.referencedTable(items, "visit_id")).contains("visits");
                assertThat(session.indexCatalog()).hasSize(2);
                assertThat(session.foreignKeysWithoutIndex()).singleElement();
            }

            // Hibernate binds text; with this cast PostgreSQL can no longer choose an operator for two enum values
            sql(postgres, "CREATE CAST (visit_state AS text) WITH INOUT AS IMPLICIT");
            try (Session session = database.open()) {
                PlanParser.SeqScan scan = scan(session, FIND.formatted("$1::text"));
                Table visits = session.table("public", "visits").orElseThrow();
                Map<String, Column> columns = session.columns(visits.oid());
                assertThat(columns.get("status").blockingCasts()).containsExactly("visit_state AS text");
                assertThat(columns.get("kind").blockingCasts()).isEmpty();
                assertThat(IndexAdvisor.advise(visits, FilterPredicates.parse(scan.filter(), scan.alias()), columns,
                        new IndexAdvisor.LikeShapes(Map.of()), List.of()).reason()).contains("DROP CAST")
                        .contains("NAMED_ENUM");
            }
        }
    }

    private static PlanParser.SeqScan scan(Session session, String sql) {
        return PlanParser.seqScans(session.explainGenericPlan(sql)).getFirst();
    }

    private static Column status(Session session) {
        return session.columns(session.table("public", "visits").orElseThrow().oid()).get("status");
    }

    private static void sql(PostgreSQLContainer postgres, String script) throws Exception {
        try (Connection c = DriverManager.getConnection(postgres.getJdbcUrl(), postgres.getUsername(),
                postgres.getPassword()); Statement s = c.createStatement()) {
            s.execute(script);
        }
    }
}
