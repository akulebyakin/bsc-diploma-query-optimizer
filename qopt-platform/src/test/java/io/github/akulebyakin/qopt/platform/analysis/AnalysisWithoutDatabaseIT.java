package io.github.akulebyakin.qopt.platform.analysis;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;

import io.github.akulebyakin.qopt.platform.testsupport.AbstractPostgresIT;

import org.junit.jupiter.api.Test;

/** Without {@code qopt.analysis.jdbc-url}, US2.1 and US3.2 still run; US2.2 and US3.1 are skipped and say so. */
class AnalysisWithoutDatabaseIT extends AbstractPostgresIT {

    @Test
    void fullScanAnalysisIsSkippedAndNPlusOneStillFound() throws Exception {
        String token = registerProject("petclinic");
        SpikeBatches s = SpikeBatches.start();
        ingest(token, SpikeBatches.ownerList(s, "req-abc", 3, 3, 3, 3, 2)).andExpect(status().isAccepted());
        long projectId = jdbc.queryForObject("SELECT id FROM project", Long.class);
        String base = "/api/v1/projects/" + projectId;

        mvc.perform(get(base + "/analysis").with(httpBasic(ADMIN_USER, ADMIN_PASSWORD)))
                .andExpect(status().isNotFound());
        mvc.perform(post(base + "/analysis").with(httpBasic(ADMIN_USER, ADMIN_PASSWORD)).with(csrf()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fullScanStatus").value("SKIPPED"))
                .andExpect(jsonPath("$.fullScanNote", containsString("no analysis database configured")))
                .andExpect(jsonPath("$.plansExplained").value(0))
                .andExpect(jsonPath("$.nPlusOneProblems").value(1))
                .andExpect(jsonPath("$.fullScanProblems").value(0));

        mvc.perform(get(base + "/recommendations").with(httpBasic(ADMIN_USER, ADMIN_PASSWORD)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].kind").value("N_PLUS_ONE_FIX"))
                // parent table from the parent statement, no catalog to look for a missing foreign key index
                .andExpect(jsonPath("$[0].parentTable").value("pets"))
                .andExpect(jsonPath("$[0].indexDdl").value(nullValue()))
                .andExpect(jsonPath("$[0].afterSqlTemplate", containsString("v1_0.pet_id in ({ids})")));
    }
}
