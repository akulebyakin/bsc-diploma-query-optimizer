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

import io.github.akulebyakin.qopt.api.config.CacheConfig;
import io.github.akulebyakin.qopt.api.testsupport.AbstractApiIT;
import io.github.akulebyakin.qopt.api.testsupport.ApiDatabase;
import io.github.akulebyakin.qopt.commons.observability.TraceReferences;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.cache.CacheManager;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.MediaType;

/**
 * {@code GET /api/v1/roles} end to end: controller, service, repository, migrated PostgreSQL (B6 acceptance) and the
 * Redis cache {@code roles} (B8, ADR 0022).
 */
class RolesApiIT extends AbstractApiIT {

    @Autowired
    CacheManager cacheManager;

    @Autowired
    StringRedisTemplate redis;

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
    void oneStatementWhenNotCachedAndNoneFromTheRedisCache() throws Exception {
        cacheManager.getCache(CacheConfig.ROLES).invalidate();
        assertThat(redis.keys("qopt:api:roles::*")).as("cache emptied").isEmpty();
        assertStatementCount(mvc, statements, get("/api/v1/roles"), 1).andExpect(status().isOk());
        assertThat(statements.count()).isEqualTo(1);

        assertStatementCount(mvc, statements, get("/api/v1/roles"), 0)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(4))
                .andExpect(jsonPath("$[3].code").value("ADMINISTRATOR"));
        assertThat(redis.keys("qopt:api:roles::*")).as("cache key with the service prefix (ADR 0022)").hasSize(1);
        assertThat(redis.getExpire("qopt:api:roles::SimpleKey []")).as("TTL in seconds").isPositive();
    }

    @Test
    void responseCarriesTheTraceId() throws Exception {
        mvc.perform(get("/api/v1/roles"))
                .andExpect(header().string(TraceReferences.TRACE_ID_HEADER,
                        org.hamcrest.Matchers.matchesPattern("[0-9a-f]{32}")));
    }
}
