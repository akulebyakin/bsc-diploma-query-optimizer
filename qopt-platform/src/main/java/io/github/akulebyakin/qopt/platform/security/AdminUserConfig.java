package io.github.akulebyakin.qopt.platform.security;

import java.util.regex.Pattern;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.ApplicationListener;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.authentication.event.AuthenticationSuccessEvent;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;
import org.springframework.security.crypto.password.PasswordEncoder;

/**
 * Platform users from the database (US7.2, GitHub issue #44): sign-in against {@code user_account}, passwords only
 * as bcrypt hashes (Spring Security's delegating encoder, {@code {bcrypt}$2a$10$...}), the first administrator from
 * {@code QOPT_ADMIN_USER} / {@code QOPT_ADMIN_PASSWORD}. Startup fails if either is blank or the user is not an
 * e-mail address.
 */
@Configuration
@EnableConfigurationProperties(AdminProperties.class)
public class AdminUserConfig {

    /** Same form as the CHECK on {@code user_account.email}. */
    static final Pattern EMAIL = Pattern.compile("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$");

    @Bean
    PasswordEncoder passwordEncoder() {
        return PasswordEncoderFactories.createDelegatingPasswordEncoder();
    }

    @Bean
    UserDetailsService platformUsers(UserAccountRepository users) {
        return new JdbcUserDetailsService(users);
    }

    @Bean
    AdminBootstrap adminBootstrap(AdminProperties admin, UserAccountRepository users, PasswordEncoder encoder) {
        if (admin.user() == null || admin.user().isBlank()) {
            throw new IllegalStateException("QOPT_ADMIN_USER must be set (e-mail address of the first administrator)");
        }
        if (!EMAIL.matcher(admin.user()).matches()) {
            throw new IllegalStateException("QOPT_ADMIN_USER must be an e-mail address");
        }
        if (admin.password() == null || admin.password().isBlank()) {
            throw new IllegalStateException("QOPT_ADMIN_PASSWORD must be set; there is no default administrator password");
        }
        return new AdminBootstrap(admin, users, encoder);
    }

    /** {@code last_login_at} after a successful sign-in (throttled in {@link UserAccountRepository#recordSignIn}). */
    @Bean
    ApplicationListener<AuthenticationSuccessEvent> signInRecorder(UserAccountRepository users) {
        return event -> {
            if (event.getAuthentication().getPrincipal() instanceof PlatformUser user) {
                users.recordSignIn(user.id());
            }
        };
    }
}
