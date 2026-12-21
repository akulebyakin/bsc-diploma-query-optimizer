package io.github.akulebyakin.qopt.api.user.service;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.EnumSet;
import java.util.Optional;
import java.util.UUID;

import io.github.akulebyakin.qopt.api.user.persistence.UserAccountEntity;
import io.github.akulebyakin.qopt.api.user.persistence.UserAccountRepository;
import io.github.akulebyakin.qopt.commons.error.ErrorCode;
import io.github.akulebyakin.qopt.commons.reference.PlatformRole;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** The mapping rules of {@link AccountSignIn} with a mocked repository; the database behaviour is in the ITs. */
class AccountSignInTest {

    static final Instant NOW = Instant.parse("2026-11-25T12:00:00Z");
    static final UUID SUBJECT = UUID.randomUUID();

    private final UserAccountRepository accounts = mock(UserAccountRepository.class);
    private final AccountSignIn signIn = new AccountSignIn(accounts, Clock.fixed(NOW, ZoneOffset.UTC));

    @Test
    void theLinkedAccountIsFoundBySubjectAndMarkedAsSignedIn() {
        UserAccountEntity account = account(1, true, SUBJECT, null);
        when(accounts.findByIdpSubject(SUBJECT)).thenReturn(Optional.of(account));

        SignedInAccount result = signIn.signIn(new IdentityClaims(SUBJECT, "a@example.org", true), null, null);

        assertThat(result.id()).isEqualTo(1);
        assertThat(result.roles()).containsExactly(PlatformRole.DBA);
        assertThat(account.getLastLoginAt()).isEqualTo(NOW);
        verify(accounts, never()).findByEmailIgnoringCase(any());
    }

    @Test
    void aVerifiedEmailLinksAnUnlinkedAccountOnce() {
        UserAccountEntity account = account(2, true, null, null);
        when(accounts.findByIdpSubject(SUBJECT)).thenReturn(Optional.empty());
        when(accounts.findByEmailIgnoringCase("a@example.org")).thenReturn(Optional.of(account));

        signIn.signIn(new IdentityClaims(SUBJECT, "a@example.org", true), null, null);

        assertThat(account.getIdpSubject()).isEqualTo(SUBJECT);
    }

    @Test
    void anUnverifiedEmailIsNotUsed() {
        when(accounts.findByIdpSubject(SUBJECT)).thenReturn(Optional.empty());

        assertRefused(new IdentityClaims(SUBJECT, "a@example.org", false), null, ErrorCode.UNAUTHENTICATED);
        verify(accounts, never()).findByEmailIgnoringCase(any());
    }

    @Test
    void anAccountLinkedToAnotherSubjectIsNotTakenOver() {
        UserAccountEntity account = account(3, true, UUID.randomUUID(), null);
        when(accounts.findByIdpSubject(SUBJECT)).thenReturn(Optional.empty());
        when(accounts.findByEmailIgnoringCase("a@example.org")).thenReturn(Optional.of(account));

        assertRefused(new IdentityClaims(SUBJECT, "a@example.org", true), null, ErrorCode.UNAUTHENTICATED);
    }

    @Test
    void theFallbackEmailLinksTheScriptAccount() {
        UserAccountEntity account = account(4, true, null, null);
        when(accounts.findByIdpSubject(SUBJECT)).thenReturn(Optional.empty());
        when(accounts.findByEmailIgnoringCase("scripts@example.org")).thenReturn(Optional.of(account));

        SignedInAccount result = signIn.signIn(new IdentityClaims(SUBJECT, null, false), "scripts@example.org", NOW);

        assertThat(result.id()).isEqualTo(4);
        assertThat(account.getIdpSubject()).isEqualTo(SUBJECT);
    }

    @Test
    void theScriptClientUsesItsConfiguredAccountEvenWhenAPersonIsLinkedToItAndKeepsThatLink() {
        // every account added with addUser is linked to its own Keycloak user at once (ADR 0037)
        UUID person = UUID.fromString("77777777-7777-7777-7777-777777777777");
        UserAccountEntity account = account(6, true, person, null);
        when(accounts.findByIdpSubject(SUBJECT)).thenReturn(Optional.empty());
        when(accounts.findByEmailIgnoringCase("scripts@example.org")).thenReturn(Optional.of(account));

        SignedInAccount result = signIn.signIn(new IdentityClaims(SUBJECT, null, false), "scripts@example.org", NOW);

        assertThat(result.id()).isEqualTo(6);
        assertThat(account.getIdpSubject()).isEqualTo(person);
    }

    @Test
    void aDeactivatedAccountIsRefusedAndNotTouched() {
        UserAccountEntity account = account(5, false, null, null);
        when(accounts.findByIdpSubject(SUBJECT)).thenReturn(Optional.empty());
        when(accounts.findByEmailIgnoringCase("a@example.org")).thenReturn(Optional.of(account));

        assertRefused(new IdentityClaims(SUBJECT, "a@example.org", true), null, ErrorCode.ACCOUNT_DEACTIVATED);
        assertThat(account.getIdpSubject()).isNull();
        assertThat(account.getLastLoginAt()).isNull();
    }

    @Test
    void aBearerTokenRecordsTheSignInOncePerToken() {
        Instant issued = NOW.minusSeconds(60);
        UserAccountEntity recent = account(6, true, SUBJECT, NOW.minusSeconds(10));
        when(accounts.findByIdpSubject(SUBJECT)).thenReturn(Optional.of(recent));

        signIn.signIn(new IdentityClaims(SUBJECT, null, false), null, issued);
        assertThat(recent.getLastLoginAt()).as("already recorded for this token").isEqualTo(NOW.minusSeconds(10));

        ReflectionTestUtils.setField(recent, "lastLoginAt", NOW.minusSeconds(3600));
        signIn.signIn(new IdentityClaims(SUBJECT, null, false), null, issued);
        assertThat(recent.getLastLoginAt()).as("older than the token").isEqualTo(NOW);
    }

    @Test
    void aNewIdentityGetsAnAccountWithTheSignUpRole() {
        when(accounts.findByIdpSubject(SUBJECT)).thenReturn(Optional.empty());
        when(accounts.findByEmailIgnoringCase("new@example.org")).thenReturn(Optional.empty());
        when(accounts.save(any())).thenAnswer(call -> {
            UserAccountEntity saved = call.getArgument(0);
            ReflectionTestUtils.setField(saved, "id", 9L);
            return saved;
        });

        SignedInAccount result = signIn.signInOrSignUp(new IdentityClaims(SUBJECT, "new@example.org", false),
                "Nina New", PlatformRole.DEVELOPER);

        assertThat(result.id()).isEqualTo(9);
        assertThat(result.roles()).containsExactly(PlatformRole.DEVELOPER);
        ArgumentCaptor<UserAccountEntity> saved = ArgumentCaptor.forClass(UserAccountEntity.class);
        verify(accounts).save(saved.capture());
        assertThat(saved.getValue().getEmail()).isEqualTo("new@example.org");
        assertThat(saved.getValue().getFullName()).isEqualTo("Nina New");
        assertThat(saved.getValue().getIdpSubject()).isEqualTo(SUBJECT);
        assertThat(saved.getValue().getLastLoginAt()).isEqualTo(NOW);
    }

    @Test
    void signUpNeverTakesAnExistingEmail() {
        UserAccountEntity other = account(3, true, UUID.randomUUID(), null);
        when(accounts.findByIdpSubject(SUBJECT)).thenReturn(Optional.empty());
        when(accounts.findByEmailIgnoringCase("a@example.org")).thenReturn(Optional.of(other));

        assertThatThrownBy(() -> signIn.signInOrSignUp(new IdentityClaims(SUBJECT, "a@example.org", false), null,
                PlatformRole.DEVELOPER)).isInstanceOf(AccountRefusal.class);
        verify(accounts, never()).save(any());
    }

    @Test
    void signUpIsOffWithoutARoleAndNeverRevivesADeactivatedAccount() {
        when(accounts.findByIdpSubject(SUBJECT)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> signIn.signInOrSignUp(new IdentityClaims(SUBJECT, "n@example.org", true), null,
                null)).isInstanceOf(AccountRefusal.class);

        when(accounts.findByEmailIgnoringCase("a@example.org")).thenReturn(Optional.of(account(5, false, null, null)));
        assertThatThrownBy(() -> signIn.signInOrSignUp(new IdentityClaims(SUBJECT, "a@example.org", true), null,
                PlatformRole.DEVELOPER)).isInstanceOfSatisfying(AccountRefusal.class,
                        refusal -> assertThat(refusal.code()).isEqualTo(ErrorCode.ACCOUNT_DEACTIVATED));
        verify(accounts, never()).save(any());
    }

    @Test
    void theNameFallsBackToTheEmailsLocalPart() {
        assertThat(AccountSignIn.nameOf(null, "nina.new@example.org")).isEqualTo("nina.new");
        assertThat(AccountSignIn.nameOf("  ", "x@example.org")).isEqualTo("x");
        assertThat(AccountSignIn.nameOf("a".repeat(250), "x@example.org")).hasSize(200);
    }

    @Test
    void claimsNeedASubject() {
        assertThatThrownBy(() -> new IdentityClaims(null, null, false)).isInstanceOf(NullPointerException.class);
        assertThat(new IdentityClaims(SUBJECT, " ", true).verifiedEmail()).isNull();
    }

    private void assertRefused(IdentityClaims claims, String fallback, ErrorCode code) {
        assertThatThrownBy(() -> signIn.signIn(claims, fallback, null))
                .isInstanceOfSatisfying(AccountRefusal.class, refusal -> assertThat(refusal.code()).isEqualTo(code));
    }

    private static UserAccountEntity account(long id, boolean active, UUID subject, Instant lastLogin) {
        UserAccountEntity account = new UserAccountEntity("a@example.org", "A B", subject,
                EnumSet.of(PlatformRole.DBA));
        ReflectionTestUtils.setField(account, "id", id);
        ReflectionTestUtils.setField(account, "active", active);
        ReflectionTestUtils.setField(account, "lastLoginAt", lastLogin);
        return account;
    }
}
