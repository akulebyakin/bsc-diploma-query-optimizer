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
    void defaultProfileLoadsNoTestData() {
        // only the demo profile adds the location db/testdata (GitHub issue #50)
        assertThat(adminJdbc.queryForObject("SELECT count(*) FROM flyway_schema_history WHERE script LIKE '%test_data%'",
                Integer.class)).isZero();
        assertThat(adminJdbc.queryForObject("SELECT count(*) FROM user_account WHERE email LIKE '%@example.org'"
                + " AND lower(email) <> lower(?)", Integer.class, ADMIN_USER)).isZero();
        assertThat(adminJdbc.queryForObject("SELECT count(*) FROM role", Integer.class)).isEqualTo(4);
    }

    @Test
    void lookupIndexesExist() {
        Integer indexes = jdbc.queryForObject("""
                select count(*) from pg_indexes where tablename = 'statement_event'
                  and indexname in ('statement_event_project_request_idx', 'statement_event_endpoint_started_idx')""",
                Integer.class);
        assertThat(indexes).isEqualTo(2);
    }
}
