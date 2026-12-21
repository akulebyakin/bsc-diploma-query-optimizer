package io.github.akulebyakin.qopt.api.security;

import java.util.Optional;
import java.util.UUID;

import io.github.akulebyakin.qopt.api.user.service.AdministratorAccounts;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class AdminBootstrapTest {

    private final AdministratorAccounts administrators = mock(AdministratorAccounts.class);
    private final KeycloakAdminClient keycloak = mock(KeycloakAdminClient.class);

    @Test
    void doesNothingWhenAnActiveAdministratorExists() {
        when(administrators.activeAdministratorExists()).thenReturn(true);

        bootstrap("admin@example.org", "Temporary-Password-1").run(null);

        verifyNoInteractions(keycloak);
        verify(administrators, never()).createAdministrator(anyString(), anyString(), any());
    }

    @Test
    void onlyWarnsWithoutSettings() {
        assertThat(bootstrap(null, null).bootstrap()).isEmpty();

        verifyNoInteractions(keycloak);
    }

    @Test
    void createsKeycloakUserAndPlatformAccount() {
        UUID subject = UUID.randomUUID();
        when(keycloak.findUserByEmail("admin@example.org")).thenReturn(Optional.empty());
        when(keycloak.createUser(any())).thenReturn(subject);
        when(administrators.createAdministrator("admin@example.org", "Platform Administrator", subject))
                .thenReturn(9L);

        assertThat(bootstrap("admin@example.org", "Temporary-Password-1").bootstrap()).contains(9L);

        verify(keycloak).createUser(new KeycloakAdminClient.NewIdentityUser("admin@example.org", "Platform",
                "Administrator", "Temporary-Password-1"));
    }

    @Test
    void anExistingKeycloakUserIsKeptWhenThePlatformRowFails() {
        UUID subject = UUID.randomUUID();
        when(keycloak.findUserByEmail("admin@example.org")).thenReturn(Optional.of(subject));
        when(administrators.createAdministrator(anyString(), anyString(), any()))
                .thenThrow(new IllegalStateException("exists"));

        org.assertj.core.api.Assertions.assertThatThrownBy(
                () -> bootstrap("admin@example.org", "Temporary-Password-1").bootstrap())
                .isInstanceOf(IllegalStateException.class);

        verify(keycloak, never()).createUser(any());
        verify(keycloak, never()).deleteUser(any());
    }

    private AdminBootstrap bootstrap(String user, String password) {
        return new AdminBootstrap(administrators, keycloak, new SecurityProperties(null, null, null, null, null,
                new SecurityProperties.Bootstrap(user, password), null));
    }
}
