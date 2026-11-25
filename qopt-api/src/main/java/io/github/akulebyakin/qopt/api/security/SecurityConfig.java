package io.github.akulebyakin.qopt.api.security;

import jakarta.servlet.DispatcherType;

import org.springframework.boot.security.autoconfigure.actuate.web.servlet.EndpointRequest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;

/**
 * Interim security of step B6. Sign-in comes with Keycloak in step B7 (ADR 0019); until then the service allows only
 * the operations that need no user and refuses everything else:
 * <ul>
 *   <li>{@code GET /api/v1/roles} (reference data, the template feature);</li>
 *   <li>the Actuator endpoints {@code health}, {@code info} and {@code prometheus}, which are served only on the
 *       management port (8081), never routed by the reverse proxy;</li>
 *   <li>error dispatches, so that a refused or failed request still gets its Problem Details.</li>
 * </ul>
 * Every other request, {@code /v3/api-docs} and Swagger UI included, gets 401 {@code UNAUTHENTICATED} as
 * {@code application/problem+json}. No session, no form or basic sign-in.
 */
@Configuration(proxyBeanMethods = false)
public class SecurityConfig {

    @Bean
    SecurityFilterChain apiSecurity(HttpSecurity http, ProblemSecurityHandlers handlers) throws Exception {
        http.authorizeHttpRequests(requests -> requests
                        .dispatcherTypeMatchers(DispatcherType.ERROR).permitAll()
                        .requestMatchers(EndpointRequest.to("health", "info", "prometheus")).permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/v1/roles").permitAll()
                        .anyRequest().denyAll())
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .requestCache(AbstractHttpConfigurer::disable)
                .formLogin(AbstractHttpConfigurer::disable)
                .httpBasic(AbstractHttpConfigurer::disable)
                .logout(AbstractHttpConfigurer::disable)
                .exceptionHandling(exceptions -> exceptions
                        .authenticationEntryPoint(handlers)
                        .accessDeniedHandler(handlers));
        return http.build();
    }
}
