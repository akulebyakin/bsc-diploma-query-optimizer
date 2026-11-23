package io.github.akulebyakin.qopt.platform.web;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import io.github.akulebyakin.qopt.platform.analysis.AnalysisRepository;
import io.github.akulebyakin.qopt.platform.analysis.AnalysisService;
import io.github.akulebyakin.qopt.platform.analysis.ProblemBrowser;
import io.github.akulebyakin.qopt.platform.ingest.IngestConfig;
import io.github.akulebyakin.qopt.platform.ingest.IngestRepository;
import io.github.akulebyakin.qopt.platform.project.DuplicateProjectNameException;
import io.github.akulebyakin.qopt.platform.project.Project;
import io.github.akulebyakin.qopt.platform.project.ProjectService;
import io.github.akulebyakin.qopt.platform.project.RegisteredProject;
import io.github.akulebyakin.qopt.platform.reference.PlatformRole;
import io.github.akulebyakin.qopt.platform.security.PlatformUser;
import io.github.akulebyakin.qopt.platform.security.UserAdminService;
import io.github.akulebyakin.qopt.platform.security.WebSliceSupport;
import io.github.akulebyakin.qopt.platform.verification.SnapshotService;
import io.github.akulebyakin.qopt.platform.verification.VerificationService;

import org.hamcrest.Matcher;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** Issue #62: SCR-02, SCR-03, SCR-04, SCR-12 and SCR-13 with mocked services: texts, validation and roles. */
// "test-admin-password" is a test-only value, not a real credential
@WebMvcTest(properties = {"qopt.admin.user=admin@example.org", "qopt.admin.password=test-admin-password"})
@Import({WebSliceSupport.class, IngestConfig.class})
class AdminPagesTest {

    static final String TOKEN = "AbCdEfGhIjKlMnOpQrStUvWxYz0123456789_-abcd";
    static final Project PETCLINIC = new Project(7, "Spring PetClinic", Instant.parse("2026-10-29T08:00:00Z"));

    @Autowired
    MockMvc mvc;

    @MockitoBean
    ProjectService projects;

    @MockitoBean
    SnapshotService snapshots;

    @MockitoBean
    UserAdminService users;

    @MockitoBean
    IngestRepository ingestRepository;

    @MockitoBean
    AnalysisService analysisService;

    @MockitoBean
    AnalysisRepository analysisRepository;

    @MockitoBean
    ProblemBrowser problemBrowser;

    @MockitoBean
    VerificationService verificationService;

    @BeforeEach
    void data() {
        when(projects.list()).thenReturn(List.of(PETCLINIC));
        when(projects.overview()).thenReturn(List.of(new ProjectService.Overview(PETCLINIC, 1840, 2)));
        when(projects.find(7)).thenReturn(Optional.of(PETCLINIC));
        when(projects.keyInfo(7)).thenReturn(Optional.of(new ProjectService.KeyInfo("3f9a",
                Instant.parse("2026-10-29T08:00:00Z"))));
        when(projects.arrival(7)).thenReturn(new ProjectService.Arrival(0, 0));
    }

    private static PlatformUser as(long id, String... roles) {
        return new PlatformUser(id, "someone@example.org", "unused", true,
                java.util.Arrays.stream(roles).map(r -> new SimpleGrantedAuthority("ROLE_" + r)).toList(),
                "Alex Admin");
    }

    private ResultActions run(MockHttpServletRequestBuilder request, String... roles) throws Exception {
        return mvc.perform(request.with(user(as(1, roles))).with(csrf()));
    }

    private static Matcher<String> has(String text) {
        return Matchers.containsString(text);
    }

    // ---- SCR-02, SCR-03 ----

    @Test
    void projectListColumnsAndRoleDependentEmptyStates() throws Exception {
        run(get("/projects"), "ADMINISTRATOR")
                .andExpect(content().string(has("Queries in the last 24 hours")))
                .andExpect(content().string(has("1,840")))
                .andExpect(content().string(has("data-dialog-open=\"register-dialog\"")));
        when(projects.overview()).thenReturn(List.of());
        run(get("/projects"), "ADMINISTRATOR")
                .andExpect(content().string(has("No projects yet. Register a project to connect your first application.")));
        run(get("/projects"), "DEVELOPER")
                .andExpect(content().string(has("You are not in any project yet. Ask an administrator to add you.")))
                .andExpect(content().string(Matchers.not(has("register-dialog"))));
    }

    @Test
    void nameRulesV04V05AndErr03() throws Exception {
        run(post("/projects").param("name", "   "), "ADMINISTRATOR")
                .andExpect(status().isBadRequest())
                .andExpect(content().string(has("Enter a project name.")))
                .andExpect(content().string(has("data-open-on-load=\"true\"")));
        run(post("/projects").param("name", "x".repeat(101)), "ADMINISTRATOR")
                .andExpect(content().string(has("Use at most 100 characters. Now: 101.")))
                .andExpect(content().string(has("value=\"" + "x".repeat(101) + "\"")));
        when(projects.register(eq("petclinic"), any())).thenThrow(new DuplicateProjectNameException("petclinic"));
        run(post("/projects").param("name", "petclinic"), "ADMINISTRATOR")
                .andExpect(status().isConflict())
                .andExpect(content().string(has("A project named &quot;petclinic&quot; already exists. Choose another name.")));
    }

    @Test
    void registrationShowsTheKeyOnceWithSettingsAndC01() throws Exception {
        when(projects.register(eq("Spring PetClinic"), any())).thenReturn(new RegisteredProject(PETCLINIC, TOKEN));
        run(post("/projects").param("name", "Spring PetClinic"), "ADMINISTRATOR")
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(content().string(has("value=\"" + TOKEN + "\"")))
                .andExpect(content().string(has("qopt.token=" + TOKEN)))
                .andExpect(content().string(has("Copy the access key now. It is shown only once and cannot be recovered.")))
                .andExpect(content().string(has("data-copy-message=\"Access key copied.\"")))
                .andExpect(content().string(has("Close without copying the key?")))
                .andExpect(content().string(has("href=\"/projects/7/settings/connection\"")));
        run(get("/projects"), "ADMINISTRATOR").andExpect(content().string(Matchers.not(has(TOKEN))));
    }

    @Test
    void registrationNeedsAdministrator() throws Exception {
        run(post("/projects").param("name", "x"), "DEVELOPER").andExpect(status().isForbidden());
        verify(projects, never()).register(anyString(), any());
    }

    // ---- SCR-04 ----

    @Test
    void connectionStepsKeyCardAndWaitingState() throws Exception {
        run(get("/projects/7/settings/connection"), "ADMINISTRATOR")
                .andExpect(content().string(has("qopt-spring-boot3-starter")))
                .andExpect(content().string(has("qopt-spring-boot4-starter")))
                .andExpect(content().string(has("role=\"tab\"")))
                .andExpect(content().string(has("qopt.token=••••3f9a")))
                .andExpect(content().string(has("Waiting for the first queries from Spring PetClinic...")))
                .andExpect(content().string(has("hx-trigger=\"every 5s\"")))
                .andExpect(content().string(has("Create new key")))
                .andExpect(content().string(has("Values inside queries (for example e-mail addresses) are replaced by ?")));
        run(get("/projects/7/settings/connection"), "DEVELOPER")
                .andExpect(content().string(Matchers.not(has("Create new key"))));
    }

    @Test
    void statusCardShowsI04AfterAMinuteAndS03WhenDataArrive() throws Exception {
        long earlier = Instant.now().minusSeconds(61).toEpochMilli();
        run(get("/projects/7/settings/connection/status").param("since", String.valueOf(earlier)), "DEVELOPER")
                .andExpect(content().string(Matchers.startsWith("<section id=\"status-card\"")))
                .andExpect(content().string(has("No queries yet. Check: the access key in qopt.token")));
        long now = Instant.now().toEpochMilli();
        run(get("/projects/7/settings/connection/status").param("since", String.valueOf(now)), "DEVELOPER")
                .andExpect(content().string(Matchers.not(has("No queries yet."))));
        when(projects.arrival(7)).thenReturn(new ProjectService.Arrival(1840, 6));
        run(get("/projects/7/settings/connection/status").param("since", String.valueOf(earlier)), "DEVELOPER")
                .andExpect(content().string(has("First queries received: 1,840 queries from 6 endpoints. Values inside queries are hidden.")))
                .andExpect(content().string(has("Open problems")))
                .andExpect(content().string(Matchers.not(has("every 5s"))));
    }

    @Test
    void newKeyIsForAdministratorsAndShownOnce() throws Exception {
        run(post("/projects/7/settings/connection/key"), "DEVELOPER").andExpect(status().isForbidden());
        verify(projects, never()).replaceToken(anyLong());
        when(projects.replaceToken(7)).thenReturn(Optional.of(TOKEN));
        run(post("/projects/7/settings/connection/key"), "ADMINISTRATOR")
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(content().string(has("New access key")))
                .andExpect(content().string(has("value=\"" + TOKEN + "\"")));
    }

    // ---- SCR-12 ----

    @Test
    void databaseCopiesListAndEmptyState() throws Exception {
        when(snapshots.list(7)).thenReturn(List.of());
        run(get("/projects/7/settings/database-copies"), "DEVELOPER")
                .andExpect(content().string(has("No database copies. Without a copy, full table scans are not checked")))
                .andExpect(content().string(Matchers.not(has("add-copy-dialog"))));
        when(snapshots.list(7)).thenReturn(List.of(new SnapshotService.Copy(1, "petclinic.dump", "18.0", 858_993_459,
                Instant.parse("2026-10-29T08:00:00Z"), "D. D.")));
        when(snapshots.folder()).thenReturn(Optional.of(java.nio.file.Path.of("/srv/dumps")));
        run(get("/projects/7/settings/database-copies"), "DBA")
                .andExpect(content().string(has("petclinic.dump")))
                .andExpect(content().string(has("819 MB")))
                .andExpect(content().string(has("data-dialog-open=\"add-copy-dialog\"")));
    }

    @Test
    void addCopyIsForDbaAndExplainsEveryRefusal() throws Exception {
        when(snapshots.folder()).thenReturn(Optional.empty());
        run(get("/projects/7/settings/database-copies"), "DBA")
                .andExpect(content().string(has("Adding database copies is not set up on this platform.")));
        run(post("/projects/7/settings/database-copies").param("fileName", "a.dump"), "DEVELOPER")
                .andExpect(status().isForbidden());
        when(snapshots.folder()).thenReturn(Optional.of(java.nio.file.Path.of("/srv/dumps")));
        String[][] cases = {
            {"V-12", "This file is not a pg_dump custom-format file."},
            {"V-16", "There is no file named a.dump in the folder for database copies."},
            {"ERR-15", "This copy was made with PostgreSQL 19.0, which the platform cannot restore. Supported versions: 9.2 to 18."},
        };
        for (String[] c : cases) {
            Object[] args = switch (c[0]) {
                case "V-16" -> new Object[] {"a.dump"};
                case "ERR-15" -> new Object[] {"19.0", "9.2 to 18"};
                default -> new Object[0];
            };
            doThrow(rejected(c[0], args)).when(snapshots).add(eq(7L), eq("a.dump"), any());
            run(post("/projects/7/settings/database-copies").param("fileName", "a.dump"), "DBA")
                    .andExpect(status().isBadRequest())
                    .andExpect(content().string(has(c[1])));
        }
    }

    private static SnapshotService.Rejected rejected(String id, Object... args) throws Exception {
        var ctor = SnapshotService.Rejected.class.getDeclaredConstructor(String.class, Object[].class);
        ctor.setAccessible(true);
        return ctor.newInstance(id, args);
    }

    // ---- SCR-13 ----

    @Test
    void usersPageIsForAdministratorsOnly() throws Exception {
        run(get("/admin/users"), "DEVELOPER").andExpect(status().isForbidden())
                .andExpect(content().string(has("You do not have permission to open this page.")));
        run(post("/admin/users/2/deactivate"), "TECH_LEAD").andExpect(status().isForbidden());
        verify(users, never()).setActive(anyLong(), org.mockito.ArgumentMatchers.anyBoolean(), anyLong());
    }

    @Test
    void usersListShowsMaskedDataAndOwnRowInFull() throws Exception {
        when(users.list(1)).thenReturn(List.of(
                new UserAdminService.UserRow(1, "admin@example.org", "Alex Admin", List.of(PlatformRole.ADMINISTRATOR),
                        true, null, true),
                new UserAdminService.UserRow(2, "d***@example.org", "D. D.", List.of(PlatformRole.DEVELOPER), true,
                        Instant.parse("2026-11-20T09:00:00Z"), false)));
        run(get("/admin/users"), "ADMINISTRATOR")
                .andExpect(content().string(has("Alex Admin")))
                .andExpect(content().string(has("(you)")))
                .andExpect(content().string(has("d***@example.org")))
                .andExpect(content().string(has("They cannot sign in, and their history is kept.")));
    }

    @Test
    void addUserValidation() throws Exception {
        run(post("/admin/users").param("email", "").param("fullName", "").param("password", "short"), "ADMINISTRATOR")
                .andExpect(status().isBadRequest())
                .andExpect(content().string(has("Enter your e-mail address.")))
                .andExpect(content().string(has("Enter the user&#39;s full name.")))
                .andExpect(content().string(has("Select at least one role.")))
                .andExpect(content().string(has("Use at least 12 characters.")))
                .andExpect(content().string(has("id=\"add-user-dialog\" class=\"dialog\" aria-labelledby=\"add-user-title\" data-open-on-load=\"true\"")));
        run(post("/admin/users").param("email", "not-an-address").param("fullName", "Dana").param("roles", "DEVELOPER")
                .param("password", "long-enough-password"), "ADMINISTRATOR")
                .andExpect(content().string(has("Enter the e-mail address in the format name@example.com.")));
        when(users.create(eq("dana@example.org"), eq("Dana"), any(), anyString()))
                .thenThrow(new UserAdminService.DuplicateEmailException(null));
        run(post("/admin/users").param("email", "dana@example.org").param("fullName", "Dana").param("roles", "DEVELOPER")
                .param("password", "long-enough-password"), "ADMINISTRATOR")
                .andExpect(status().isConflict())
                .andExpect(content().string(has("A user with this e-mail address already exists.")))
                .andExpect(content().string(has("value=\"dana@example.org\"")))
                .andExpect(content().string(Matchers.not(has("long-enough-password"))));
    }

    @Test
    void deactivatingOneselfIsRefusedWithI09() throws Exception {
        doThrow(new UserAdminService.SelfDeactivationException()).when(users).setActive(1, false, 1);
        run(post("/admin/users/1/deactivate"), "ADMINISTRATOR")
                .andExpect(flash().attribute("pageError", "You cannot deactivate your own account."));
    }
}
