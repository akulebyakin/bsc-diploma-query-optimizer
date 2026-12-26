package io.github.akulebyakin.qopt.api.problemtype;

import static io.github.akulebyakin.qopt.api.testsupport.StatementCounts.assertStatementCount;
import static org.hamcrest.Matchers.hasItems;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import io.github.akulebyakin.qopt.api.testsupport.AbstractApiIT;
import io.github.akulebyakin.qopt.commons.reference.ProblemType;

import org.junit.jupiter.api.Test;

/** {@code GET /api/v1/problem-types} without a sign-in (ADR 0084). */
class ProblemTypesApiIT extends AbstractApiIT {

    @Test
    void aGuestReadsTheWholeCatalogueWithoutAStatement() throws Exception {
        assertStatementCount(mvc, statements, get("/api/v1/problem-types"), 0)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(ProblemType.values().length))
                .andExpect(jsonPath("$[*].type").value(hasItems("N_PLUS_ONE", "OPEN_SESSION_IN_VIEW")))
                .andExpect(jsonPath("$[0].now.bars.length()").value(11));
    }
}
