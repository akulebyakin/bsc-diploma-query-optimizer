package io.github.akulebyakin.qopt.api.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.cookie;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;

import io.github.akulebyakin.qopt.api.testsupport.AbstractApiIT;
import io.github.akulebyakin.qopt.api.testsupport.SignedIn;
import io.github.akulebyakin.qopt.commons.observability.TraceReferences;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.web.server.LocalManagementPort;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.RequestBuilder;

/**
 * Refusals for guests (ADR 0019): only {@code GET /api/v1/roles}, {@code GET /api/v1/session} and the management
 * endpoints are open; any other request gets 401 {@code UNAUTHENTICATED} as Problem Details, the API documentation
 * sends the browser to the Keycloak sign-in, and a state-changing request without CSRF token gets 403
 * {@code FORBIDDEN}. The management endpoints are served on their own port.
 */
class SecurityIT extends AbstractApiIT {

    @LocalServerPort
    int serverPort;

    @LocalManagementPort
    int managementPort;

    private final HttpClient http = HttpClient.newHttpClient();

    @ParameterizedTest
    @ValueSource(strings = {"/api/v1/projects", "/api/v1/users", "/api/v1/problems/1", "/actuator/health",
            "/anything", "/logout"})
    void everyOtherGetIsRefusedWithProblemDetails(String path) throws Exception {
        expectUnauthenticated(get(path));
    }

    @Test
    void aGuestSessionIsNoContentAndCreatesNoSession() throws Exception {
        mvc.perform(get("/api/v1/session"))
                .andExpect(status().isNoContent())
                .andExpect(cookie().doesNotExist("SESSION"))
                .andExpect(cookie().exists("XSRF-TOKEN"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"/v3/api-docs", "/swagger-ui.html", "/api-docs/openapi.yaml"})
    void theApiDocumentationSendsAGuestToTheSignIn(String path) throws Exception {
        mvc.perform(get(path))
                .andExpect(status().isFound())
                .andExpect(redirectedUrl(SecurityConfig.SIGN_IN_PATH));
    }

    @Test
    void otherMethodsOnTheOpenPathAreRefused() throws Exception {
        expectUnauthenticated(post("/api/v1/roles").with(SignedIn.csrfToken()).contentType(MediaType.APPLICATION_JSON)
                .content("{}"));
        expectUnauthenticated(delete("/api/v1/roles").with(SignedIn.csrfToken()));
    }

    @Test
    void stateChangingRequestsWithoutCsrfTokenAreForbidden() throws Exception {
        expectRefused(post("/api/v1/roles").contentType(MediaType.APPLICATION_JSON).content("{}"), 403, "FORBIDDEN",
                "Forbidden");
        expectRefused(post("/logout"), 403, "FORBIDDEN", "Forbidden");
    }

    @Test
    void aWrongCsrfTokenIsForbidden() throws Exception {
        expectRefused(post("/api/v1/projects").header("X-XSRF-TOKEN", "wrong")
                .cookie(new jakarta.servlet.http.Cookie("XSRF-TOKEN", "right"))
                .contentType(MediaType.APPLICATION_JSON).content("{}"), 403, "FORBIDDEN", "Forbidden");
    }

    private void expectUnauthenticated(RequestBuilder request) throws Exception {
        expectRefused(request, 401, "UNAUTHENTICATED", "Unauthorized");
    }

    private void expectRefused(RequestBuilder request, int status, String code, String title) throws Exception {
        mvc.perform(request)
                .andExpect(status().is(status))
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(status))
                .andExpect(jsonPath("$.code").value(code))
                .andExpect(jsonPath("$.title").value(title))
                .andExpect(jsonPath("$.detail").doesNotExist())
                .andExpect(jsonPath("$.reference").value(org.hamcrest.Matchers.matchesPattern("[0-9A-F]{4}-[0-9A-F]{4}")))
                .andExpect(header().exists(TraceReferences.TRACE_ID_HEADER));
    }

    @Test
    void refusedRequestOverHttpHasTheProblemAndTheTraceIdHeader() throws Exception {
        HttpResponse<String> response = send(serverPort, "/api/v1/projects");

        assertThat(response.statusCode()).isEqualTo(401);
        assertThat(response.headers().firstValue("Content-Type")).hasValueSatisfying(
                type -> assertThat(type).startsWith(MediaType.APPLICATION_PROBLEM_JSON_VALUE));
        String traceId = response.headers().firstValue(TraceReferences.TRACE_ID_HEADER).orElseThrow();
        assertThat(traceId).matches("[0-9a-f]{32}");
        String reference = TraceReferences.shortReference(traceId).orElseThrow();
        assertThat(response.body()).contains("\"code\":\"UNAUTHENTICATED\"", "\"reference\":\"" + reference + "\"");
    }

    @Test
    void rolesAreServedOverHttp() throws Exception {
        HttpResponse<String> response = send(serverPort, "/api/v1/roles");

        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.body()).contains("\"code\":\"ADMINISTRATOR\"");
    }

    @Test
    void healthInfoAndPrometheusAreOpenOnTheManagementPort() throws Exception {
        send(serverPort, "/api/v1/roles");

        assertThat(send(managementPort, "/actuator/health").statusCode()).isEqualTo(200);
        assertThat(send(managementPort, "/actuator/health/liveness").statusCode()).isEqualTo(200);
        assertThat(send(managementPort, "/actuator/info").statusCode()).isEqualTo(200);
        HttpResponse<String> prometheus = send(managementPort, "/actuator/prometheus");
        assertThat(prometheus.statusCode()).isEqualTo(200);
        // percentile histogram of the request timer (docs/backend/observability.md section 9)
        assertThat(prometheus.body()).contains("http_server_requests_seconds_bucket", "uri=\"/api/v1/roles\"");
    }

    @Test
    void otherActuatorEndpointsAreNotExposed() throws Exception {
        assertThat(send(managementPort, "/actuator/env").statusCode()).isIn(401, 404);
        assertThat(send(managementPort, "/actuator/beans").statusCode()).isIn(401, 404);
    }

    @Test
    void actuatorIsNotServedOnTheApplicationPort() throws Exception {
        assertThat(send(serverPort, "/actuator/health").statusCode()).isEqualTo(401);
    }

    private HttpResponse<String> send(int port, String path) throws Exception {
        return http.send(HttpRequest.newBuilder(URI.create("http://localhost:" + port + path)).GET().build(),
                HttpResponse.BodyHandlers.ofString());
    }
}
