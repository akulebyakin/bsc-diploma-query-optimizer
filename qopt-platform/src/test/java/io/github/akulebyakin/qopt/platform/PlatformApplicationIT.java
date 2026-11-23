package io.github.akulebyakin.qopt.platform;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.akulebyakin.qopt.platform.testsupport.AbstractPostgresIT;

import org.junit.jupiter.api.Test;

/** Starts the platform on a real PostgreSQL and checks that Flyway applied all migrations. Needs Docker. */
class PlatformApplicationIT extends AbstractPostgresIT {

    @Test
    void flywayMigrationsApplied() {
        Integer applied = adminJdbc.queryForObject(
                "select count(*) from flyway_schema_history where version in ('1', '2', '3') and success",
                Integer.class);
        assertThat(applied).isEqualTo(3);
    }

    @Test
    void lookupIndexesExist() {
        Integer indexes = jdbc.queryForObject("""
                select count(*) from pg_indexes where tablename = 'statement_event'
                  and indexname in ('statement_event_project_request_idx', 'statement_event_project_endpoint_idx')""",
                Integer.class);
        assertThat(indexes).isEqualTo(2);
    }
}
