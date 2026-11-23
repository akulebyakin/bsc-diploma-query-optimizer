package io.github.akulebyakin.qopt.platform.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Optional;

import io.github.akulebyakin.qopt.platform.reference.PlatformRole;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;
import org.springframework.security.crypto.password.PasswordEncoder;

// "secret" below is a test-only value, not a real credential
class AdminUserConfigTest {

    private final UserAccountRepository users = mock(UserAccountRepository.class);

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withUserConfiguration(AdminUserConfig.class)
            .withBean(UserAccountRepository.class, () -> users);

    @Test
    void startupFailsWithoutPassword() {
        runner.withPropertyValues("qopt.admin.user=admin@example.org")
                .run(context -> assertThat(context).hasFailed()
                        .getFailure().rootCause().hasMessageContaining("QOPT_ADMIN_PASSWORD must be set"));
    }

    @Test
    void startupFailsWithBlankPassword() {
        runner.withPropertyValues("qopt.admin.user=admin@example.org", "qopt.admin.password=  ")
                .run(context -> assertThat(context).hasFailed()
                        .getFailure().rootCause().hasMessageContaining("QOPT_ADMIN_PASSWORD must be set"));
    }

    @Test
    void startupFailsWithBlankUser() {
        runner.withPropertyValues("qopt.admin.user=", "qopt.admin.password=secret")
                .run(context -> assertThat(context).hasFailed()
                        .getFailure().rootCause().hasMessageContaining("QOPT_ADMIN_USER must be set"));
    }

    @Test
    void startupFailsWhenUserIsNotAnEmailAddress() {
        runner.withPropertyValues("qopt.admin.user=admin", "qopt.admin.password=secret")
                .run(context -> assertThat(context).hasFailed()
                        .getFailure().rootCause().hasMessageContaining("QOPT_ADMIN_USER must be an e-mail address"));
    }

    @Test
    void bootstrapCreatesAdministratorWithBcryptHash() throws Exception {
        when(users.activeAdministratorExists()).thenReturn(false);
        when(users.findByEmail(anyString())).thenReturn(Optional.empty());
        new AdminBootstrap(new AdminProperties("admin@example.org", "secret", false), users,
                PasswordEncoderFactories.createDelegatingPasswordEncoder()).run(null);
        ArgumentCaptor<String> hash = ArgumentCaptor.forClass(String.class);
        verify(users).create(eq("admin@example.org"), eq("Administrator"), hash.capture(),
                eq(List.of(PlatformRole.ADMINISTRATOR)));
        assertThat(hash.getValue()).startsWith("{bcrypt}$2a$10$").doesNotContain("secret");
        PasswordEncoder encoder = PasswordEncoderFactories.createDelegatingPasswordEncoder();
        assertThat(encoder.matches("secret", hash.getValue())).isTrue();
    }

    @Test
    void bootstrapDoesNothingWhenAnActiveAdministratorExists() throws Exception {
        when(users.activeAdministratorExists()).thenReturn(true);
        new AdminBootstrap(new AdminProperties("admin@example.org", "secret", false), users,
                PasswordEncoderFactories.createDelegatingPasswordEncoder()).run(null);
        verify(users, never()).create(anyString(), anyString(), anyString(), any());
        verify(users, never()).grant(org.mockito.ArgumentMatchers.anyLong(), any());
    }

    @Test
    void bootstrapNeverOverwritesAnExistingUsersPassword() throws Exception {
        when(users.activeAdministratorExists()).thenReturn(false);
        when(users.findByEmail("admin@example.org")).thenReturn(Optional.of(
                new UserAccountRepository.UserAccount(7, "Admin@Example.org", "{bcrypt}old", true, List.of(), "Admin")));
        new AdminBootstrap(new AdminProperties("admin@example.org", "secret", false), users,
                PasswordEncoderFactories.createDelegatingPasswordEncoder()).run(null);
        verify(users).grant(7, PlatformRole.ADMINISTRATOR);
        verify(users, never()).create(anyString(), anyString(), anyString(), any());
    }

    @Test
    void demoProfileCreatesTheConfiguredAdministratorBesideOtherAdministrators() throws Exception {
        when(users.activeAdministratorExists()).thenReturn(true);
        when(users.findByEmail("admin@example.org")).thenReturn(Optional.empty());
        new AdminBootstrap(new AdminProperties("admin@example.org", "secret", true), users,
                PasswordEncoderFactories.createDelegatingPasswordEncoder()).run(null);
        verify(users).create(eq("admin@example.org"), eq("Administrator"), anyString(),
                eq(List.of(PlatformRole.ADMINISTRATOR)));
    }
}
