package io.github.akulebyakin.qopt.platform.security;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.provisioning.InMemoryUserDetailsManager;

/** The single MVP administrator (ADR 0007). Startup fails if the user name or password is blank. */
@Configuration
@EnableConfigurationProperties(AdminProperties.class)
public class AdminUserConfig {

    @Bean
    PasswordEncoder passwordEncoder() {
        return PasswordEncoderFactories.createDelegatingPasswordEncoder();
    }

    @Bean
    UserDetailsService adminUser(AdminProperties admin, PasswordEncoder encoder) {
        if (admin.user() == null || admin.user().isBlank()) {
            throw new IllegalStateException("QOPT_ADMIN_USER must be set");
        }
        if (admin.password() == null || admin.password().isBlank()) {
            throw new IllegalStateException("QOPT_ADMIN_PASSWORD must be set; there is no default administrator password");
        }
        return new InMemoryUserDetailsManager(User.withUsername(admin.user())
                .password(encoder.encode(admin.password()))
                .roles("ADMIN")
                .build());
    }
}
