package io.github.akulebyakin.qopt.api.user.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import io.github.akulebyakin.qopt.api.error.ApiException;
import io.github.akulebyakin.qopt.api.security.CurrentUser;
import io.github.akulebyakin.qopt.api.security.KeycloakAdminClient;
import io.github.akulebyakin.qopt.api.security.KeycloakAdminClient.KeycloakAdminException;
import io.github.akulebyakin.qopt.api.testsupport.NoTransactions;
import io.github.akulebyakin.qopt.api.user.persistence.UserAccountEntity;
import io.github.akulebyakin.qopt.api.user.persistence.UserAccountRepository;
import io.github.akulebyakin.qopt.commons.error.ErrorCode;
import io.github.akulebyakin.qopt.commons.reference.PlatformRole;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

class OwnProfileTest {

    static final UUID SUBJECT = UUID.fromString("0f8e6a2c-1b3d-4e5f-8a9b-0c1d2e3f4a5b");

    final UserAccountRepository accounts = mock(UserAccountRepository.class);
    final KeycloakAdminClient keycloak = mock(KeycloakAdminClient.class);
    final CurrentUser currentUser = mock(CurrentUser.class);
    final OwnProfile profile = new OwnProfile(accounts, keycloak, currentUser, new NoTransactions());

    UserAccountEntity account;

    @BeforeEach
    void signedIn() {
        when(currentUser.id()).thenReturn(Optional.of(7L));
        account = new UserAccountEntity("pia@example.org", "Pia Profile", SUBJECT,
                Set.of(PlatformRole.TECH_LEAD, PlatformRole.DEVELOPER));
        ReflectionTestUtils.setField(account, "id", 7L);
        when(accounts.findWithRoles(7L)).thenReturn(Optional.of(account));
        when(keycloak.configured()).thenReturn(true);
    }

    @Test
    void theOwnAccountIsShownInClearWithSortedRoles() {
        ProfileView view = profile.get();

        assertThat(view.fullName()).isEqualTo("Pia Profile");
        assertThat(view.email()).isEqualTo("pia@example.org");
        assertThat(view.roles()).containsExactly(PlatformRole.DEVELOPER, PlatformRole.TECH_LEAD);
    }

    @Test
    void renamingTidiesSpacesAndSetsTheKeycloakName() {
        ProfileView view = profile.rename("  Pia   van Profile ");

        assertThat(view.fullName()).isEqualTo("Pia van Profile");
        assertThat(account.getFullName()).isEqualTo("Pia van Profile");
        verify(accounts).flush();
        verify(keycloak).setName(SUBJECT, "Pia van", "Profile");
    }

    @Test
    void theSameNameWritesNothing() {
        profile.rename("Pia Profile");

        verify(accounts, never()).flush();
        verify(keycloak, never()).setName(any(), any(), any());
    }

    @Test
    void aKeycloakFailureKeepsTheNewName() {
        doThrow(new KeycloakAdminException("down", 503)).when(keycloak).setName(any(), any(), any());

        assertThat(profile.rename("Pia New").fullName()).isEqualTo("Pia New");
        assertThat(account.getFullName()).isEqualTo("Pia New");
    }

    @Test
    void withoutKeycloakOrLinkOnlyThePlatformChanges() {
        when(keycloak.configured()).thenReturn(false);
        profile.rename("Pia New");
        verify(keycloak, never()).setName(any(), any(), any());

        UserAccountEntity unlinked = new UserAccountEntity("una@example.org", "Una", null, Set.of(PlatformRole.DBA));
        ReflectionTestUtils.setField(unlinked, "id", 7L);
        when(accounts.findWithRoles(7L)).thenReturn(Optional.of(unlinked));
        when(keycloak.configured()).thenReturn(true);
        profile.rename("Una Other");
        verify(keycloak, never()).setName(any(), any(), any());
    }

    @Test
    void aDeactivatedAccountIsRefused() {
        account.deactivate();

        assertThatThrownBy(profile::get).isInstanceOfSatisfying(ApiException.class,
                e -> assertThat(e.code()).isEqualTo(ErrorCode.UNAUTHENTICATED));
    }
}
