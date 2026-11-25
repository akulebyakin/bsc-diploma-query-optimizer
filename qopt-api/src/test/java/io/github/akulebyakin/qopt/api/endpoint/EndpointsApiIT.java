package io.github.akulebyakin.qopt.api.endpoint;

import static io.github.akulebyakin.qopt.api.testsupport.StatementCounts.assertStatementCount;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;

import io.github.akulebyakin.qopt.api.testsupport.AbstractApiIT;
import io.github.akulebyakin.qopt.api.testsupport.ApiDatabase;
import io.github.akulebyakin.qopt.api.testsupport.SignedIn;
import io.github.akulebyakin.qopt.api.testsupport.TestAccounts;
import io.github.akulebyakin.qopt.commons.reference.PlatformRole;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

/** {@code GET /api/v1/projects/{projectId}/endpoints} end to end (B8). */
class EndpointsApiIT extends AbstractApiIT {

    static long viewer;

    final JdbcTemplate db = ApiDatabase.adminJdbc();

    @BeforeAll
    static void account() {
        viewer = TestAccounts.create("Erik Viewer", PlatformRole.DEVELOPER);
    }

    @Test
    void namesInAlphabeticalOrder() throws Exception {
        long project = db.queryForObject("SELECT id FROM project WHERE name = 'petclinic-demo'", Long.class);

        mvc.perform(get("/api/v1/projects/" + project + "/endpoints").with(SignedIn.as(viewer, PlatformRole.DBA)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").value(contains("GET /owners", "GET /owners/{ownerId}", "GET /vets.html",
                        "POST /owners/new")));
    }

    @Test
    void aProjectWithoutDataHasNoEndpoints() throws Exception {
        long project = db.queryForObject("SELECT id FROM project WHERE name = 'empty-project'", Long.class);

        mvc.perform(get("/api/v1/projects/" + project + "/endpoints").with(SignedIn.as(viewer, PlatformRole.DEVELOPER)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void sameNumberOfStatementsForOneAndForFiftyEndpoints() throws Exception {
        long project = db.queryForObject("INSERT INTO project (name, token_sha256) VALUES (?, sha256(?::bytea)) "
                + "RETURNING id", Long.class, "endpoints-" + UUID.randomUUID(), UUID.randomUUID().toString());
        db.update("INSERT INTO endpoint (project_id, name) VALUES (?, 'GET /a')", project);
        var request = get("/api/v1/projects/" + project + "/endpoints").with(SignedIn.as(viewer, PlatformRole.DEVELOPER));
        assertStatementCount(mvc, statements, request, 3).andExpect(jsonPath("$.length()").value(1));
        long one = statements.count();
        for (int i = 0; i < 49; i++) {
            db.update("INSERT INTO endpoint (project_id, name) VALUES (?, ?)", project, "GET /e" + i);
        }
        assertStatementCount(mvc, statements, request, 3).andExpect(jsonPath("$.length()").value(50));
        assertThat(statements.count()).isEqualTo(one);
    }

    @Test
    void anUnknownProjectIsNotFound() throws Exception {
        mvc.perform(get("/api/v1/projects/987654321/endpoints").with(SignedIn.as(viewer, PlatformRole.DEVELOPER)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
    }

    @Test
    void aUserWithoutRolesIsForbiddenAndAGuestUnauthenticated() throws Exception {
        mvc.perform(get("/api/v1/projects/1/endpoints").with(SignedIn.as(viewer)))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/projects/1/endpoints"))
                .andExpect(status().isUnauthorized());
    }
}
