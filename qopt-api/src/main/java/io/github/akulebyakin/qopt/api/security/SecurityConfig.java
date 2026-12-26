package io.github.akulebyakin.qopt.api.security;

import io.github.akulebyakin.qopt.api.ApiPaths;
import io.github.akulebyakin.qopt.api.agent.service.AgentKeyService;
import jakarta.servlet.DispatcherType;
import jakarta.servlet.http.HttpServletRequest;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.security.autoconfigure.actuate.web.servlet.EndpointRequest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.client.oidc.web.logout.OidcClientInitiatedLogoutSuccessHandler;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.client.web.DefaultOAuth2AuthorizationRequestResolver;
import org.springframework.security.oauth2.client.web.OAuth2AuthorizationRequestCustomizers;
import org.springframework.security.oauth2.client.web.OAuth2AuthorizationRequestRedirectFilter;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.AnonymousAuthenticationFilter;
import org.springframework.security.web.authentication.LoginUrlAuthenticationEntryPoint;
import org.springframework.security.web.authentication.SavedRequestAwareAuthenticationSuccessHandler;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.security.web.csrf.CsrfFilter;
import org.springframework.security.web.csrf.CsrfTokenRequestAttributeHandler;
import org.springframework.security.web.savedrequest.HttpSessionRequestCache;
import org.springframework.security.web.util.matcher.AnyRequestMatcher;
import org.springframework.security.web.util.matcher.RequestMatcher;

import static org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher.pathPattern;

/**
 * Security of {@code qopt-api} (ADR 0019, 0022, 0063): three filter chains.
 * <ol>
 *   <li><b>Agents</b> (only the MCP endpoint {@code /api/v1/mcp}): an agent key in {@code Authorization: Bearer}
 *       ({@link AgentKeyFilter}), nothing else; stateless, no CSRF (no cookies involved), 401 with
 *       {@code WWW-Authenticate: Bearer} without a valid key.</li>
 *   <li><b>Bearer</b> (requests with {@code Authorization: Bearer}): JWT resource server with the realm issuer from
 *       configuration, for the experiment scripts; stateless, no CSRF (no cookies involved), only {@code /api/**}.</li>
 *   <li><b>Browser</b> (everything else), the backend for frontend: {@code oauth2Login} with PKCE against Keycloak,
 *       session in Redis (cookie {@code SESSION}, settings in {@code application.yml}), CSRF token in the cookie
 *       {@code XSRF-TOKEN} sent back in the header {@code X-XSRF-TOKEN} or, for the sign-out form, in the field
 *       {@code _csrf}; {@code POST /logout} ends the session and the Keycloak session (OIDC RP-initiated logout).</li>
 * </ol>
 * Refusals under {@code /api/**} are Problem Details (401 {@code UNAUTHENTICATED}, 403 {@code FORBIDDEN}); the API
 * documentation pages send a guest to the Keycloak sign-in instead. Roles are checked by method security
 * ({@link Allowed}, matrix {@link Action}). Actuator {@code health}, {@code info} and {@code prometheus} are served
 * only on the management port, which the reverse proxy does not route.
 */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(SecurityProperties.class)
public class SecurityConfig {

    /** Spring Security's registration id of the Keycloak client; part of the sign-in and redirect addresses. */
    public static final String REGISTRATION_ID = "keycloak";
    /** Start of the browser sign-in (contract description). */
    public static final String SIGN_IN_PATH = "/oauth2/authorization/" + REGISTRATION_ID;
    /** Operations that answer without sign-in (marked {@link OpenToGuests}). */
    static final String[] GUEST_PATHS = {ApiPaths.V1 + "/session", ApiPaths.V1 + "/roles",
            ApiPaths.V1 + "/problem-types"};
    static final String[] DOCUMENTATION_PATHS = {"/v3/api-docs", "/v3/api-docs/**", "/swagger-ui.html",
        "/swagger-ui/**", "/api-docs/**"};
    static final String API_PATHS = "/api/**";
    /** The MCP endpoint of AI agents (ADR 0063), reached only with an agent key. */
    static final String MCP_PATH = ApiPaths.V1 + "/mcp";

    private static final String BEARER_PREFIX = "bearer ";

    @Bean
    @Order(0)
    SecurityFilterChain agentSecurity(HttpSecurity http, ProblemSecurityHandlers handlers, AgentKeyService keys)
            throws Exception {
        AuthenticationEntryPoint entryPoint = (request, response, exception) -> {
            response.setHeader(HttpHeaders.WWW_AUTHENTICATE, "Bearer realm=\"qopt-agents\"");
            handlers.commence(request, response, exception);
        };
        http.securityMatcher(pathPattern(MCP_PATH))
                .addFilterBefore(new AgentKeyFilter(keys), AnonymousAuthenticationFilter.class)
                .authorizeHttpRequests(requests -> requests
                        .dispatcherTypeMatchers(DispatcherType.ERROR).permitAll()
                        .anyRequest().authenticated())
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                // the key is sent explicitly by the agent, never by a browser on its own: CSRF does not apply
                .csrf(AbstractHttpConfigurer::disable)
                .requestCache(AbstractHttpConfigurer::disable)
                .formLogin(AbstractHttpConfigurer::disable)
                .httpBasic(AbstractHttpConfigurer::disable)
                .logout(AbstractHttpConfigurer::disable)
                .anonymous(AbstractHttpConfigurer::disable)
                .exceptionHandling(exceptions -> exceptions
                        .authenticationEntryPoint(entryPoint)
                        .accessDeniedHandler(handlers));
        return http.build();
    }

    @Bean
    @Order(1)
    SecurityFilterChain bearerSecurity(HttpSecurity http, ProblemSecurityHandlers handlers,
            PlatformJwtConverter converter) throws Exception {
        http.securityMatcher(SecurityConfig::hasBearerToken)
                .authorizeHttpRequests(requests -> requests
                        .dispatcherTypeMatchers(DispatcherType.ERROR).permitAll()
                        // the async dispatch that ends a Server-Sent Events stream continues a request that was
                        // already authorized (a stateless bearer request has no saved context to check again)
                        .dispatcherTypeMatchers(DispatcherType.ASYNC).permitAll()
                        .requestMatchers(pathPattern(API_PATHS)).authenticated()
                        .anyRequest().denyAll())
                .oauth2ResourceServer(server -> server
                        .jwt(jwt -> jwt.jwtAuthenticationConverter(converter))
                        .authenticationEntryPoint(handlers)
                        .accessDeniedHandler(handlers))
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                // the token is sent explicitly by the client, never by the browser on its own: CSRF does not apply
                .csrf(AbstractHttpConfigurer::disable)
                .requestCache(AbstractHttpConfigurer::disable)
                .formLogin(AbstractHttpConfigurer::disable)
                .httpBasic(AbstractHttpConfigurer::disable)
                .logout(AbstractHttpConfigurer::disable)
                .exceptionHandling(exceptions -> exceptions
                        .authenticationEntryPoint(handlers)
                        .accessDeniedHandler(handlers));
        return http.build();
    }

    @Bean
    @Order(2)
    SecurityFilterChain browserSecurity(HttpSecurity http, ProblemSecurityHandlers handlers,
            PlatformOidcUserService users, ClientRegistrationRepository registrations, SecurityProperties properties,
            @Value("${server.servlet.session.cookie.secure:true}") boolean secureCookies) throws Exception {
        RequestMatcher documentation = anyPath(DOCUMENTATION_PATHS);
        http.authorizeHttpRequests(requests -> requests
                        .dispatcherTypeMatchers(DispatcherType.ERROR).permitAll()
                        // the async dispatch that ends a Server-Sent Events stream continues a request that was
                        // already authorized (a stateless bearer request has no saved context to check again)
                        .dispatcherTypeMatchers(DispatcherType.ASYNC).permitAll()
                        .requestMatchers(EndpointRequest.to("health", "info", "prometheus")).permitAll()
                        .requestMatchers(anyPath(HttpMethod.GET, GUEST_PATHS)).permitAll()
                        .requestMatchers(pathPattern(API_PATHS)).authenticated()
                        .requestMatchers(documentation).authenticated()
                        .anyRequest().denyAll())
                .oauth2Login(login -> login
                        // no generated login or logout page: sign-in starts directly at Keycloak
                        .loginPage(SIGN_IN_PATH)
                        .authorizationEndpoint(endpoint -> endpoint
                                .authorizationRequestResolver(pkceResolver(registrations)))
                        .userInfoEndpoint(userInfo -> userInfo.oidcUserService(users))
                        .successHandler(successHandler(properties.afterSignIn()))
                        .failureHandler(new SignInFailureHandler(properties.signInPage())))
                .logout(logout -> logout
                        .logoutSuccessHandler(logoutSuccessHandler(registrations, properties)))
                .csrf(csrf -> csrf
                        .csrfTokenRepository(csrfTokenRepository(secureCookies))
                        // the raw cookie value is accepted in the header and in the sign-out form field (_csrf)
                        .csrfTokenRequestHandler(new CsrfTokenRequestAttributeHandler()))
                .addFilterAfter(new CsrfCookieFilter(), CsrfFilter.class)
                .requestCache(cache -> cache.requestCache(documentationRequestCache(documentation)))
                .formLogin(AbstractHttpConfigurer::disable)
                .httpBasic(AbstractHttpConfigurer::disable)
                .exceptionHandling(exceptions -> exceptions
                        .defaultAuthenticationEntryPointFor(new LoginUrlAuthenticationEntryPoint(SIGN_IN_PATH),
                                documentation)
                        .defaultAuthenticationEntryPointFor(handlers, AnyRequestMatcher.INSTANCE)
                        .accessDeniedHandler(handlers));
        return http.build();
    }

    /** True for requests that carry {@code Authorization: Bearer ...} (any letter case of the scheme). */
    static boolean hasBearerToken(HttpServletRequest request) {
        String authorization = request.getHeader(HttpHeaders.AUTHORIZATION);
        return authorization != null && authorization.regionMatches(true, 0, BEARER_PREFIX, 0, BEARER_PREFIX.length());
    }

    /**
     * Keycloak requires PKCE ({@code S256}) for the confidential client {@code qopt-api}; Spring Security adds it by
     * default only for public clients, so the resolver adds it explicitly.
     */
    static DefaultOAuth2AuthorizationRequestResolver pkceResolver(ClientRegistrationRepository registrations) {
        DefaultOAuth2AuthorizationRequestResolver resolver = new DefaultOAuth2AuthorizationRequestResolver(
                registrations, OAuth2AuthorizationRequestRedirectFilter.DEFAULT_AUTHORIZATION_REQUEST_BASE_URI);
        resolver.setAuthorizationRequestCustomizer(OAuth2AuthorizationRequestCustomizers.withPkce());
        return resolver;
    }

    /** Back to the single page application (which restores the page it saved), or to a saved documentation page. */
    static SavedRequestAwareAuthenticationSuccessHandler successHandler(String target) {
        SavedRequestAwareAuthenticationSuccessHandler handler = new SavedRequestAwareAuthenticationSuccessHandler();
        handler.setDefaultTargetUrl(target);
        return handler;
    }

    /** Ends the Keycloak session too; Keycloak then returns the browser to the application. */
    static OidcClientInitiatedLogoutSuccessHandler logoutSuccessHandler(ClientRegistrationRepository registrations,
            SecurityProperties properties) {
        OidcClientInitiatedLogoutSuccessHandler handler = new OidcClientInitiatedLogoutSuccessHandler(registrations);
        handler.setPostLogoutRedirectUri(properties.afterSignOut());
        // a request without a Keycloak session (already signed out) goes straight back to the application
        handler.setDefaultTargetUrl(properties.afterSignIn());
        return handler;
    }

    /** Cookie {@code XSRF-TOKEN}, readable by the application's JavaScript, Secure and SameSite=Lax. */
    static CookieCsrfTokenRepository csrfTokenRepository(boolean secure) {
        CookieCsrfTokenRepository repository = CookieCsrfTokenRepository.withHttpOnlyFalse();
        repository.setCookieCustomizer(cookie -> cookie.secure(secure).sameSite("Lax").path("/"));
        return repository;
    }

    /**
     * Only a guest's request for a documentation page is remembered for after sign-in; API requests are never saved,
     * so that they create no session.
     */
    static HttpSessionRequestCache documentationRequestCache(RequestMatcher documentation) {
        HttpSessionRequestCache cache = new HttpSessionRequestCache();
        cache.setRequestMatcher(documentation);
        return cache;
    }

    private static RequestMatcher anyPath(String... patterns) {
        return anyPath(null, patterns);
    }

    private static RequestMatcher anyPath(HttpMethod method, String... patterns) {
        RequestMatcher[] matchers = new RequestMatcher[patterns.length];
        for (int i = 0; i < patterns.length; i++) {
            matchers[i] = method == null ? pathPattern(patterns[i]) : pathPattern(method, patterns[i]);
        }
        return new org.springframework.security.web.util.matcher.OrRequestMatcher(matchers);
    }
}
