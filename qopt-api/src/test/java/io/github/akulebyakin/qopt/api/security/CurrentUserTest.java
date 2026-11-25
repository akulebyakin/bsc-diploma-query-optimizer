package io.github.akulebyakin.qopt.api.security;

import java.util.List;

import io.github.akulebyakin.qopt.api.testsupport.SignedIn;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;

import static org.assertj.core.api.Assertions.assertThat;

class CurrentUserTest {

    private final CurrentUser currentUser = new CurrentUser();

    @AfterEach
    void clear() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void aGuestHasNoId() {
        assertThat(currentUser.id()).isEmpty();
        assertThat(currentUser.currentUserId()).isEmpty();
    }

    @Test
    void theBrowserUserIsTheAccountOfThePrincipal() {
        SecurityContextHolder.getContext().setAuthentication(SignedIn.token(12));

        assertThat(currentUser.id()).contains(12L);
        assertThat(currentUser.currentUserId()).contains(12L);
    }

    @Test
    void theScriptClientIsTheAccountOfTheToken() {
        Jwt jwt = PlatformJwtConverterTest.jwt("qopt-scripts", "x");
        SecurityContextHolder.getContext().setAuthentication(new PlatformJwtAuthentication(jwt, List.of(), 5));

        assertThat(currentUser.id()).contains(5L);
    }

    @Test
    void anotherKindOfAuthenticationHasNoAccount() {
        SecurityContextHolder.getContext().setAuthentication(new TestingAuthenticationToken("someone", null));

        assertThat(currentUser.id()).isEmpty();
    }
}
