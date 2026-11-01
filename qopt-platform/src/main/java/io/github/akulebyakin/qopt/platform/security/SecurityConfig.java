package io.github.akulebyakin.qopt.platform.security;

import java.nio.charset.StandardCharsets;

import jakarta.servlet.DispatcherType;

import io.github.akulebyakin.qopt.platform.project.ProjectService;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.http.MediaType;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.provisioning.InMemoryUserDetailsManager;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.AnonymousAuthenticationFilter;

/**
 * Two filter chains (ADR 0007, NFR5):
 * <ul>
 *   <li>ingest API ({@code /api/v1/ingest/**}): project bearer token only, stateless, no CSRF (non-browser client);</li>
 *   <li>everything else (UI, project registration): the single administrator over HTTP Basic, CSRF on.</li>
 * </ul>
 */
@Configuration
@EnableConfigurationProperties(AdminProperties.class)
public class SecurityConfig {

    static final String INGEST_API = "/api/v1/ingest/**";

    private static final Logger log = LoggerFactory.getLogger(SecurityConfig.class);

    @Bean
    @Order(1)
    SecurityFilterChain ingestFilterChain(HttpSecurity http, ProjectService projects) throws Exception {
        http.securityMatcher(INGEST_API)
                .csrf(csrf -> csrf.disable())
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .requestCache(cache -> cache.disable())
                .addFilterBefore(new ProjectTokenAuthenticationFilter(projects), AnonymousAuthenticationFilter.class)
                .authorizeHttpRequests(auth -> auth.anyRequest().hasAuthority(ProjectTokenAuthenticationFilter.ROLE_COLLECTOR))
                .exceptionHandling(e -> e
                        .authenticationEntryPoint(bearerEntryPoint())
                        .accessDeniedHandler((request, response, ex) -> response.setStatus(403)));
        return http.build();
    }

    @Bean
    @Order(2)
    SecurityFilterChain adminFilterChain(HttpSecurity http) throws Exception {
        // error dispatches render the status of the original request (e.g. 403 for a missing CSRF token);
        // the original request has already passed this chain
        http.authorizeHttpRequests(auth -> auth
                        .dispatcherTypeMatchers(DispatcherType.ERROR).permitAll()
                        .anyRequest().hasRole("ADMIN"))
                .httpBasic(Customizer.withDefaults());
        return http.build();
    }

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

    private static AuthenticationEntryPoint bearerEntryPoint() {
        return (request, response, ex) -> {
            log.info("Ingest request rejected: missing or invalid project token");
            response.setStatus(401);
            response.setHeader("WWW-Authenticate", "Bearer");
            response.setContentType(MediaType.APPLICATION_JSON_VALUE);
            response.setCharacterEncoding(StandardCharsets.UTF_8.name());
            response.getWriter().write("{\"error\":\"missing or invalid project token\"}");
        };
    }
}
