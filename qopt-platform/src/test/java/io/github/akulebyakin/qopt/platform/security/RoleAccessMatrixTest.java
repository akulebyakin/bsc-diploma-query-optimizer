package io.github.akulebyakin.qopt.platform.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mockingDetails;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;

import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

import io.github.akulebyakin.qopt.platform.analysis.AnalysisRepository;
import io.github.akulebyakin.qopt.platform.analysis.AnalysisService;
import io.github.akulebyakin.qopt.platform.analysis.ProblemBrowser;
import io.github.akulebyakin.qopt.platform.ingest.IngestConfig;
import io.github.akulebyakin.qopt.platform.ingest.IngestRepository;
import io.github.akulebyakin.qopt.platform.project.Project;
import io.github.akulebyakin.qopt.platform.project.ProjectService;
import io.github.akulebyakin.qopt.platform.project.RegisteredProject;
import io.github.akulebyakin.qopt.platform.verification.SnapshotService;
import io.github.akulebyakin.qopt.platform.verification.VerificationService;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpMethod;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * The access matrix of UX specification section 3.3 checked on the server for every role (issue #118): Guest,
 * Developer, Tech lead, DBA and Administrator against each action that a role may or may not perform. A denied role
 * gets 403 (SCR-14 "Access denied") and the action's service is never called; a guest gets 401 on the API and is sent
 * to SCR-01 by the web interface; an allowed role passes the check (the request reaches the action, whatever the
 * mocked data then answers). Services are mocked: this is the web layer only, the data rules have their own tests.
 * All users share the test-only password of {@link TestPlatformUsers}.
 */
// "test-admin-password" is a test-only value, not a real credential
@WebMvcTest(properties = {"qopt.admin.user=admin@example.org", "qopt.admin.password=test-admin-password"})
@Import({WebSliceSupport.class, IngestConfig.class})
class RoleAccessMatrixTest {

    enum Role {
        GUEST(null), DEVELOPER(TestPlatformUsers.DEVELOPER), TECH_LEAD(TestPlatformUsers.TECH_LEAD),
        DBA(TestPlatformUsers.DBA), ADMINISTRATOR(TestPlatformUsers.EMAIL);

        final String email;

        Role(String email) {
            this.email = email;
        }
    }

    /** One row of the matrix: an action, the roles allowed to perform it, and the services it would call. */
    record Action(String name, HttpMethod method, String path, Map<String, String> params, Set<Role> allowed) {
        boolean api() {
            return path.startsWith("/api/");
        }
    }

    private static final Set<Role> SIGNED_IN = EnumSet.of(Role.DEVELOPER, Role.TECH_LEAD, Role.DBA, Role.ADMINISTRATOR);

    static List<Action> actions() {
        return List.of(
                // Problems, Suggestions, Verifications (view): every signed-in role
                new Action("problems list (SCR-05)", HttpMethod.GET, "/projects/1/problems", Map.of(), SIGNED_IN),
                new Action("suggestions list (SCR-10)", HttpMethod.GET, "/projects/1/suggestions", Map.of(), SIGNED_IN),
                new Action("verifications list (SCR-11)", HttpMethod.GET, "/projects/1/verifications", Map.of(),
                        SIGNED_IN),
                new Action("connection settings (SCR-04)", HttpMethod.GET, "/projects/1/settings/connection", Map.of(),
                        SIGNED_IN),
                new Action("database copies (SCR-12)", HttpMethod.GET, "/projects/1/settings/database-copies",
                        Map.of(), SIGNED_IN),
                // "Verify": Developer, Tech lead, DBA; an Administrator only is refused
                new Action("start verification (SCR-07)", HttpMethod.POST, "/projects/1/suggestions/1/verify",
                        Map.of("runs", "10", "snapshotId", "1"),
                        EnumSet.of(Role.DEVELOPER, Role.TECH_LEAD, Role.DBA)),
                // Decision panel: Tech lead only
                new Action("accept or reject (SCR-09)", HttpMethod.POST, "/projects/1/suggestions/1/decision",
                        Map.of("action", "accept", "expectedStatus", "VERIFIED", "verificationId", "1"),
                        EnumSet.of(Role.TECH_LEAD)),
                // "Create new key": Administrator only
                new Action("create new key (C-02)", HttpMethod.POST, "/projects/1/settings/connection/key", Map.of(),
                        EnumSet.of(Role.ADMINISTRATOR)),
                // "Add database copy": DBA only
                new Action("add database copy (SCR-12)", HttpMethod.POST, "/projects/1/settings/database-copies",
                        Map.of("fileName", "petclinic.dump"), EnumSet.of(Role.DBA)),
                // "Register project" and Administration: Administrator only
                new Action("register project (SCR-03)", HttpMethod.POST, "/projects", Map.of("name", "shop"),
                        EnumSet.of(Role.ADMINISTRATOR)),
                new Action("users (SCR-13)", HttpMethod.GET, "/admin/users", Map.of(), EnumSet.of(Role.ADMINISTRATOR)),
                new Action("add user (SCR-13)", HttpMethod.POST, "/admin/users",
                        Map.of("email", "new@example.org", "fullName", "New Person", "password", "test-only-pw-1",
                                "roles", "DEVELOPER"), EnumSet.of(Role.ADMINISTRATOR)),
                new Action("deactivate user (C-05)", HttpMethod.POST, "/admin/users/2/deactivate", Map.of(),
                        EnumSet.of(Role.ADMINISTRATOR)),
                // JSON API for scripts and experiments: Administrator over HTTP Basic
                new Action("API register project", HttpMethod.POST, "/api/v1/projects", Map.of(),
                        EnumSet.of(Role.ADMINISTRATOR)),
                new Action("API run analysis", HttpMethod.POST, "/api/v1/projects/1/analysis", Map.of(),
                        EnumSet.of(Role.ADMINISTRATOR)),
                new Action("API latest analysis", HttpMethod.GET, "/api/v1/projects/1/analysis", Map.of(),
                        EnumSet.of(Role.ADMINISTRATOR)),
                new Action("API problems", HttpMethod.GET, "/api/v1/projects/1/problems", Map.of(),
                        EnumSet.of(Role.ADMINISTRATOR)),
                new Action("API recommendations", HttpMethod.GET, "/api/v1/projects/1/recommendations", Map.of(),
                        EnumSet.of(Role.ADMINISTRATOR)));
    }

    static Stream<Arguments> matrix() {
        List<Arguments> rows = new ArrayList<>();
        for (Action a : actions()) {
            for (Role r : Role.values()) {
                rows.add(Arguments.of(a.name(), r, a));
            }
        }
        return rows.stream();
    }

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

    private MockHttpServletRequestBuilder call(Action a, Role r) {
        MockHttpServletRequestBuilder b = request(a.method(), a.path()).with(csrf());
        if (a.api()) {
            b.contentType("application/json").content("{\"name\":\"shop\"}");
            if (r.email != null) {
                b.with(httpBasic(r.email, TestPlatformUsers.PASSWORD));
            }
        } else {
            a.params().forEach(b::param);
            if (r.email != null) {
                b.with(SecurityMockMvcRequestPostProcessors.user(
                        new JdbcUserDetailsService(new TestPlatformUsers().userAccountRepository())
                                .loadUserByUsername(r.email)));
            }
        }
        return b;
    }

    /** State-changing calls made on the mocked services (reads such as find or list do not count). */
    private long writes() {
        return Stream.of(projects, snapshotService, userAdminService, verificationService, analysisService)
                .flatMap(m -> mockingDetails(m).getInvocations().stream())
                .map(i -> i.getMethod().getName())
                .filter(n -> n.matches("(register|replace|add|create|deactivate|activate|request|decide|change|"
                        + "analy[sz]e|accept|reject|reopen|start|setRoles|save|delete).*"))
                .count();
    }

    @ParameterizedTest(name = "{0} as {1}")
    @MethodSource("matrix")
    void serverEnforcesTheRoleMatrix(String name, Role role, Action action) throws Exception {
        // data for the one action whose controller dereferences the service answer before rendering
        when(projects.register(anyString())).thenReturn(new RegisteredProject(
                new Project(7, "shop", Instant.parse("2026-11-24T10:00:00Z")), "T".repeat(43)));
        org.mockito.Mockito.clearInvocations(projects);
        MockHttpServletResponse response = mvc.perform(call(action, role)).andReturn().getResponse();
        int status = response.getStatus();
        if (role == Role.GUEST) {
            if (action.api()) {
                assertThat(status).as("guest on the API").isEqualTo(401);
            } else {
                assertThat(status).as("guest on a page").isEqualTo(302);
                assertThat(response.getRedirectedUrl()).startsWith("/login");
            }
            assertThat(writes()).as("a guest changes nothing").isZero();
        } else if (action.allowed().contains(role)) {
            assertThat(status).as("allowed role passes the check").isNotIn(401, 403);
            assertThat(response.getRedirectedUrl()).as("allowed role is not sent to sign-in")
                    .satisfiesAnyOf(url -> assertThat(url).isNull(), url -> assertThat(url).doesNotStartWith("/login"));
        } else {
            assertThat(status).as("denied role").isEqualTo(403);
            assertThat(writes()).as("a denied role changes nothing").isZero();
            if (!action.api()) {
                assertThat(response.getContentAsString()).as("SCR-14 page").contains("Access denied");
            }
        }
    }
}
