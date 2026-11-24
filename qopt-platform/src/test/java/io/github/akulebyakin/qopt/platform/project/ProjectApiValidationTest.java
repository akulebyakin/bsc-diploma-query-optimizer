package io.github.akulebyakin.qopt.platform.project;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.AdditionalMatchers.aryEq;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;

import io.github.akulebyakin.qopt.platform.ingest.IngestConfig;
import io.github.akulebyakin.qopt.platform.ingest.IngestRepository;
import io.github.akulebyakin.qopt.platform.security.TestPlatformUsers;
import io.github.akulebyakin.qopt.platform.security.WebSliceSupport;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * Validation and error format of the project registration API (issue #118). The real {@link ProjectService} runs
 * its validation; only the repository (the database boundary) is mocked. Errors of this API are JSON objects with
 * one field {@code error}.
 */
// "test-admin-password" is a test-only value, not a real credential
@WebMvcTest(controllers = ProjectApiController.class,
        properties = {"qopt.admin.user=admin@example.org", "qopt.admin.password=test-admin-password"})
@Import({WebSliceSupport.class, IngestConfig.class, ProjectService.class})
class ProjectApiValidationTest {

    @Autowired
    MockMvc mvc;

    @MockitoBean
    ProjectRepository repository;

    @MockitoBean
    IngestRepository ingestRepository;

    private static MockHttpServletRequestBuilder register(String json) {
        return post("/api/v1/projects").with(csrf())
                .with(httpBasic(TestPlatformUsers.EMAIL, TestPlatformUsers.PASSWORD))
                .contentType(MediaType.APPLICATION_JSON).content(json);
    }

    @ParameterizedTest
    @ValueSource(strings = {"{\"name\":\"\"}", "{\"name\":\"   \"}", "{\"name\":null}", "{}"})
    void blankOrMissingNameIs400WithAnErrorField(String body) throws Exception {
        mvc.perform(register(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("Project name must have 1 to 100 characters"));
        verifyNoInteractions(repository);
    }

    @Test
    void nameOfOneHundredAndOneCharactersIs400() throws Exception {
        mvc.perform(register("{\"name\":\"" + "x".repeat(101) + "\"}")).andExpect(status().isBadRequest());
        verifyNoInteractions(repository);
    }

    @Test
    void nameOfOneHundredCharactersIsRegisteredTrimmedWithAOneTimeToken() throws Exception {
        String name = "y".repeat(100);
        when(repository.insert(eq(name), any(byte[].class), anyString(), isNull()))
                .thenReturn(new Project(7, name, Instant.parse("2026-11-24T10:00:00Z")));
        String body = mvc.perform(register("{\"name\":\"  " + name + "  \"}"))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", "/api/v1/projects/7"))
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.id").value(7))
                .andExpect(jsonPath("$.name").value(name))
                .andReturn().getResponse().getContentAsString();
        String token = com.jayway.jsonpath.JsonPath.read(body, "$.token");
        assertThat(ProjectTokens.isWellFormed(token)).isTrue();
        // only the digest and the last four characters are stored, never the token itself
        verify(repository).insert(eq(name), aryEq(ProjectTokens.sha256(token)),
                eq(token.substring(token.length() - 4)), isNull());
    }

    @Test
    void duplicateNameIs409WithAnErrorField() throws Exception {
        when(repository.insert(anyString(), any(byte[].class), anyString(), any()))
                .thenThrow(new DuplicateKeyException("project_name_lower_key"));
        mvc.perform(register("{\"name\":\"PetClinic\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").isString());
    }

    @Test
    void malformedJsonIs400() throws Exception {
        mvc.perform(register("{\"name\":")).andExpect(status().isBadRequest());
        verifyNoInteractions(repository);
    }

    @Test
    void wrongContentTypeIs415() throws Exception {
        mvc.perform(post("/api/v1/projects").with(csrf())
                        .with(httpBasic(TestPlatformUsers.EMAIL, TestPlatformUsers.PASSWORD))
                        .contentType(MediaType.TEXT_PLAIN).content("name=shop"))
                .andExpect(status().isUnsupportedMediaType());
        verifyNoInteractions(repository);
    }

    @Test
    void missingCsrfTokenIs403EvenForAnAdministrator() throws Exception {
        mvc.perform(post("/api/v1/projects").with(httpBasic(TestPlatformUsers.EMAIL, TestPlatformUsers.PASSWORD))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"shop\"}"))
                .andExpect(status().isForbidden());
        verifyNoInteractions(repository);
    }
}
