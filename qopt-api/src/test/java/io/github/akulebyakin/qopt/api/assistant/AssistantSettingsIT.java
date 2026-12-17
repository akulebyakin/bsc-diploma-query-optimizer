package io.github.akulebyakin.qopt.api.assistant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.util.Map;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.akulebyakin.qopt.api.testsupport.AbstractApiIT;
import io.github.akulebyakin.qopt.api.testsupport.ApiDatabase;
import io.github.akulebyakin.qopt.api.testsupport.ProblemFixtures;
import io.github.akulebyakin.qopt.api.testsupport.ProblemFixtures.Project;
import io.github.akulebyakin.qopt.api.testsupport.SignedIn;
import io.github.akulebyakin.qopt.commons.reference.PlatformRole;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

/**
 * Models chosen in the web interface (ADR 0054) through the whole service: an administrator switches an assistant on
 * that the environment leaves off, the next message uses the saved model, the key is stored encrypted and never
 * returned, and removing the model gives the slot back to the environment. Scripted models, no provider.
 */
@SpringBootTest(properties = {"qopt.assistant.chat.enabled=false",
        "qopt.assistant.settings-secret=testtesttesttesttesttest"})
@AutoConfigureMockMvc
@Import(ScriptedModels.class)
class AssistantSettingsIT {

    static final ProblemFixtures FIXTURES = new ProblemFixtures();
    static final ObjectMapper JSON = new ObjectMapper();
    static final String KEY = "test-test-test-test";
    static final JdbcTemplate DB = ApiDatabase.adminJdbc();

    @Autowired
    MockMvc mvc;

    static long admin;
    static long developer;
    static Project project;

    @DynamicPropertySource
    static void environment(DynamicPropertyRegistry registry) {
        AbstractApiIT.register(registry);
    }

    @BeforeAll
    static void data() {
        DB.update("DELETE FROM assistant_model_setting");
        admin = FIXTURES.user("Ada Settings", "ADMINISTRATOR");
        developer = FIXTURES.user("Dev Settings", "DEVELOPER");
        project = FIXTURES.project("DONE");
    }

    @AfterAll
    static void clean() {
        // other contexts share the database; their models come from their own properties
        DB.update("DELETE FROM assistant_model_setting");
    }

    static RequestPostProcessor asAdmin() {
        return SignedIn.as(admin, PlatformRole.ADMINISTRATOR);
    }

    static RequestPostProcessor asDeveloper() {
        return SignedIn.as(developer, PlatformRole.DEVELOPER);
    }

    String body(Map<String, Object> fields) throws Exception {
        return JSON.writeValueAsString(fields);
    }

    JsonNode savePrimary(Map<String, Object> fields, int expected) throws Exception {
        String content = mvc.perform(put("/api/v1/assistant/settings/primary").with(asAdmin())
                        .with(SignedIn.csrfToken()).contentType(MediaType.APPLICATION_JSON).content(body(fields)))
                .andExpect(status().is(expected)).andReturn().getResponse()
                .getContentAsString(StandardCharsets.UTF_8);
        assertThat(content).doesNotContain(KEY).doesNotContain(KEY);
        return JSON.readTree(content);
    }

    @Test
    void anAdministratorSwitchesTheAssistantOnUsesItAndGivesTheSlotBack() throws Exception {
        mvc.perform(get("/api/v1/assistant/settings").with(asDeveloper())).andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/assistant/settings").with(asAdmin())).andExpect(status().isOk())
                .andExpect(jsonPath("$.enabled").value(false))
                .andExpect(jsonPath("$.keysCanBeStored").value(true))
                .andExpect(jsonPath("$.models[0].source").value("NONE"))
                .andExpect(jsonPath("$.providers[0].code").value("OPENAI"));
        mvc.perform(get("/api/v1/assistant").with(asDeveloper())).andExpect(status().isNotFound());

        String test = mvc.perform(post("/api/v1/assistant/settings/primary/test").with(asAdmin())
                        .with(SignedIn.csrfToken()).contentType(MediaType.APPLICATION_JSON)
                        .content(body(Map.of("provider", "OPENAI", "model", "scripted-saved", "apiKey", KEY))))
                .andExpect(status().isOk()).andExpect(jsonPath("$.ok").value(true))
                .andReturn().getResponse().getContentAsString();
        assertThat(test).doesNotContain(KEY);
        assertThat(DB.queryForObject("SELECT count(*) FROM assistant_model_setting", Long.class))
                .as("a test saves nothing").isZero();

        JsonNode saved = savePrimary(Map.of("provider", "OPENAI", "model", "scripted-saved", "apiKey", KEY,
                "inputUsdPerMillion", 0.4, "outputUsdPerMillion", 1.6), 200);
        assertThat(saved.path("enabled").asBoolean()).isTrue();
        JsonNode primary = saved.path("models").path(0);
        assertThat(primary.path("source").asText()).isEqualTo("APPLICATION");
        assertThat(primary.path("baseUrl").asText()).isEqualTo("https://api.openai.com/v1");
        assertThat(primary.path("keyHint").asText()).isEqualTo(KEY.substring(KEY.length() - 4));
        assertThat(primary.has("apiKey")).isFalse();
        byte[] stored = DB.queryForObject("SELECT api_key_encrypted FROM assistant_model_setting WHERE slot = "
                + "'PRIMARY'", byte[].class);
        assertThat(new String(stored, StandardCharsets.ISO_8859_1)).doesNotContain(KEY);
        assertThat(DB.queryForObject("SELECT updated_by_user_id FROM assistant_model_setting", Long.class))
                .isEqualTo(admin);

        mvc.perform(get("/api/v1/assistant").with(asDeveloper())).andExpect(status().isOk())
                .andExpect(jsonPath("$.model").value("scripted-saved"));
        String conversation = JSON.readTree(mvc.perform(
                        post("/api/v1/projects/" + project.id() + "/assistant/conversations").with(asDeveloper())
                                .with(SignedIn.csrfToken()).contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString()).path("id").asText();
        mvc.perform(post("/api/v1/assistant/conversations/" + conversation + "/messages").with(asDeveloper())
                        .with(SignedIn.csrfToken()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"text\":\"What is a seq scan?\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.answer.sources.model").value("scripted-saved"));

        // another provider needs its own key; the same provider keeps the stored one
        savePrimary(Map.of("provider", "ANTHROPIC", "model", "scripted-other"), 422);
        JsonNode kept = savePrimary(Map.of("provider", "OPENAI", "model", "scripted-renamed"), 200);
        assertThat(kept.path("models").path(0).path("keyHint").asText()).isEqualTo(KEY.substring(KEY.length() - 4));
        savePrimary(Map.of("provider", "OPENAI", "model", "has space"), 422);
        savePrimary(Map.of("provider", "CUSTOM", "model", "local"), 422);

        mvc.perform(delete("/api/v1/assistant/settings/primary").with(asAdmin()).with(SignedIn.csrfToken()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.enabled").value(false))
                .andExpect(jsonPath("$.models[0].source").value("NONE"));
        mvc.perform(get("/api/v1/assistant").with(asDeveloper())).andExpect(status().isNotFound());
        mvc.perform(delete("/api/v1/assistant/settings/other").with(asAdmin()).with(SignedIn.csrfToken()))
                .andExpect(status().isUnprocessableContent());
    }
}
