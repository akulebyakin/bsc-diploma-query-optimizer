package io.github.akulebyakin.qopt.api.user.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import io.github.akulebyakin.qopt.api.error.ApiException;
import io.github.akulebyakin.qopt.api.error.FieldErrorCode;
import io.github.akulebyakin.qopt.api.error.ProblemFactory;
import io.github.akulebyakin.qopt.api.security.CurrentUser;
import io.github.akulebyakin.qopt.api.security.KeycloakAdminClient;
import io.github.akulebyakin.qopt.api.security.KeycloakAdminClient.KeycloakAdminException;
import io.github.akulebyakin.qopt.api.security.PlatformSessions;
import io.github.akulebyakin.qopt.api.testsupport.NoTransactions;
import io.github.akulebyakin.qopt.api.user.persistence.UserAccountEntity;
import io.github.akulebyakin.qopt.api.user.persistence.UserAccountRepository;
import io.github.akulebyakin.qopt.api.user.persistence.UserRow;
import io.github.akulebyakin.qopt.commons.error.ErrorCode;
import io.github.akulebyakin.qopt.commons.reference.PlatformRole;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;

class UserAdministrationTest {

    static final UUID SUBJECT = UUID.fromString("7b0c1c3e-58a1-4f5d-9d0e-1f7c2a3b4c5d");
    static final NewUser NEW_USER = new NewUser(" Nina@Example.org ", " Nina New ", Set.of(PlatformRole.DBA),
            "Temporary-Password-1");

    final UserAccountRepository accounts = mock(UserAccountRepository.class);
    final KeycloakAdminClient keycloak = mock(KeycloakAdminClient.class);
    final PlatformSessions sessions = mock(PlatformSessions.class);
    final CurrentUser currentUser = mock(CurrentUser.class);
    final NoTransactions transactions = new NoTransactions();
    final UserAdministration users = new UserAdministration(accounts, keycloak, sessions, currentUser, transactions);

    @BeforeEach
    void signedInAsAdministrator() {
        when(currentUser.id()).thenReturn(Optional.of(1L));
    }

    @Test
    void addingCreatesTheIdentityThenTheLinkedAccount() {
        when(accounts.findByEmailIgnoringCase("Nina@Example.org")).thenReturn(Optional.empty());
        when(keycloak.createUser(any())).thenReturn(SUBJECT);
        when(accounts.saveAndFlush(any())).thenAnswer(call -> withId(call.getArgument(0), 20L));
        when(accounts.findRow(20L, 1L)).thenReturn(Optional.of(
                new UserRow(20L, "N. N.", "N***@Example.org", true, null, List.of("DBA"))));

        UserView view = users.addUser(NEW_USER);

        ArgumentCaptor<KeycloakAdminClient.NewIdentityUser> identity =
                ArgumentCaptor.forClass(KeycloakAdminClient.NewIdentityUser.class);
        verify(keycloak).createUser(identity.capture());
        assertThat(identity.getValue()).isEqualTo(new KeycloakAdminClient.NewIdentityUser("Nina@Example.org", "Nina",
                "New", "Temporary-Password-1"));
        ArgumentCaptor<UserAccountEntity> saved = ArgumentCaptor.forClass(UserAccountEntity.class);
        verify(accounts).saveAndFlush(saved.capture());
        assertThat(saved.getValue().getEmail()).isEqualTo("Nina@Example.org");
        assertThat(saved.getValue().getFullName()).isEqualTo("Nina New");
        assertThat(saved.getValue().getIdpSubject()).isEqualTo(SUBJECT);
        assertThat(saved.getValue().getRoles()).containsExactly(PlatformRole.DBA);
        assertThat(view).isEqualTo(new UserView(20L, "N. N.", "N***@Example.org", List.of(PlatformRole.DBA), true,
                null));
        verify(keycloak, never()).deleteUser(any());
        assertThat(NEW_USER.toString()).doesNotContain("Temporary", "Nina");
    }

    @Test
    void aPlatformEmailIsTakenBeforeKeycloakIsAsked() {
        when(accounts.findByEmailIgnoringCase("Nina@Example.org")).thenReturn(Optional.of(mock(UserAccountEntity.class)));

        expect(() -> users.addUser(NEW_USER), ErrorCode.EMAIL_TAKEN);
        verify(keycloak, never()).createUser(any());
    }

    @Test
    void aKeycloakConflictIsTaken() {
        when(keycloak.createUser(any())).thenThrow(new KeycloakAdminException("exists", 409));

        expect(() -> users.addUser(NEW_USER), ErrorCode.EMAIL_TAKEN);
        verify(accounts, never()).saveAndFlush(any());
    }

    @Test
    void aPasswordPolicyRefusalIsAFieldErrorOnThePassword() {
        when(keycloak.createUser(any())).thenThrow(new KeycloakAdminException("invalidPasswordMinLength", 400));

        assertThatThrownBy(() -> users.addUser(NEW_USER)).isInstanceOfSatisfying(ApiException.class, e -> {
            assertThat(e.code()).isEqualTo(ErrorCode.VALIDATION_FAILED);
            assertThat(e.properties().get(ProblemFactory.FIELD_ERRORS)).isEqualTo(List.of(
                    new ProblemFactory.FieldErrorItem("temporaryPassword", FieldErrorCode.FORMAT)));
        });
    }

    @Test
    void anyOtherKeycloakFailureIsPassedOn() {
        KeycloakAdminException down = new KeycloakAdminException("down", 503);
        when(keycloak.createUser(any())).thenThrow(down);

        assertThatThrownBy(() -> users.addUser(NEW_USER)).isSameAs(down);
    }

    @Test
    void aFailedInsertDeletesTheKeycloakUserAgain() {
        when(keycloak.createUser(any())).thenReturn(SUBJECT);
        QueryTimeoutException failure = new QueryTimeoutException("database down");
        when(accounts.saveAndFlush(any())).thenThrow(failure);

        assertThatThrownBy(() -> users.addUser(NEW_USER)).isSameAs(failure);
        verify(keycloak).deleteUser(SUBJECT);
        assertThat(transactions.rollbacks()).isEqualTo(1);
    }

    @Test
    void aConcurrentInsertOfTheSameEmailIsTakenAndCompensated() {
        when(keycloak.createUser(any())).thenReturn(SUBJECT);
        when(accounts.saveAndFlush(any())).thenThrow(new DataIntegrityViolationException("user_account_email_uq"));

        expect(() -> users.addUser(NEW_USER), ErrorCode.EMAIL_TAKEN);
        verify(keycloak).deleteUser(SUBJECT);
    }

    @Test
    void aFailedCompensationIsAttachedToTheCause() {
        when(keycloak.createUser(any())).thenReturn(SUBJECT);
        QueryTimeoutException failure = new QueryTimeoutException("database down");
        when(accounts.saveAndFlush(any())).thenThrow(failure);
        KeycloakAdminException deleteFailed = new KeycloakAdminException("down", 503);
        doThrow(deleteFailed).when(keycloak).deleteUser(SUBJECT);

        assertThatThrownBy(() -> users.addUser(NEW_USER)).isSameAs(failure);
        assertThat(failure.getSuppressed()).containsExactly(deleteFailed);
    }

    @Test
    void deactivationDisablesAccountAndIdentityAndEndsSessionsAfterCommit() {
        UserAccountEntity account = new UserAccountEntity("a@example.org", "A B", SUBJECT, Set.of(PlatformRole.DBA));
        when(accounts.findById(20L)).thenReturn(Optional.of(account));
        when(accounts.findRow(20L, 1L)).thenReturn(Optional.of(
                new UserRow(20L, "A. B.", "a***@example.org", false, null, List.of("DBA"))));

        UserView view = users.deactivate(20L);

        assertThat(account.isActive()).isFalse();
        verify(keycloak).setEnabled(SUBJECT, false);
        verify(sessions).endAll(20L);
        assertThat(transactions.commits()).isEqualTo(1);
        assertThat(view.active()).isFalse();
    }

    @Test
    void changedRolesAreStoredAndTheSessionsEndAfterCommit() {
        UserAccountEntity account = new UserAccountEntity("a@example.org", "A B", SUBJECT, Set.of(PlatformRole.DBA));
        when(accounts.findById(20L)).thenReturn(Optional.of(account));
        when(accounts.findRow(20L, 1L)).thenReturn(Optional.of(
                new UserRow(20L, "A. B.", "a***@example.org", true, null, List.of("DEVELOPER", "TECH_LEAD"))));

        UserView view = users.setRoles(20L, Set.of(PlatformRole.DEVELOPER, PlatformRole.TECH_LEAD));

        assertThat(account.getRoles()).containsExactlyInAnyOrder(PlatformRole.DEVELOPER, PlatformRole.TECH_LEAD);
        verify(sessions).endAll(20L);
        verify(keycloak, never()).setEnabled(any(), org.mockito.ArgumentMatchers.anyBoolean());
        assertThat(transactions.commits()).isEqualTo(1);
        assertThat(view.roles()).containsExactly(PlatformRole.DEVELOPER, PlatformRole.TECH_LEAD);
    }

    @Test
    void theSameRolesAgainChangeNothingAndKeepTheSessions() {
        UserAccountEntity account = new UserAccountEntity("a@example.org", "A B", SUBJECT, Set.of(PlatformRole.DBA));
        when(accounts.findById(20L)).thenReturn(Optional.of(account));
        when(accounts.findRow(20L, 1L)).thenReturn(Optional.of(
                new UserRow(20L, "A. B.", "a***@example.org", true, null, List.of("DBA"))));

        users.setRoles(20L, Set.of(PlatformRole.DBA));

        verify(accounts, never()).flush();
        verify(sessions, never()).endAll(anyLong());
    }

    @Test
    void theOwnAccountKeepsAdministratorButMayChangeItsOtherRoles() {
        UserAccountEntity own = new UserAccountEntity("o@example.org", "O W", SUBJECT,
                Set.of(PlatformRole.ADMINISTRATOR));
        when(accounts.existsById(1L)).thenReturn(true);
        when(accounts.findById(1L)).thenReturn(Optional.of(own));
        when(accounts.findRow(1L, 1L)).thenReturn(Optional.of(
                new UserRow(1L, "O. W.", "o@example.org", true, null, List.of("ADMINISTRATOR", "DBA"))));

        assertThatThrownBy(() -> users.setRoles(1L, Set.of(PlatformRole.DEVELOPER)))
                .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.code()).isEqualTo(ErrorCode.OWN_ACCOUNT));
        assertThat(own.getRoles()).containsExactly(PlatformRole.ADMINISTRATOR);

        users.setRoles(1L, Set.of(PlatformRole.ADMINISTRATOR, PlatformRole.DBA));
        assertThat(own.getRoles()).containsExactlyInAnyOrder(PlatformRole.ADMINISTRATOR, PlatformRole.DBA);
    }

    @Test
    void rolesOfAnUnknownUserAreNotFoundAndAnEmptySetIsRefusedByTheEntity() {
        when(accounts.findById(99L)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> users.setRoles(99L, Set.of(PlatformRole.DBA)))
                .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.code()).isEqualTo(ErrorCode.NOT_FOUND));
        UserAccountEntity account = new UserAccountEntity("a@example.org", "A B", SUBJECT, Set.of(PlatformRole.DBA));
        assertThatThrownBy(() -> account.replaceRoles(Set.of())).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void aRedisFailureWhileEndingSessionsDoesNotFailTheCommittedDeactivation() {
        UserAccountEntity account = new UserAccountEntity("a@example.org", "A B", null, Set.of(PlatformRole.DBA));
        when(accounts.findById(20L)).thenReturn(Optional.of(account));
        when(accounts.findRow(20L, 1L)).thenReturn(Optional.of(
                new UserRow(20L, "A. B.", "a***@example.org", false, null, List.of("DBA"))));
        when(sessions.endAll(20L)).thenThrow(new IllegalStateException("redis down"));

        assertThat(users.deactivate(20L).active()).isFalse();
        assertThat(transactions.commits()).isEqualTo(1);
    }

    @Test
    void aKeycloakFailureRollsTheDeactivationBack() {
        UserAccountEntity account = new UserAccountEntity("a@example.org", "A B", SUBJECT, Set.of(PlatformRole.DBA));
        when(accounts.findById(20L)).thenReturn(Optional.of(account));
        doThrow(new KeycloakAdminException("down", 503)).when(keycloak).setEnabled(SUBJECT, false);

        assertThatThrownBy(() -> users.deactivate(20L)).isInstanceOf(KeycloakAdminException.class);
        assertThat(transactions.rollbacks()).isEqualTo(1);
        verify(sessions, never()).endAll(anyLong());
    }

    @Test
    void anInactiveOrUnlinkedAccountNeedsNoKeycloakCall() {
        UserAccountEntity unlinked = new UserAccountEntity("b@example.org", "B C", null, Set.of());
        UserAccountEntity inactive = new UserAccountEntity("c@example.org", "C D", SUBJECT, Set.of());
        inactive.deactivate();
        when(accounts.findById(21L)).thenReturn(Optional.of(unlinked));
        when(accounts.findById(22L)).thenReturn(Optional.of(inactive));
        when(accounts.findRow(anyLong(), anyLong())).thenReturn(Optional.of(
                new UserRow(21L, "B. C.", "b***@example.org", false, null, List.of())));

        users.deactivate(21L);
        users.deactivate(22L);

        verify(keycloak, never()).setEnabled(any(), any(Boolean.class));
        verify(sessions).endAll(21L);
        verify(sessions, never()).endAll(22L);
    }

    @Test
    void theOwnAccountCannotBeDeactivatedButMustExist() {
        when(accounts.existsById(1L)).thenReturn(true);
        expect(() -> users.deactivate(1L), ErrorCode.OWN_ACCOUNT);

        when(accounts.existsById(1L)).thenReturn(false);
        expect(() -> users.deactivate(1L), ErrorCode.NOT_FOUND);
        verify(accounts, never()).findById(anyLong());
    }

    @Test
    void anUnknownAccountIsNotFound() {
        when(accounts.findById(30L)).thenReturn(Optional.empty());

        expect(() -> users.deactivate(30L), ErrorCode.NOT_FOUND);
    }

    @Test
    void withoutSignedInUserNothingHappens() {
        when(currentUser.id()).thenReturn(Optional.empty());

        expect(() -> users.listUsers(0, 50), ErrorCode.UNAUTHENTICATED);
    }

    @Test
    void theListMapsRowsAndThePagePosition() {
        UserRow row = new UserRow(3L, "D. K.", "d***@example.org", true, Instant.EPOCH, List.of("TECH_LEAD",
                "DEVELOPER"));
        when(accounts.findPage(1L, PageRequest.of(2, 10)))
                .thenReturn(new PageImpl<>(List.of(row), PageRequest.of(2, 10), 21));

        UserPage page = users.listUsers(2, 10);

        assertThat(page.number()).isEqualTo(2);
        assertThat(page.size()).isEqualTo(10);
        assertThat(page.totalElements()).isEqualTo(21);
        assertThat(page.totalPages()).isEqualTo(3);
        assertThat(page.items().getFirst().roles()).containsExactly(PlatformRole.DEVELOPER, PlatformRole.TECH_LEAD);
    }

    @Test
    void namesAreSplitForKeycloak() {
        assertThat(UserAdministration.splitName("Anna Maria Petrova")).containsExactly("Anna Maria", "Petrova");
        assertThat(UserAdministration.splitName(" Cher ")).containsExactly("Cher", "Cher");
    }

    private static UserAccountEntity withId(UserAccountEntity entity, long id) {
        try {
            var field = UserAccountEntity.class.getDeclaredField("id");
            field.setAccessible(true);
            field.set(entity, id);
            return entity;
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    private static void expect(Runnable call, ErrorCode code) {
        assertThatThrownBy(call::run).isInstanceOfSatisfying(ApiException.class,
                e -> assertThat(e.code()).isEqualTo(code));
    }
}
