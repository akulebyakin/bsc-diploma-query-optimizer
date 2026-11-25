package io.github.akulebyakin.qopt.api.role;

import static io.github.akulebyakin.qopt.api.testsupport.StatementCounts.assertStatementCount;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.Map;

import io.github.akulebyakin.qopt.api.testsupport.AbstractApiIT;
import io.github.akulebyakin.qopt.api.testsupport.ApiDatabase;
import io.github.akulebyakin.qopt.commons.observability.TraceReferences;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

/** {@code GET /api/v1/roles} end to end: controller, service, repository, migrated PostgreSQL (B6 acceptance). */
class RolesApiIT extends AbstractApiIT {

    @Test
    void returnsTheFourRolesFromTheDatabaseInOrderOfRights() throws Exception {
        mvc.perform(get("/api/v1/roles").accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.length()").value(4))
                .andExpect(jsonPath("$[*].code").value(org.hamcrest.Matchers.contains(
                        "DEVELOPER", "TECH_LEAD", "DBA", "ADMINISTRATOR")));
    }

    @Test
    void namesAndDescriptionsComeFromTheReferenceTable() throws Exception {
        List<Map<String, Object>> rows = ApiDatabase.adminJdbc()
                .queryForList("SELECT code, name, description FROM role WHERE code = 'DBA'");
        assertThat(rows).hasSize(1);

        mvc.perform(get("/api/v1/roles"))
                .andExpect(jsonPath("$[2].code").value("DBA"))
                .andExpect(jsonPath("$[2].name").value(rows.getFirst().get("name")))
                .andExpect(jsonPath("$[2].description").value(rows.getFirst().get("description")));
    }

    @Test
    void oneStatementPerRequest() throws Exception {
        assertStatementCount(mvc, statements, get("/api/v1/roles"), 1).andExpect(status().isOk());
        assertThat(statements.count()).isEqualTo(1);
    }

    @Test
    void responseCarriesTheTraceId() throws Exception {
        mvc.perform(get("/api/v1/roles"))
                .andExpect(header().string(TraceReferences.TRACE_ID_HEADER,
                        org.hamcrest.Matchers.matchesPattern("[0-9a-f]{32}")));
    }
}
