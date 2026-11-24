package io.github.akulebyakin.qopt.platform.security;

import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

import io.github.akulebyakin.qopt.platform.reference.PlatformRole;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;

/**
 * User source for web slice tests without a database. All users share the test-only password
 * {@code test-admin-password} (not a real credential):
 * <ul>
 *   <li>{@code admin@example.org}: active administrator;</li>
 *   <li>{@code developer@example.org}: active developer without administration rights;</li>
 *   <li>{@code techlead@example.org}: active tech lead;</li>
 *   <li>{@code dba@example.org}: active DBA;</li>
 *   <li>{@code former@example.org}: deactivated developer.</li>
 * </ul>
 */
@TestConfiguration
public class TestPlatformUsers {

    public static final String EMAIL = "admin@example.org";
    public static final String DEVELOPER = "developer@example.org";
    public static final String TECH_LEAD = "techlead@example.org";
    public static final String DBA = "dba@example.org";
    public static final String DEACTIVATED = "former@example.org";
    public static final String PASSWORD = "test-admin-password";

    @Bean
    UserAccountRepository userAccountRepository() {
        UserAccountRepository users = mock(UserAccountRepository.class);
        String hash = PasswordEncoderFactories.createDelegatingPasswordEncoder().encode(PASSWORD);
        Map<String, UserAccountRepository.UserAccount> accounts = Map.of(
                EMAIL, new UserAccountRepository.UserAccount(1, EMAIL, hash, true,
                        List.of(PlatformRole.ADMINISTRATOR), "Alex Admin"),
                DEVELOPER, new UserAccountRepository.UserAccount(2, DEVELOPER, hash, true,
                        List.of(PlatformRole.DEVELOPER), "Dana Developer"),
                DEACTIVATED, new UserAccountRepository.UserAccount(3, DEACTIVATED, hash, false,
                        List.of(PlatformRole.DEVELOPER), "Former User"),
                TECH_LEAD, new UserAccountRepository.UserAccount(4, TECH_LEAD, hash, true,
                        List.of(PlatformRole.TECH_LEAD), "Tara Lead"),
                DBA, new UserAccountRepository.UserAccount(5, DBA, hash, true,
                        List.of(PlatformRole.DBA), "Dmitri Base"));
        when(users.activeAdministratorExists()).thenReturn(true);
        when(users.findByEmail(anyString())).thenAnswer(call -> Optional.ofNullable(
                accounts.get(((String) call.getArgument(0)).toLowerCase(Locale.ROOT))));
        return users;
    }
}
