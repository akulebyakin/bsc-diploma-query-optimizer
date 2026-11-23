package io.github.akulebyakin.qopt.platform.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.List;

import org.hamcrest.Matchers;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.stereotype.Controller;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.web.bind.annotation.GetMapping;

import io.github.akulebyakin.qopt.platform.analysis.AnalysisRepository;
import io.github.akulebyakin.qopt.platform.analysis.AnalysisService;
import io.github.akulebyakin.qopt.platform.analysis.ProblemBrowser;
import io.github.akulebyakin.qopt.platform.ingest.IngestConfig;
import io.github.akulebyakin.qopt.platform.ingest.IngestRepository;
import io.github.akulebyakin.qopt.platform.project.Project;
import io.github.akulebyakin.qopt.platform.project.ProjectService;
import io.github.akulebyakin.qopt.platform.security.UserAdminService;
import io.github.akulebyakin.qopt.platform.verification.SnapshotService;
import io.github.akulebyakin.qopt.platform.verification.VerificationService;
import io.github.akulebyakin.qopt.platform.security.PlatformUser;
import io.github.akulebyakin.qopt.platform.security.TestPlatformUsers;
import io.github.akulebyakin.qopt.platform.security.WebSliceSupport;

/**
 * Issue #59: sign-in SCR-01 (form login of ADR 0009), the app shell and the system pages SCR-14. Message texts are
 * the catalogue of UX specification 5.11 ({@code messages.properties}).
 */
// "test-admin-password" is a test-only value, not a real credential
@WebMvcTest(properties = {"qopt.admin.user=admin@example.org", "qopt.admin.password=test-admin-password"})
@Import({WebSliceSupport.class, IngestConfig.class, WebInterfaceTest.Failing.class})
class WebInterfaceTest {

    @Autowired
    MockMvc mvc;

    @MockitoBean
    ProjectService projects;

    @MockitoBean
    IngestRepository ingestRepository;

    @MockitoBean
    SnapshotService snapshotService;

    @MockitoBean
    UserAdminService userAdminService;

    @MockitoBean
    VerificationService verificationService;

    @MockitoBean
    AnalysisService analysisService;

    @MockitoBean
    AnalysisRepository analysisRepository;

    @MockitoBean
    ProblemBrowser problemBrowser;

    /** Throws an unexpected exception, to check that SCR-14 (500) shows a reference and no internals. */
    @Controller
    static class Failing {
        @GetMapping("/test/failure")
        String fail() {
            throw new IllegalStateException("database password=secret-value at internal.Class");
        }
    }

    private static PlatformUser developer() {
        return new PlatformUser(2, TestPlatformUsers.DEVELOPER, "unused", true,
                List.of(new SimpleGrantedAuthority("ROLE_DEVELOPER")), "Dana Developer");
    }

    private static PlatformUser administrator() {
        return new PlatformUser(1, TestPlatformUsers.EMAIL, "unused", true,
                List.of(new SimpleGrantedAuthority("ROLE_ADMINISTRATOR")), "Alex Admin");
    }

    private MvcResult signIn(String email, String password) throws Exception {
        return mvc.perform(post("/login").with(csrf()).param("email", email).param("password", password))
                .andReturn();
    }

    // ---- SCR-01 Sign in ----

    @Test
    void guestIsSentToSignInAndBackAfterwards() throws Exception {
        MvcResult guest = mvc.perform(get("/projects")).andExpect(status().isFound())
                .andExpect(redirectedUrl("/login")).andReturn();
        MockHttpSession session = (MockHttpSession) guest.getRequest().getSession();
        mvc.perform(post("/login").session(session).with(csrf())
                        .param("email", TestPlatformUsers.EMAIL).param("password", TestPlatformUsers.PASSWORD))
                .andExpect(status().isFound())
                .andExpect(redirectedUrl("http://localhost/projects?continue"));
    }

    @Test
    void signInPageHasLabelledFieldsAndNoBanner() throws Exception {
        mvc.perform(get("/login"))
                .andExpect(status().isOk())
                .andExpect(content().string(Matchers.containsString("<title>Sign in - Query Optimizer</title>")))
                .andExpect(content().string(Matchers.containsString("<label class=\"field-label\" for=\"email\">")))
                .andExpect(content().string(Matchers.containsString("autocomplete=\"current-password\"")))
                .andExpect(content().string(Matchers.containsString("name=\"_csrf\"")))
                .andExpect(content().string(Matchers.not(Matchers.containsString("role=\"alert\""))));
    }

    @Test
    void correctPasswordSignsIn() throws Exception {
        MvcResult result = signIn(TestPlatformUsers.EMAIL, TestPlatformUsers.PASSWORD);
        assertThat(result.getResponse().getRedirectedUrl()).isEqualTo("/");
    }

    @Test
    void wrongPasswordShowsErr01AndKeepsTheEmail() throws Exception {
        MvcResult result = signIn(TestPlatformUsers.EMAIL, "wrong");
        assertThat(result.getResponse().getRedirectedUrl()).isEqualTo("/login?error=ERR-01");
        MockHttpSession session = (MockHttpSession) result.getRequest().getSession();
        mvc.perform(get("/login?error=ERR-01").session(session))
                .andExpect(content().string(Matchers.containsString("role=\"alert\"")))
                .andExpect(content().string(Matchers.containsString("The e-mail address or password is incorrect.")))
                .andExpect(content().string(Matchers.containsString("value=\"admin@example.org\"")));
    }

    @Test
    void unknownUserGetsTheSameMessageAsAWrongPassword() throws Exception {
        assertThat(signIn("nobody@example.org", TestPlatformUsers.PASSWORD).getResponse().getRedirectedUrl())
                .isEqualTo("/login?error=ERR-01");
    }

    @Test
    void deactivatedAccountIsReportedOnlyAfterTheCorrectPassword() throws Exception {
        assertThat(signIn(TestPlatformUsers.DEACTIVATED, TestPlatformUsers.PASSWORD).getResponse()
                .getRedirectedUrl()).isEqualTo("/login?error=ERR-02");
        assertThat(signIn(TestPlatformUsers.DEACTIVATED, "wrong").getResponse().getRedirectedUrl())
                .isEqualTo("/login?error=ERR-01");
        mvc.perform(get("/login?error=ERR-02"))
                .andExpect(content().string(Matchers.containsString("Your account is deactivated.")));
    }

    @Test
    void emptyAndMalformedFieldsGetFieldMessages() throws Exception {
        assertThat(signIn("", "").getResponse().getRedirectedUrl()).isEqualTo("/login?error=V-01,V-03");
        assertThat(signIn("not-an-address", "x").getResponse().getRedirectedUrl()).isEqualTo("/login?error=V-02");
        mvc.perform(get("/login?error=V-01,V-03"))
                .andExpect(content().string(Matchers.containsString("Enter your e-mail address.")))
                .andExpect(content().string(Matchers.containsString("Enter your password.")))
                .andExpect(content().string(Matchers.containsString("aria-invalid=\"true\"")));
    }

    @Test
    void unknownErrorCodesInTheAddressAreIgnored() throws Exception {
        mvc.perform(get("/login?error=<script>"))
                .andExpect(status().isOk())
                .andExpect(content().string(Matchers.not(Matchers.containsString("<script>"))))
                .andExpect(content().string(Matchers.not(Matchers.containsString("role=\"alert\""))));
    }

    @Test
    void signOutShowsI01() throws Exception {
        mvc.perform(post("/logout").with(user(developer())).with(csrf()))
                .andExpect(redirectedUrl("/login?logout"));
        mvc.perform(get("/login").param("logout", ""))
                .andExpect(content().string(Matchers.containsString("You have signed out.")));
    }

    @Test
    void signInPageSendsSignedInUsersHome() throws Exception {
        mvc.perform(get("/login").with(user(developer()))).andExpect(redirectedUrl("/"));
    }

    @Test
    void htmxRequestOfAGuestGets401WithRedirectHeader() throws Exception {
        mvc.perform(get("/projects").header("HX-Request", "true"))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string("HX-Redirect", "/login?expired"));
        mvc.perform(get("/login").param("expired", ""))
                .andExpect(content().string(Matchers.containsString("Your session has ended.")));
    }

    // ---- App shell ----

    @Test
    void shellShowsMaskedNameRolesAndAdministrationOnlyToAdministrators() throws Exception {
        when(projects.list()).thenReturn(List.of(new Project(7, "Spring PetClinic", Instant.parse("2026-10-29T10:00:00Z"))));
        mvc.perform(get("/projects").with(user(administrator())))
                .andExpect(status().isOk())
                .andExpect(content().string(Matchers.containsString("<title>Projects - Query Optimizer</title>")))
                .andExpect(content().string(Matchers.containsString("A. A.")))
                .andExpect(content().string(Matchers.containsString("Administrator")))
                .andExpect(content().string(Matchers.containsString("href=\"/admin/users\"")))
                .andExpect(content().string(Matchers.containsString("Skip to main content")));
        mvc.perform(get("/projects").with(user(developer())))
                .andExpect(status().isOk())
                .andExpect(content().string(Matchers.containsString("D. D.")))
                .andExpect(content().string(Matchers.not(Matchers.containsString("href=\"/admin/users\""))))
                .andExpect(content().string(Matchers.not(Matchers.containsString("Register project"))));
    }

    @Test
    void switcherRemembersTheProjectForTheSession() throws Exception {
        when(projects.list()).thenReturn(List.of(
                new Project(7, "Spring PetClinic", Instant.parse("2026-10-29T10:00:00Z")),
                new Project(8, "Shop", Instant.parse("2026-10-30T10:00:00Z"))));
        MvcResult result = mvc.perform(get("/projects/8/select").with(user(developer())))
                .andExpect(redirectedUrl("/")).andReturn();
        assertThat(result.getRequest().getSession().getAttribute(ShellFactory.CURRENT_PROJECT)).isEqualTo(8L);
        mvc.perform(get("/projects").with(user(developer()))
                        .session((MockHttpSession) result.getRequest().getSession()))
                .andExpect(content().string(Matchers.matchesPattern(
                        "(?s).*href=\"/projects/8/select\"[^>]*aria-current=\"true\".*")));
    }

    // ---- SCR-14 system pages ----

    @Test
    void developerGetsAccessDeniedPageForAdministration() throws Exception {
        mvc.perform(get("/admin/users").with(user(developer())))
                .andExpect(status().isForbidden())
                .andExpect(content().string(Matchers.containsString("You do not have permission to open this page.")))
                .andExpect(content().string(Matchers.containsString("Back to Problems")));
    }

    @Test
    void unknownAddressGetsNotFoundPage() throws Exception {
        mvc.perform(get("/no/such/page").with(user(developer())))
                .andExpect(status().isNotFound())
                .andExpect(content().string(Matchers.containsString("This page does not exist or was removed.")));
    }

    @Test
    void unexpectedErrorShowsAReferenceAndNoInternals() throws Exception {
        mvc.perform(get("/test/failure").with(user(developer())))
                .andExpect(status().isInternalServerError())
                .andExpect(content().string(Matchers.containsString("Something went wrong on our side.")))
                .andExpect(content().string(Matchers.matchesPattern("(?s).*reference: [0-9A-F]{4}-[0-9A-F]{4}.*")))
                .andExpect(content().string(Matchers.not(Matchers.containsString("secret-value"))))
                .andExpect(content().string(Matchers.not(Matchers.containsString("IllegalStateException"))));
    }

    @Test
    void htmxErrorsComeBackAsBannerFragments() throws Exception {
        mvc.perform(get("/test/failure").with(user(developer())).header("HX-Request", "true"))
                .andExpect(status().isInternalServerError())
                .andExpect(header().string("X-Qo-Error-Fragment", "true"))
                .andExpect(content().string(Matchers.containsString("Something went wrong on our side.")))
                .andExpect(content().string(Matchers.not(Matchers.containsString("<html"))));
    }
}
