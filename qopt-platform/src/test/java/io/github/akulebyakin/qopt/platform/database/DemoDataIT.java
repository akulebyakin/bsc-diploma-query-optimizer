package io.github.akulebyakin.qopt.platform.database;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;

import io.github.akulebyakin.qopt.platform.testsupport.FormSignIn;
import io.github.akulebyakin.qopt.platform.testsupport.AbstractPostgresIT;
import tools.jackson.databind.json.JsonMapper;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

/**
 * Profile "demo" (GitHub issue #50): on an empty database the platform loads the synthetic test data after the
 * schema migrations, with the row counts printed by {@code docs/database/run_all.sh}, and shows them through the
 * signed-in UI and API. Uses its own database in the shared container (not the one of {@link AbstractPostgresIT}),
 * so other tests never see these rows. Needs Docker.
 */
@SpringBootTest(properties = {
        "qopt.admin.user=" + AbstractPostgresIT.ADMIN_USER,
        "qopt.admin.password=" + AbstractPostgresIT.ADMIN_PASSWORD,
        "qopt.maintenance.endpoint-stats-refresh-enabled=false"})
@AutoConfigureMockMvc
@ActiveProfiles("demo")
class DemoDataIT {

    static final String ADMIN_USER = AbstractPostgresIT.ADMIN_USER;
    static final String ADMIN_PASSWORD = AbstractPostgresIT.ADMIN_PASSWORD;
    static final String DEMO_URL = AbstractPostgresIT.createPlatformDatabase("qopt_demo");

    @DynamicPropertySource
    static void demoDatabase(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", () -> DEMO_URL);
        registry.add("spring.datasource.username", () -> AbstractPostgresIT.DB_APP_USER);
        registry.add("spring.datasource.password", () -> AbstractPostgresIT.DB_APP_PASSWORD);
        registry.add("spring.flyway.user", () -> AbstractPostgresIT.DB_ADMIN_USER);
        registry.add("spring.flyway.password", () -> AbstractPostgresIT.DB_ADMIN_PASSWORD);
    }

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    MockMvc mvc;

    @Autowired
    JsonMapper json;

    private int count(String table) {
        return jdbc.queryForObject("SELECT count(*) FROM " + table, Integer.class);
    }

    @Test
    void demoProfileLoadsTheDocumentedTestData() {
        assertThat(jdbc.queryForObject("SELECT current_database()", String.class)).isEqualTo("qopt_demo");
        assertThat(count("statement_event")).isEqualTo(1406);
        assertThat(count("problem")).isEqualTo(5);
        assertThat(count("recommendation")).isEqualTo(5);
        assertThat(count("verification_run")).isEqualTo(5);
        assertThat(count("verification_measurement")).isEqualTo(52);
        assertThat(count("project")).isEqualTo(3);
        // 6 seed users; the configured administrator is created as well (qopt.admin.create-if-missing)
        assertThat(jdbc.queryForObject("SELECT count(*) FROM user_account WHERE lower(email) <> lower(?)",
                Integer.class, ADMIN_USER)).isEqualTo(6);
        // the triggers fired while the data were loaded
        assertThat(count("recommendation_status_history")).isGreaterThan(5);
        assertThat(count("audit_log")).isGreaterThan(0);
        assertThat(jdbc.queryForObject("""
                SELECT count(*) FROM recommendation_status_history WHERE reason = 'verdict improves, CI below 1'""",
                Integer.class)).isEqualTo(1);
    }

    @Test
    void projectsProblemsAndRecommendationsAreShownToTheSignedInAdministrator() throws Exception {
        String page = mvc.perform(get("/projects").session(FormSignIn.session(mvc, ADMIN_USER, ADMIN_PASSWORD)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(page).contains("petclinic-demo", "orders-service", "empty-project");
        int problems = 0;
        int recommendations = 0;
        for (Long id : jdbc.queryForList("SELECT id FROM project", Long.class)) {
            String base = "/api/v1/projects/" + id;
            problems += json.readTree(mvc.perform(get(base + "/problems").with(httpBasic(ADMIN_USER, ADMIN_PASSWORD)))
                    .andExpect(status().isOk()).andReturn().getResponse().getContentAsString()).size();
            recommendations += json.readTree(mvc.perform(get(base + "/recommendations")
                            .with(httpBasic(ADMIN_USER, ADMIN_PASSWORD)))
                    .andExpect(status().isOk()).andReturn().getResponse().getContentAsString()).size();
        }
        assertThat(problems).isEqualTo(5);
        assertThat(recommendations).isEqualTo(5);
    }

    @Test
    void testDataAreAMigrationOfTheDemoLocationOnly() {
        List<String> scripts = AbstractPostgresIT.adminJdbcFor(DEMO_URL).queryForList(
                "SELECT script FROM flyway_schema_history WHERE type = 'SQL' ORDER BY installed_rank", String.class);
        assertThat(scripts).endsWith("R__reference_data.sql", "R__test_data.sql");
    }
}
