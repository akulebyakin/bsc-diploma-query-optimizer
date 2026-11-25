package io.github.akulebyakin.qopt.api.security;

import java.util.List;

import org.junit.jupiter.api.Test;

import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.core.authority.AuthorityUtils;

import static org.assertj.core.api.Assertions.assertThat;

class AccessRulesTest {

    private final AccessRules rules = new AccessRules();

    @Test
    void appliesTheMatrixToTheCallersAuthorities() {
        TestingAuthenticationToken dba = new TestingAuthenticationToken("1", null, Roles.DBA);
        dba.setAuthenticated(true);

        assertThat(rules.allows(dba, "ADD_SNAPSHOT")).isTrue();
        assertThat(rules.allows(dba, "DECIDE")).isFalse();
    }

    @Test
    void guestsAndUnauthenticatedTokensMayDoNothing() {
        TestingAuthenticationToken notAuthenticated = new TestingAuthenticationToken("1", null, Roles.DBA);
        notAuthenticated.setAuthenticated(false);
        AnonymousAuthenticationToken anonymous = new AnonymousAuthenticationToken("key", "anonymous",
                AuthorityUtils.createAuthorityList(Roles.ADMINISTRATOR));

        assertThat(rules.allows(null, "VIEW")).isFalse();
        assertThat(rules.allows(notAuthenticated, "ADD_SNAPSHOT")).isFalse();
        assertThat(rules.allows(anonymous, "MANAGE_USERS")).isFalse();
        assertThat(List.of(Action.values())).isNotEmpty();
    }
}
