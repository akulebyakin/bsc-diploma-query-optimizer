package io.github.akulebyakin.qopt.api.security;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.akulebyakin.qopt.api.error.ProblemFactory;
import io.micrometer.tracing.Tracer;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.support.StaticListableBeanFactory;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.InsufficientAuthenticationException;
import tools.jackson.databind.json.JsonMapper;

class ProblemSecurityHandlersTest {

    private final ProblemSecurityHandlers handlers = new ProblemSecurityHandlers(
            new ProblemFactory(new StaticListableBeanFactory().getBeanProvider(Tracer.class)), JsonMapper.builder().build());

    @Test
    void missingAuthenticationIs401ProblemJson() throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();

        handlers.commence(new MockHttpServletRequest(), response, new InsufficientAuthenticationException("none"));

        assertThat(response.getStatus()).isEqualTo(401);
        assertThat(response.getContentType()).isEqualTo("application/problem+json");
        assertThat(response.getContentAsString()).contains("\"status\":401", "\"code\":\"UNAUTHENTICATED\"",
                "\"title\":\"Unauthorized\"", "\"reference\":").doesNotContain("none");
    }

    @Test
    void accessDeniedIs403ProblemJson() throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();

        handlers.handle(new MockHttpServletRequest(), response, new AccessDeniedException("role missing"));

        assertThat(response.getStatus()).isEqualTo(403);
        assertThat(response.getContentAsString()).contains("\"code\":\"FORBIDDEN\"").doesNotContain("role missing");
    }

    @Test
    void aRefusedAccountGetsItsOwnCodeAndStatus() throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();

        handlers.commence(new MockHttpServletRequest(), response, new AccountRefusedException(
                io.github.akulebyakin.qopt.commons.error.ErrorCode.ACCOUNT_DEACTIVATED, "deactivated", null));

        org.assertj.core.api.Assertions.assertThat(response.getStatus()).isEqualTo(403);
        org.assertj.core.api.Assertions.assertThat(response.getContentAsString())
                .contains("\"code\":\"ACCOUNT_DEACTIVATED\"").doesNotContain("deactivated\"");
    }
}
