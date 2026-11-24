package io.github.akulebyakin.qopt.platform.analysis;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.Optional;

import io.github.akulebyakin.qopt.platform.ingest.IngestConfig;
import io.github.akulebyakin.qopt.platform.ingest.IngestRepository;
import io.github.akulebyakin.qopt.platform.project.ProjectService;
import io.github.akulebyakin.qopt.platform.security.TestPlatformUsers;
import io.github.akulebyakin.qopt.platform.security.WebSliceSupport;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * Query parameter validation and not-found answers of the analysis API (issue #118). The repository and the
 * analysis service (database boundary) are mocked; the controller's own checks run.
 */
// "test-admin-password" is a test-only value, not a real credential
@WebMvcTest(controllers = AnalysisController.class,
        properties = {"qopt.admin.user=admin@example.org", "qopt.admin.password=test-admin-password"})
@Import({WebSliceSupport.class, IngestConfig.class})
class AnalysisApiValidationTest {

    @Autowired
    MockMvc mvc;

    @MockitoBean
    AnalysisService service;

    @MockitoBean
    AnalysisRepository repository;

    @MockitoBean
    ProjectService projects;

    @MockitoBean
    IngestRepository ingestRepository;

    private MockHttpServletResponse call(MockHttpServletRequestBuilder b) throws Exception {
        return mvc.perform(b.with(httpBasic(TestPlatformUsers.EMAIL, TestPlatformUsers.PASSWORD)))
                .andReturn().getResponse();
    }

    @ParameterizedTest(name = "{0}={1} -> {2}")
    @CsvSource({
            "type, n_plus_one, N_PLUS_ONE",
            "type, FULL_SCAN, FULL_SCAN",
            "status, not_detected, NOT_DETECTED",
            "status, Open, OPEN"})
    void problemFiltersAreCaseInsensitive(String name, String value, String expected) throws Exception {
        when(repository.projectExists(1)).thenReturn(true);
        assertThat(call(get("/api/v1/projects/1/problems").param(name, value)).getStatus()).isEqualTo(200);
        if (name.equals("type")) {
            verify(repository).problems(1, null, expected, null);
        } else {
            verify(repository).problems(1, null, null, expected);
        }
    }

    @ParameterizedTest(name = "{0}={1}")
    @CsvSource({"type, SLOW_QUERY", "type, n+1", "status, CLOSED"})
    void unknownProblemFilterIs400AndNotQueried(String name, String value) throws Exception {
        when(repository.projectExists(1)).thenReturn(true);
        MockHttpServletResponse r = call(get("/api/v1/projects/1/problems").param(name, value));
        assertThat(r.getStatus()).isEqualTo(400);
        assertThat(r.getErrorMessage()).isEqualTo("unknown " + name);
        verify(repository, never()).problems(anyLong(), any(), any(), any());
    }

    @Test
    void blankFilterMeansNoFilter() throws Exception {
        when(repository.projectExists(1)).thenReturn(true);
        assertThat(call(get("/api/v1/projects/1/problems").param("type", " ")).getStatus()).isEqualTo(200);
        verify(repository).problems(1, null, null, null);
    }

    @ParameterizedTest
    @CsvSource({"kind, QUERY_REWRITE", "status, VERIFIED", "kind, index"})
    void recommendationFiltersOutsideTheApiAreRejected(String name, String value) throws Exception {
        when(repository.projectExists(1)).thenReturn(true);
        assertThat(call(get("/api/v1/projects/1/recommendations").param(name, value)).getStatus()).isEqualTo(400);
        verify(repository, never()).recommendations(anyLong(), any(), any(), any());
    }

    @Test
    void recommendationsOfOneProblemAndKind() throws Exception {
        when(repository.projectExists(1)).thenReturn(true);
        when(repository.recommendations(1, 5L, "CREATE_INDEX", "UNVERIFIED")).thenReturn(List.of());
        assertThat(call(get("/api/v1/projects/1/recommendations").param("problemId", "5")
                .param("kind", "create_index").param("status", "unverified")).getContentAsString()).isEqualTo("[]");
    }

    @Test
    void nonNumericProblemIdIs400() throws Exception {
        when(repository.projectExists(1)).thenReturn(true);
        assertThat(call(get("/api/v1/projects/1/recommendations").param("problemId", "five")).getStatus())
                .isEqualTo(400);
    }

    @Test
    void unknownProjectIs404OnEveryReadEndpoint() throws Exception {
        when(repository.projectExists(anyLong())).thenReturn(false);
        for (String path : List.of("analysis", "problems", "recommendations")) {
            MockHttpServletResponse r = call(get("/api/v1/projects/99/" + path));
            assertThat(r.getStatus()).as(path).isEqualTo(404);
            assertThat(r.getErrorMessage()).as(path).isEqualTo("unknown project");
        }
        verify(repository, never()).problems(anyLong(), isNull(), isNull(), isNull());
    }

    @Test
    void projectWithoutAnalysisIs404WithItsReason() throws Exception {
        when(repository.projectExists(1)).thenReturn(true);
        when(repository.latestRun(1)).thenReturn(Optional.empty());
        MockHttpServletResponse r = call(get("/api/v1/projects/1/analysis"));
        assertThat(r.getStatus()).isEqualTo(404);
        assertThat(r.getErrorMessage()).isEqualTo("no analysis yet");
    }

    @Test
    void runningAnalysisOfAnUnknownProjectIs404() throws Exception {
        when(service.analyze(99)).thenReturn(Optional.empty());
        assertThat(call(post("/api/v1/projects/99/analysis").with(csrf())).getStatus()).isEqualTo(404);
    }

    @Test
    void nonNumericProjectIdIs400() throws Exception {
        assertThat(call(get("/api/v1/projects/abc/problems")).getStatus()).isEqualTo(400);
    }
}
