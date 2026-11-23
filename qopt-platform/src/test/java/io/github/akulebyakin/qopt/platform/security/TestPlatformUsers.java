package io.github.akulebyakin.qopt.platform.security;

import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Locale;
import java.util.Optional;

import io.github.akulebyakin.qopt.platform.reference.PlatformRole;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;

/**
 * User source for web slice tests without a database: one active administrator {@code admin@example.org} with the
 * test-only password {@code test-admin-password} (not a real credential).
 */
@TestConfiguration
public class TestPlatformUsers {

    public static final String EMAIL = "admin@example.org";
    public static final String PASSWORD = "test-admin-password";

    @Bean
    UserAccountRepository userAccountRepository() {
        UserAccountRepository users = mock(UserAccountRepository.class);
        String hash = PasswordEncoderFactories.createDelegatingPasswordEncoder().encode(PASSWORD);
        when(users.activeAdministratorExists()).thenReturn(true);
        when(users.findByEmail(anyString())).thenAnswer(call -> EMAIL.equals(
                ((String) call.getArgument(0)).toLowerCase(Locale.ROOT))
                ? Optional.of(new UserAccountRepository.UserAccount(1, EMAIL, hash, true,
                        List.of(PlatformRole.ADMINISTRATOR)))
                : Optional.empty());
        return users;
    }
}
