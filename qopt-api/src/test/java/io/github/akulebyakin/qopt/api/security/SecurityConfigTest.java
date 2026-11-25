package io.github.akulebyakin.qopt.api.security;

import org.junit.jupiter.api.Test;

import org.springframework.mock.web.MockHttpServletRequest;

import static org.assertj.core.api.Assertions.assertThat;

class SecurityConfigTest {

    @Test
    void onlyRequestsWithABearerTokenGoToTheBearerChain() {
        assertThat(SecurityConfig.hasBearerToken(request("Bearer abc"))).isTrue();
        assertThat(SecurityConfig.hasBearerToken(request("bearer abc"))).isTrue();
        assertThat(SecurityConfig.hasBearerToken(request("Basic abc"))).isFalse();
        assertThat(SecurityConfig.hasBearerToken(request("Bear"))).isFalse();
        assertThat(SecurityConfig.hasBearerToken(new MockHttpServletRequest())).isFalse();
    }

    @Test
    void theCsrfCookieIsReadableByTheApplicationSecureAndLax() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        org.springframework.mock.web.MockHttpServletResponse response =
                new org.springframework.mock.web.MockHttpServletResponse();
        var repository = SecurityConfig.csrfTokenRepository(true);

        repository.saveToken(repository.generateToken(request), request, response);

        jakarta.servlet.http.Cookie cookie = response.getCookie("XSRF-TOKEN");
        assertThat(cookie).isNotNull();
        assertThat(cookie.getSecure()).isTrue();
        assertThat(cookie.isHttpOnly()).isFalse();
        assertThat(cookie.getPath()).isEqualTo("/");
        assertThat(cookie.getAttribute("SameSite")).isEqualTo("Lax");
    }

    private static MockHttpServletRequest request(String authorization) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("Authorization", authorization);
        return request;
    }
}
