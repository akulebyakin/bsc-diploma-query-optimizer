package io.github.akulebyakin.qopt.platform.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;

import java.util.ArrayList;
import java.util.List;
import java.util.OptionalLong;
import java.util.Set;

import io.github.akulebyakin.qopt.platform.analysis.AnalysisRepository;
import io.github.akulebyakin.qopt.platform.analysis.AnalysisService;
import io.github.akulebyakin.qopt.platform.analysis.ProblemBrowser;
import io.github.akulebyakin.qopt.platform.ingest.IngestConfig;
import io.github.akulebyakin.qopt.platform.ingest.IngestRepository;
import io.github.akulebyakin.qopt.platform.project.ProjectService;
import io.github.akulebyakin.qopt.platform.security.UserAdminService;
import io.github.akulebyakin.qopt.platform.verification.SnapshotService;
import io.github.akulebyakin.qopt.platform.verification.VerificationService;
import io.github.akulebyakin.qopt.protocol.Protocol;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpMethod;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.servlet.mvc.method.RequestMappingInfo;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;
import org.springframework.web.util.pattern.PathPattern;

/**
 * NFR5: every mapped endpoint requires credentials. All controllers are loaded and every request mapping is
 * called without credentials: API endpoints must answer 401 (the ingest endpoint without a project token), web pages
 * must send the guest to the sign-in page SCR-01 (ADR 0009). Requests carry a valid CSRF token so that the check
 * reaches authentication instead of stopping at CSRF (403).
 */
// "test-admin-password" is a test-only value, not a real credential
@WebMvcTest(properties = {"qopt.admin.user=admin@example.org", "qopt.admin.password=test-admin-password"})
@Import({WebSliceSupport.class, IngestConfig.class})
class EndpointSecurityTest {

    private static final String PROJECT_TOKEN = "A".repeat(43);

    @Autowired
    MockMvc mvc;

    @Autowired
    @Qualifier("requestMappingHandlerMapping")
    RequestMappingHandlerMapping mappings;

    @MockitoBean
    ProjectService projects;

    @MockitoBean
    IngestRepository ingestRepository;

    @MockitoBean
    SnapshotService snapshotService;

    @MockitoBean
    UserAdminService userAdminService;

    @MockitoBean
    VerificationService verificationService;

    @MockitoBean
    AnalysisService analysisService;

    @MockitoBean
    AnalysisRepository analysisRepository;

    @MockitoBean
    ProblemBrowser problemBrowser;

    record Endpoint(HttpMethod method, String path) {
    }

    List<Endpoint> mappedEndpoints() {
        List<Endpoint> endpoints = new ArrayList<>();
        for (RequestMappingInfo info : mappings.getHandlerMethods().keySet()) {
            Set<RequestMethod> methods = info.getMethodsCondition().getMethods();
            for (PathPattern pattern : info.getPathPatternsCondition().getPatterns()) {
                String path = pattern.getPatternString().replaceAll("\\{[^}]+}", "1");
                if (methods.isEmpty()) {
                    endpoints.add(new Endpoint(HttpMethod.GET, path));
                    endpoints.add(new Endpoint(HttpMethod.POST, path));
                } else {
                    methods.forEach(m -> endpoints.add(new Endpoint(HttpMethod.valueOf(m.name()), path)));
                }
            }
        }
        return endpoints;
    }

    private static boolean isApi(Endpoint e) {
        return e.path().startsWith("/api/");
    }

    private static boolean isPublic(Endpoint e) {
        return e.path().equals("/login");
    }

    private MockHttpServletRequestBuilder call(Endpoint e) {
        return request(e.method(), e.path()).contentType("application/json").content("{}");
    }

    @Test
    void mappingsCoverTheKnownEndpoints() {
        assertThat(mappedEndpoints()).contains(
                new Endpoint(HttpMethod.GET, "/"),
                new Endpoint(HttpMethod.GET, "/login"),
                new Endpoint(HttpMethod.GET, "/projects"),
                new Endpoint(HttpMethod.GET, "/projects/1/select"),
                new Endpoint(HttpMethod.POST, "/projects"),
                new Endpoint(HttpMethod.POST, "/api/v1/projects"),
                new Endpoint(HttpMethod.POST, "/api/v1/projects/1/analysis"),
                new Endpoint(HttpMethod.GET, "/api/v1/projects/1/analysis"),
                new Endpoint(HttpMethod.GET, "/api/v1/projects/1/problems"),
                new Endpoint(HttpMethod.GET, "/api/v1/projects/1/recommendations"),
                new Endpoint(HttpMethod.POST, Protocol.INGEST_PATH));
    }

    @Test
    void everyEndpointRequiresSignInWithoutCredentials() throws Exception {
        for (Endpoint e : mappedEndpoints()) {
            if (isPublic(e)) {
                continue;
            }
            var response = mvc.perform(call(e).with(csrf())).andReturn().getResponse();
            if (isApi(e)) {
                assertThat(response.getStatus()).as("%s %s without credentials", e.method(), e.path()).isEqualTo(401);
            } else {
                assertThat(response.getStatus()).as("%s %s without credentials", e.method(), e.path()).isEqualTo(302);
                assertThat(response.getRedirectedUrl()).as("%s %s redirect", e.method(), e.path())
                        .startsWith("/login");
            }
        }
        verifyNoInteractions(projects, ingestRepository, analysisService, analysisRepository, problemBrowser,
                verificationService);
    }

    @Test
    void adminEndpointsRejectWrongPasswordAndProjectTokens() throws Exception {
        when(projects.authenticate(any())).thenReturn(OptionalLong.of(1));
        for (Endpoint e : mappedEndpoints()) {
            if (e.path().equals(Protocol.INGEST_PATH) || isPublic(e)) {
                continue;
            }
            // web pages ignore HTTP Basic and bearer headers altogether: the guest is sent to SCR-01
            int expected = isApi(e) ? 401 : 302;
            int wrongPassword = mvc.perform(call(e).with(csrf()).with(httpBasic("admin@example.org", "wrong")))
                    .andReturn().getResponse().getStatus();
            assertThat(wrongPassword).as("%s %s with a wrong password", e.method(), e.path()).isEqualTo(expected);
            int bearer = mvc.perform(call(e).with(csrf()).header("Authorization", "Bearer " + PROJECT_TOKEN))
                    .andReturn().getResponse().getStatus();
            assertThat(bearer).as("%s %s with a project token", e.method(), e.path()).isEqualTo(expected);
        }
    }

    @Test
    void ingestIs401WithoutTokenEvenWithAdminCredentials() throws Exception {
        Endpoint ingest = new Endpoint(HttpMethod.POST, Protocol.INGEST_PATH);
        assertThat(mvc.perform(call(ingest)).andReturn().getResponse().getStatus()).isEqualTo(401);
        assertThat(mvc.perform(call(ingest).with(httpBasic("admin@example.org", "test-admin-password")))
                .andReturn().getResponse().getStatus()).isEqualTo(401);
        verifyNoInteractions(ingestRepository);
    }
}
