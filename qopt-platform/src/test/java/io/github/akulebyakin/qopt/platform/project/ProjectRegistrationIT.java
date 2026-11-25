package io.github.akulebyakin.qopt.platform.project;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

import io.github.akulebyakin.qopt.platform.testsupport.AbstractPostgresIT;
import io.github.akulebyakin.qopt.platform.testsupport.FormSignIn;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

/**
 * US7.1 registration in the platform: the key is shown once and only its digest is stored. Moved out of the former
 * platform IngestIT when the ingest endpoint moved to qopt-ingest (step B4); ingesting with the key is tested there.
 * Needs Docker.
 */
class ProjectRegistrationIT extends AbstractPostgresIT {

    @Test
    void registeredTokenIsStoredOnlyAsItsDigest() throws Exception {
        String token = registerProject("petclinic");
        long projectId = jdbc.queryForObject("SELECT id FROM project WHERE name = 'petclinic'", Long.class);
        byte[] digest = jdbc.queryForObject("SELECT token_sha256 FROM project WHERE id = ?", byte[].class, projectId);
        assertThat(digest).isEqualTo(ProjectTokens.sha256(token));
        assertThat(projectOfToken(token)).hasValue(projectId);
    }

    @Test
    void registrationPageShowsTokenOnceAndItIsStoredAsDigest() throws Exception {
        var session = FormSignIn.session(mvc, ADMIN_USER, ADMIN_PASSWORD);
        String page = mvc.perform(post("/projects").session(session).with(csrf())
                        .param("name", "ui-project"))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", org.hamcrest.Matchers.containsString("no-store")))
                .andReturn().getResponse().getContentAsString();
        Matcher m = Pattern.compile("id=\"access-key\"[^>]*value=\"([A-Za-z0-9_-]{43})\"").matcher(page);
        assertThat(m.find()).as("token field on the result page").isTrue();
        String token = m.group(1);

        String list = mvc.perform(get("/projects").session(session))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        assertThat(list).contains("ui-project").doesNotContain(token);

        assertThat(projectOfToken(token)).isPresent();
    }

    @Test
    void registrationRejectsDuplicateAndBlankNames() throws Exception {
        registerProject("petclinic");
        mvc.perform(post("/api/v1/projects").with(httpBasic(ADMIN_USER, ADMIN_PASSWORD)).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"name\": \"petclinic\"}"))
                .andExpect(status().isConflict());
        mvc.perform(post("/api/v1/projects").with(httpBasic(ADMIN_USER, ADMIN_PASSWORD)).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"name\": \"  \"}"))
                .andExpect(status().isBadRequest());
        // the page answers 409 with ERR-03, also for another letter case (issue #62)
        mvc.perform(post("/projects").session(FormSignIn.session(mvc, ADMIN_USER, ADMIN_PASSWORD)).with(csrf())
                        .param("name", "PetClinic"))
                .andExpect(status().isConflict());
        mvc.perform(post("/api/v1/projects").with(httpBasic(ADMIN_USER, ADMIN_PASSWORD)).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"name\": \"PETCLINIC\"}"))
                .andExpect(status().isConflict());
        assertThat(count("project")).isEqualTo(1);
    }

    @Test
    void registrationNeedsAdmin() throws Exception {
        mvc.perform(post("/api/v1/projects").with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"name\": \"x\"}"))
                .andExpect(status().isUnauthorized());
        mvc.perform(post("/api/v1/projects").with(httpBasic(ADMIN_USER, "wrong")).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"name\": \"x\"}"))
                .andExpect(status().isUnauthorized());
        assertThat(count("project")).isZero();
    }
}
