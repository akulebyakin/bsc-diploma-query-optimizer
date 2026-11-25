package io.github.akulebyakin.qopt.ingest.config;

import java.nio.charset.StandardCharsets;

import jakarta.servlet.DispatcherType;

import io.github.akulebyakin.qopt.ingest.batch.IngestMetrics;
import io.github.akulebyakin.qopt.ingest.key.ProjectKeyService;
import io.github.akulebyakin.qopt.ingest.key.ProjectTokenAuthenticationFilter;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.security.autoconfigure.actuate.web.servlet.EndpointRequest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.http.MediaType;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.AnonymousAuthenticationFilter;

/**
 * Three stateless filter chains (no session, no CSRF: the clients are not browsers):
 * <ul>
 *   <li>the ingest endpoint needs a valid project key ({@code Authorization: Bearer}); requests without one get 401
 *   before the body is read;</li>
 *   <li>Actuator ({@code health}, {@code info}, {@code prometheus}) on the management port 8081, which the reverse
 *   proxy never routes (ADR 0023): open without credentials;</li>
 *   <li>every other path is refused.</li>
 * </ul>
 */
@Configuration(proxyBeanMethods = false)
public class SecurityConfig {

    /** The ingest API ({@code Protocol.INGEST_PATH} and any later path under it). */
    static final String INGEST_API = "/api/v1/ingest/**";

    private static final Logger log = LoggerFactory.getLogger(SecurityConfig.class);

    @Bean
    @Order(1)
    SecurityFilterChain ingestFilterChain(HttpSecurity http, ProjectKeyService keys, IngestMetrics metrics)
            throws Exception {
        http.securityMatcher(INGEST_API);
        stateless(http)
                .addFilterBefore(new ProjectTokenAuthenticationFilter(keys), AnonymousAuthenticationFilter.class)
                .authorizeHttpRequests(auth -> auth
                        .anyRequest().hasAuthority(ProjectTokenAuthenticationFilter.ROLE_COLLECTOR))
                .exceptionHandling(e -> e
                        .authenticationEntryPoint(bearerEntryPoint(metrics))
                        .accessDeniedHandler((request, response, ex) -> response.setStatus(403)));
        return http.build();
    }

    @Bean
    @Order(2)
    SecurityFilterChain actuatorFilterChain(HttpSecurity http) throws Exception {
        http.securityMatcher(EndpointRequest.toAnyEndpoint());
        stateless(http).authorizeHttpRequests(auth -> auth.anyRequest().permitAll());
        return http.build();
    }

    /** Any other path of the service: refused. */
    @Bean
    @Order(3)
    SecurityFilterChain denyAllFilterChain(HttpSecurity http) throws Exception {
        stateless(http)
                .authorizeHttpRequests(auth -> auth
                        .dispatcherTypeMatchers(DispatcherType.ERROR).permitAll()
                        .anyRequest().denyAll())
                .exceptionHandling(e -> e.authenticationEntryPoint(
                        (request, response, ex) -> response.sendError(401)));
        return http.build();
    }

    private static HttpSecurity stateless(HttpSecurity http) throws Exception {
        return http.csrf(csrf -> csrf.disable())
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .requestCache(cache -> cache.disable())
                .httpBasic(basic -> basic.disable())
                .formLogin(form -> form.disable())
                .logout(logout -> logout.disable());
    }

    /** No user accounts in this service; replaces Spring Boot's generated default user. */
    @Bean
    UserDetailsService noUsers() {
        return username -> {
            throw new org.springframework.security.core.userdetails.UsernameNotFoundException("no users");
        };
    }

    static AuthenticationEntryPoint bearerEntryPoint(IngestMetrics metrics) {
        return (request, response, ex) -> {
            metrics.refused(IngestMetrics.Result.UNAUTHORIZED);
            log.info("Ingest request rejected: missing or invalid project token");
            response.setStatus(401);
            response.setHeader("WWW-Authenticate", "Bearer");
            response.setContentType(MediaType.APPLICATION_JSON_VALUE);
            response.setCharacterEncoding(StandardCharsets.UTF_8.name());
            response.getWriter().write("{\"error\":\"missing or invalid project token\"}");
        };
    }
}
