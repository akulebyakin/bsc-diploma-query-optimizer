package io.github.akulebyakin.qopt.api.security;

import java.time.Instant;
import java.util.Set;
import java.util.UUID;

import io.github.akulebyakin.qopt.api.user.service.AccountRefusal;
import io.github.akulebyakin.qopt.api.user.service.AccountSignIn;
import io.github.akulebyakin.qopt.api.user.service.IdentityClaims;
import io.github.akulebyakin.qopt.api.user.service.SignedInAccount;
import io.github.akulebyakin.qopt.commons.error.ErrorCode;
import io.github.akulebyakin.qopt.commons.reference.PlatformRole;
import org.junit.jupiter.api.Test;

import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class PlatformJwtConverterTest {

    static final UUID SUBJECT = UUID.randomUUID();
    static final Instant ISSUED = Instant.parse("2026-11-25T10:00:00Z");

    private final AccountSignIn signIn = mock(AccountSignIn.class);
    private final PlatformJwtConverter converter = new PlatformJwtConverter(signIn, new SecurityProperties(null, null,
            null, new SecurityProperties.Scripts(null, "scripts@example.org"), null, null, null));

    @Test
    void aScriptTokenActsAsItsAccountWithTheScriptClientAuthority() {
        when(signIn.signIn(any(), eq("scripts@example.org"), eq(ISSUED)))
                .thenReturn(new SignedInAccount(42, Set.of(PlatformRole.DEVELOPER)));

        PlatformJwtAuthentication authentication = (PlatformJwtAuthentication) converter.convert(jwt("qopt-scripts",
                SUBJECT.toString()));

        assertThat(authentication.userId()).isEqualTo(42);
        assertThat(authentication.getName()).isEqualTo("42");
        assertThat(authentication.getAuthorities()).extracting(GrantedAuthority::getAuthority)
                .containsExactly(Roles.DEVELOPER, Roles.SCRIPT_CLIENT);
        verify(signIn).signIn(new IdentityClaims(SUBJECT, null, false), "scripts@example.org", ISSUED);
    }

    @Test
    void tokensOfOtherClientsAreRefused() {
        assertThatThrownBy(() -> converter.convert(jwt("grafana", SUBJECT.toString())))
                .isInstanceOfSatisfying(AccountRefusedException.class,
                        e -> assertThat(e.code()).isEqualTo(ErrorCode.UNAUTHENTICATED));
        verifyNoInteractions(signIn);
    }

    @Test
    void aSubjectThatIsNoKeycloakUserIdIsRefused() {
        assertThatThrownBy(() -> converter.convert(jwt("qopt-scripts", "not-a-uuid")))
                .isInstanceOf(AccountRefusedException.class);
        verifyNoInteractions(signIn);
    }

    @Test
    void aRefusedAccountKeepsItsCode() {
        when(signIn.signIn(any(), any(), any()))
                .thenThrow(new AccountRefusal(ErrorCode.ACCOUNT_DEACTIVATED, "account 42 is deactivated"));

        assertThatThrownBy(() -> converter.convert(jwt("qopt-scripts", SUBJECT.toString())))
                .isInstanceOfSatisfying(AccountRefusedException.class,
                        e -> assertThat(e.code()).isEqualTo(ErrorCode.ACCOUNT_DEACTIVATED));
    }

    @Test
    void equalityIncludesTheAccount() {
        when(signIn.signIn(any(), any(), any())).thenReturn(new SignedInAccount(7, Set.of()));
        Jwt jwt = jwt("qopt-scripts", SUBJECT.toString());

        PlatformJwtAuthentication first = (PlatformJwtAuthentication) converter.convert(jwt);
        PlatformJwtAuthentication second = new PlatformJwtAuthentication(jwt, first.getAuthorities(), 7);
        PlatformJwtAuthentication other = new PlatformJwtAuthentication(jwt, first.getAuthorities(), 8);

        assertThat(first).isEqualTo(second).hasSameHashCodeAs(second).isNotEqualTo(other);
    }

    static Jwt jwt(String authorizedParty, String subject) {
        return Jwt.withTokenValue("token").header("alg", "RS256").subject(subject).claim("azp", authorizedParty)
                .issuedAt(ISSUED).expiresAt(ISSUED.plusSeconds(300)).build();
    }
}
