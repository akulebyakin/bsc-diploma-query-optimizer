package io.github.akulebyakin.qopt.platform.security;

import jakarta.servlet.DispatcherType;

import io.github.akulebyakin.qopt.commons.reference.PlatformRole;
import io.github.akulebyakin.qopt.platform.web.ErrorPageRenderer;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.AccountStatusUserDetailsChecker;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.SavedRequestAwareAuthenticationSuccessHandler;

/**
 * Two filter chains (ADR 0007 as amended by ADR 0009, NFR5); the ingest API moved to the qopt-ingest service
 * (step B4, ADR 0017):
 * <ul>
 *   <li>API ({@code /api/**}): platform users with the role {@code ADMINISTRATOR} over HTTP Basic, for scripts
 *   and the experiments; CSRF on;</li>
 *   <li>web interface: form sign-in on {@code /login} (SCR-01) with a session, CSRF on; every page needs a signed-in
 *   user, administration pages the role {@code ADMINISTRATOR}. Guests are sent to SCR-01 and back after sign-in.</li>
 * </ul>
 */
@Configuration
@Import(AdminUserConfig.class)
public class SecurityConfig {

    static final String LOGIN_PAGE = "/login";

    /**
     * Account status (deactivated user) is checked only after the password matched, so a wrong password never tells
     * a guest that an account exists (ERR-02 comes only after a correct password, UX specification 5.11).
     */
    @Bean
    DaoAuthenticationProvider platformAuthenticationProvider(UserDetailsService users, PasswordEncoder encoder) {
        DaoAuthenticationProvider provider = new DaoAuthenticationProvider(users);
        provider.setPasswordEncoder(encoder);
        provider.setPreAuthenticationChecks(user -> { });
        provider.setPostAuthenticationChecks(new AccountStatusUserDetailsChecker());
        return provider;
    }

    @Bean
    @Order(1)
    SecurityFilterChain apiFilterChain(HttpSecurity http) throws Exception {
        http.securityMatcher("/api/**")
                .requestCache(cache -> cache.disable())
                .authorizeHttpRequests(auth -> auth
                        .dispatcherTypeMatchers(DispatcherType.ERROR).permitAll()
                        .anyRequest().hasRole(PlatformRole.ADMINISTRATOR.name()))
                .httpBasic(Customizer.withDefaults());
        return http.build();
    }

    @Bean
    @Order(2)
    SecurityFilterChain webFilterChain(HttpSecurity http, ErrorPageRenderer errorPages) throws Exception {
        SavedRequestAwareAuthenticationSuccessHandler success = new SavedRequestAwareAuthenticationSuccessHandler();
        success.setDefaultTargetUrl("/");
        http.authorizeHttpRequests(auth -> auth
                        // error dispatches render the status of the original request, which already passed this chain
                        .dispatcherTypeMatchers(DispatcherType.ERROR).permitAll()
                        .requestMatchers(LOGIN_PAGE, "/css/**", "/js/**", "/fonts/**", "/icons/**", "/webjars/**",
                                "/favicon.ico").permitAll()
                        .requestMatchers("/admin/**").hasRole(PlatformRole.ADMINISTRATOR.name())
                        .requestMatchers(HttpMethod.POST, "/projects").hasRole(PlatformRole.ADMINISTRATOR.name())
                        .anyRequest().authenticated())
                .formLogin(form -> form
                        .loginPage(LOGIN_PAGE)
                        .usernameParameter("email")
                        .passwordParameter("password")
                        .successHandler(success)
                        .failureHandler(new LoginFailureHandler())
                        .permitAll())
                .logout(logout -> logout
                        .logoutUrl("/logout")
                        .logoutSuccessUrl(LOGIN_PAGE + "?logout")
                        .deleteCookies("JSESSIONID"))
                .exceptionHandling(e -> e
                        .authenticationEntryPoint(new WebAuthenticationEntryPoint(LOGIN_PAGE))
                        .accessDeniedHandler(new WebAccessDeniedHandler(errorPages, LOGIN_PAGE)));
        return http.build();
    }
}
