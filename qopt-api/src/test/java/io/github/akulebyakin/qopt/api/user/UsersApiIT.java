package io.github.akulebyakin.qopt.api.user;

import static io.github.akulebyakin.qopt.api.testsupport.PageBounds.assertPageIsBounded;
import static io.github.akulebyakin.qopt.api.testsupport.StatementCounts.assertStatementCount;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import com.jayway.jsonpath.JsonPath;
import io.github.akulebyakin.qopt.api.testsupport.AbstractApiIT;
import io.github.akulebyakin.qopt.api.testsupport.ApiDatabase;
import io.github.akulebyakin.qopt.api.testsupport.IdentityProvider;
import io.github.akulebyakin.qopt.api.testsupport.SignedIn;
import io.github.akulebyakin.qopt.api.testsupport.TestAccounts;
import io.github.akulebyakin.qopt.commons.reference.PlatformRole;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.keycloak.representations.idm.UserRepresentation;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * User administration end to end (B8): {@code listUsers}, {@code addUser}, {@code PATCH /users/{id}} and
 * {@code PUT /users/{id}/roles} (ADR 0038) against the database and the Keycloak Testcontainer with the realm export.
 */
class UsersApiIT extends AbstractApiIT {

    static final String PASSWORD = "Temporary-" + UUID.randomUUID();

    static long admin;
    static String adminEmail;
    static long developer;

    final JdbcTemplate db = ApiDatabase.adminJdbc();

    @BeforeAll
    static void accounts() {
        adminEmail = "ada.admin-" + UUID.randomUUID() + "@example.org";
        admin = TestAccounts.create(adminEmail, "Ada Admin", PlatformRole.ADMINISTRATOR);
        developer = TestAccounts.create("Dmitri Volkov", PlatformRole.DEVELOPER, PlatformRole.DBA);
    }

    // ---------------------------------------------------------------- listUsers

    @Test
    void othersAreMaskedTheOwnRowIsNot() throws Exception {
        String body = mvc.perform(get("/api/v1/users?size=200").with(SignedIn.as(admin, PlatformRole.ADMINISTRATOR)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        List<Map<String, Object>> own = JsonPath.read(body, "$.items[?(@.id == " + admin + ")]");
        assertThat(own).singleElement().satisfies(row -> {
            assertThat(row.get("displayName")).isEqualTo("Ada Admin");
            assertThat(row.get("email")).isEqualTo(adminEmail);
        });
        List<Map<String, Object>> other = JsonPath.read(body, "$.items[?(@.id == " + developer + ")]");
        assertThat(other).singleElement().satisfies(row -> {
            assertThat(row.get("displayName")).isEqualTo("D. V.");
            assertThat((String) row.get("email")).matches("u\\*\\*\\*@example\\.org");
            assertThat(row.get("roles")).isEqualTo(List.of("DEVELOPER", "DBA"));
            assertThat(row.get("active")).isEqualTo(true);
        });
        assertThat(body).doesNotContain("Dmitri");
    }

    @Test
    void pagesHaveAnEnvelope() throws Exception {
        long total = db.queryForObject("SELECT count(*) FROM user_account", Long.class);

        mvc.perform(get("/api/v1/users?page=1&size=2").with(SignedIn.as(admin, PlatformRole.ADMINISTRATOR)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(2))
                .andExpect(jsonPath("$.page.number").value(1))
                .andExpect(jsonPath("$.page.size").value(2))
                .andExpect(jsonPath("$.page.totalElements").value((int) total))
                .andExpect(jsonPath("$.page.totalPages").value((int) ((total + 1) / 2)));
        mvc.perform(get("/api/v1/users").with(SignedIn.as(admin, PlatformRole.ADMINISTRATOR)))
                .andExpect(jsonPath("$.page.number").value(0))
                .andExpect(jsonPath("$.page.size").value(50));
    }

    @Test
    void activeUsersComeFirstThenById() throws Exception {
        String body = mvc.perform(get("/api/v1/users?size=200").with(SignedIn.as(admin, PlatformRole.ADMINISTRATOR)))
                .andReturn().getResponse().getContentAsString();
        List<Boolean> active = JsonPath.read(body, "$.items[*].active");
        List<Number> ids = JsonPath.read(body, "$.items[*].id");
        int firstInactive = active.indexOf(false);
        if (firstInactive >= 0) {
            assertThat(active.subList(firstInactive, active.size())).containsOnly(false);
        }
        List<Long> activeIds = ids.subList(0, firstInactive < 0 ? ids.size() : firstInactive).stream()
                .map(Number::longValue).toList();
        assertThat(activeIds).isSorted();
    }

    @Test
    void pageAndSizeAreValidated() throws Exception {
        for (String query : List.of("page=-1", "size=0", "size=201")) {
            mvc.perform(get("/api/v1/users?" + query).with(SignedIn.as(admin, PlatformRole.ADMINISTRATOR)))
                    .andExpect(status().is(422))
                    .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                    .andExpect(jsonPath("$.fieldErrors[0].code").value("OUT_OF_RANGE"));
        }
        mvc.perform(get("/api/v1/users?size=many").with(SignedIn.as(admin, PlatformRole.ADMINISTRATOR)))
                .andExpect(status().is(422))
                .andExpect(jsonPath("$.fieldErrors[0].field").value("size"))
                .andExpect(jsonPath("$.fieldErrors[0].code").value("FORMAT"));
    }

    @Test
    void aPageWhoseOffsetOverflowsIsAFieldError() throws Exception {
        assertPageIsBounded(mvc, () -> get("/api/v1/users").with(SignedIn.as(admin, PlatformRole.ADMINISTRATOR)));
    }

    @Test
    void theListNeedsTheSameStatementsForOneAndForFiftyRows() throws Exception {
        assertStatementCount(mvc, statements, get("/api/v1/users?size=1")
                .with(SignedIn.as(admin, PlatformRole.ADMINISTRATOR)), 3).andExpect(status().isOk());
        long one = statements.count();
        for (int i = 0; i < 50; i++) {
            TestAccounts.create("Bulk User " + i, PlatformRole.DEVELOPER);
        }
        assertStatementCount(mvc, statements, get("/api/v1/users?size=50")
                .with(SignedIn.as(admin, PlatformRole.ADMINISTRATOR)), 3)
                .andExpect(jsonPath("$.items.length()").value(50));
        assertThat(statements.count()).isEqualTo(one);
    }

    @Test
    void onlyAnAdministratorMayListUsers() throws Exception {
        for (PlatformRole role : List.of(PlatformRole.DEVELOPER, PlatformRole.TECH_LEAD, PlatformRole.DBA)) {
            mvc.perform(get("/api/v1/users").with(SignedIn.as(developer, role)))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value("FORBIDDEN"));
        }
    }

    // ---------------------------------------------------------------- addUser

    @Test
    void addingAUserCreatesTheKeycloakUserAndTheLinkedAccount() throws Exception {
        String email = "Nina.New-" + UUID.randomUUID() + "@Example.org";
        String body = mvc.perform(addUser(email, "  Nina van New  ", PASSWORD, "DEVELOPER", "TECH_LEAD")
                        .with(SignedIn.as(admin, PlatformRole.ADMINISTRATOR)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.displayName").value("N. v. N."))
                .andExpect(jsonPath("$.email").value("N***@Example.org"))
                .andExpect(jsonPath("$.roles").value(contains("DEVELOPER", "TECH_LEAD")))
                .andExpect(jsonPath("$.active").value(true))
                .andExpect(jsonPath("$.lastSignInAt").isEmpty())
                .andReturn().getResponse().getContentAsString();
        long id = ((Number) JsonPath.read(body, "$.id")).longValue();

        List<UserRepresentation> found = IdentityProvider.realm().users().searchByEmail(email, true);
        assertThat(found).singleElement().satisfies(user -> {
            assertThat(user.isEnabled()).isTrue();
            assertThat(user.isEmailVerified()).isTrue();
            assertThat(user.getFirstName()).isEqualTo("Nina van");
            assertThat(user.getLastName()).isEqualTo("New");
        });
        Map<String, Object> row = db.queryForMap("SELECT email, full_name, idp_subject::text AS subject, is_active, "
                + "password_hash FROM user_account WHERE id = ?", id);
        assertThat(row.get("email")).isEqualTo(email);
        assertThat(row.get("full_name")).isEqualTo("Nina van New");
        assertThat(row.get("subject")).isEqualTo(found.getFirst().getId());
        assertThat(row.get("password_hash")).as("the platform stores no password").isNull();
        assertThat(db.queryForList("SELECT role_code FROM user_role WHERE user_id = ? ORDER BY role_code",
                String.class, id)).containsExactly("DEVELOPER", "TECH_LEAD");
        assertThat(TestAccounts.auditActors("user_account", id)).containsExactly(admin);
        assertThat(TestAccounts.auditActors("user_role", id + "/DEVELOPER")).endsWith(admin);
    }

    @Test
    void anEmailOfThePlatformInAnyLetterCaseIsTaken() throws Exception {
        mvc.perform(addUser(adminEmail.toUpperCase(Locale.ROOT), "Copy Cat", PASSWORD, "DEVELOPER")
                        .with(SignedIn.as(admin, PlatformRole.ADMINISTRATOR)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("EMAIL_TAKEN"));
        assertThat(IdentityProvider.realm().users().searchByEmail(adminEmail, true)).isEmpty();
    }

    @Test
    void anEmailThatOnlyKeycloakKnowsIsTakenToo() throws Exception {
        String email = "kc-only-" + UUID.randomUUID() + "@example.org";
        IdentityProvider.createUser(email, true);

        mvc.perform(addUser(email, "Kay Cee", PASSWORD, "DBA").with(SignedIn.as(admin, PlatformRole.ADMINISTRATOR)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("EMAIL_TAKEN"));
        assertThat(db.queryForObject("SELECT count(*) FROM user_account WHERE lower(email) = lower(?)", Long.class,
                email)).isZero();
    }

    @Test
    void aPasswordRefusedByThePasswordPolicyIsAFieldError() throws Exception {
        String email = "policy-" + UUID.randomUUID() + "@example.org";
        // the realm's policy forbids the user name (the e-mail) as password
        mvc.perform(addUser(email, "Paula Policy", email, "DEVELOPER").with(SignedIn.as(admin, PlatformRole.ADMINISTRATOR)))
                .andExpect(status().is(422))
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.fieldErrors[0].field").value("temporaryPassword"))
                .andExpect(jsonPath("$.fieldErrors[0].code").value("FORMAT"));
        assertThat(IdentityProvider.realm().users().searchByEmail(email, true)).isEmpty();
        assertThat(db.queryForObject("SELECT count(*) FROM user_account WHERE email = ?", Long.class, email)).isZero();
    }

    @Test
    void theRequestIsValidated() throws Exception {
        var asAdmin = SignedIn.as(admin, PlatformRole.ADMINISTRATOR);
        expectFieldError(addUser("not-an-email", "Name", PASSWORD, "DEVELOPER").with(asAdmin), "email", "FORMAT");
        expectFieldError(addUser("a@example.org", " ", PASSWORD, "DEVELOPER").with(asAdmin), "fullName", "REQUIRED");
        expectFieldError(addUser("a@example.org", "Name", "short", "DEVELOPER").with(asAdmin), "temporaryPassword",
                "TOO_SHORT");
        expectFieldError(addUser("a@example.org", "Name", PASSWORD).with(asAdmin), "roles", "REQUIRED");
        expectFieldError(addUser("a@example.org", "x".repeat(201), PASSWORD, "DBA").with(asAdmin), "fullName",
                "TOO_LONG");
        mvc.perform(post("/api/v1/users").with(SignedIn.csrfToken()).with(asAdmin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"a@example.org\",\"fullName\":\"N\",\"roles\":[\"OWNER\"],"
                                + "\"temporaryPassword\":\"" + PASSWORD + "\"}"))
                .andExpect(status().is(422))
                .andExpect(jsonPath("$.fieldErrors[0].code").value("FORMAT"));
    }

    @Test
    void onlyAnAdministratorMayAddUsers() throws Exception {
        String email = "nope-" + UUID.randomUUID() + "@example.org";
        for (PlatformRole role : List.of(PlatformRole.DEVELOPER, PlatformRole.TECH_LEAD, PlatformRole.DBA)) {
            mvc.perform(addUser(email, "No Body", PASSWORD, "DEVELOPER").with(SignedIn.as(developer, role)))
                    .andExpect(status().isForbidden());
        }
        assertThat(IdentityProvider.realm().users().searchByEmail(email, true)).isEmpty();
    }

    // ---------------------------------------------------------------- PATCH /users/{id}

    @Test
    void deactivationDisablesTheAccountAndTheKeycloakUser() throws Exception {
        String email = "leaving-" + UUID.randomUUID() + "@example.org";
        String body = mvc.perform(addUser(email, "Lea Ving", PASSWORD, "DEVELOPER")
                        .with(SignedIn.as(admin, PlatformRole.ADMINISTRATOR)))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        long id = ((Number) JsonPath.read(body, "$.id")).longValue();

        mvc.perform(deactivate(id, "{\"active\": false}").with(SignedIn.as(admin, PlatformRole.ADMINISTRATOR)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(id))
                .andExpect(jsonPath("$.active").value(false));

        assertThat(db.queryForObject("SELECT is_active FROM user_account WHERE id = ?", Boolean.class, id)).isFalse();
        assertThat(IdentityProvider.realm().users().searchByEmail(email, true).getFirst().isEnabled()).isFalse();
        assertThat(TestAccounts.auditActors("user_account", id)).containsExactly(admin, admin);

        // again: nothing changes, still 200
        mvc.perform(deactivate(id, "{\"active\": false}").with(SignedIn.as(admin, PlatformRole.ADMINISTRATOR)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(false));
        assertThat(TestAccounts.auditActors("user_account", id)).hasSize(2);
    }

    @Test
    void anAccountWithoutKeycloakUserCanBeDeactivated() throws Exception {
        long id = TestAccounts.create("Old Timer", PlatformRole.DBA);

        mvc.perform(deactivate(id, "{\"active\": false}").with(SignedIn.as(admin, PlatformRole.ADMINISTRATOR)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.displayName").value("O. T."))
                .andExpect(jsonPath("$.active").value(false));
    }

    @Test
    void theOwnAccountCannotBeDeactivated() throws Exception {
        mvc.perform(deactivate(admin, "{\"active\": false}").with(SignedIn.as(admin, PlatformRole.ADMINISTRATOR)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("OWN_ACCOUNT"));
        assertThat(db.queryForObject("SELECT is_active FROM user_account WHERE id = ?", Boolean.class, admin)).isTrue();
    }

    @Test
    void anUnknownUserIsNotFound() throws Exception {
        mvc.perform(deactivate(987654321L, "{\"active\": false}").with(SignedIn.as(admin, PlatformRole.ADMINISTRATOR)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
    }

    @Test
    void onlyActiveFalseIsAccepted() throws Exception {
        long id = TestAccounts.create("Stay Put", PlatformRole.DEVELOPER);
        var asAdmin = SignedIn.as(admin, PlatformRole.ADMINISTRATOR);
        expectFieldError(deactivate(id, "{\"active\": true}").with(asAdmin), "active", "FORMAT");
        expectFieldError(deactivate(id, "{}").with(asAdmin), "active", "REQUIRED");
        expectFieldError(deactivate(id, "{\"active\": false, \"roles\": []}").with(asAdmin), "roles", "FORMAT");
        assertThat(db.queryForObject("SELECT is_active FROM user_account WHERE id = ?", Boolean.class, id)).isTrue();
    }

    @Test
    void onlyAnAdministratorMayDeactivate() throws Exception {
        long id = TestAccounts.create("Safe Person", PlatformRole.DEVELOPER);
        for (PlatformRole role : List.of(PlatformRole.DEVELOPER, PlatformRole.TECH_LEAD, PlatformRole.DBA)) {
            mvc.perform(deactivate(id, "{\"active\": false}").with(SignedIn.as(developer, role)))
                    .andExpect(status().isForbidden());
        }
        assertThat(db.queryForObject("SELECT is_active FROM user_account WHERE id = ?", Boolean.class, id)).isTrue();
    }

    // ---------------------------------------------------------------- setUserRoles

    @Test
    void rolesAreReplacedAndAuditedAndTheSameSetAgainChangesNothing() throws Exception {
        long id = TestAccounts.create("Role Changer", PlatformRole.DEVELOPER);
        var asAdmin = SignedIn.as(admin, PlatformRole.ADMINISTRATOR);

        mvc.perform(roles(id, "[\"TECH_LEAD\",\"DBA\"]").with(asAdmin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(id))
                .andExpect(jsonPath("$.roles.length()").value(2))
                .andExpect(jsonPath("$.active").value(true));
        assertThat(db.queryForList("SELECT role_code FROM user_role WHERE user_id = ? ORDER BY 1", String.class, id))
                .containsExactly("DBA", "TECH_LEAD");
        // the audit trigger names the administrator for each row removed or added
        assertThat(TestAccounts.auditActors("user_role", id + "/DEVELOPER")).endsWith(admin);
        assertThat(TestAccounts.auditActors("user_role", id + "/DBA")).containsExactly(admin);

        mvc.perform(roles(id, "[\"DBA\",\"TECH_LEAD\",\"DBA\"]").with(asAdmin)).andExpect(status().isOk());
        assertThat(TestAccounts.auditActors("user_role", id + "/DBA")).hasSize(1);
    }

    @Test
    void theOwnAccountKeepsAdministrator() throws Exception {
        var asAdmin = SignedIn.as(admin, PlatformRole.ADMINISTRATOR);
        mvc.perform(roles(admin, "[\"DEVELOPER\"]").with(asAdmin))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("OWN_ACCOUNT"));
        assertThat(db.queryForList("SELECT role_code FROM user_role WHERE user_id = ?", String.class, admin))
                .containsExactly("ADMINISTRATOR");

        mvc.perform(roles(admin, "[\"ADMINISTRATOR\",\"DBA\"]").with(asAdmin)).andExpect(status().isOk());
        mvc.perform(roles(admin, "[\"ADMINISTRATOR\"]").with(asAdmin)).andExpect(status().isOk());
    }

    @Test
    void rolesAreValidatedAndAnUnknownUserIsNotFound() throws Exception {
        long id = TestAccounts.create("Keeps Roles", PlatformRole.DEVELOPER);
        var asAdmin = SignedIn.as(admin, PlatformRole.ADMINISTRATOR);
        expectFieldError(roles(id, "[]").with(asAdmin), "roles", "REQUIRED");
        mvc.perform(roles(id, "[\"OWNER\"]").with(asAdmin))
                .andExpect(status().is(422))
                .andExpect(jsonPath("$.fieldErrors[0].code").value("FORMAT"));
        mvc.perform(roles(987654321L, "[\"DBA\"]").with(asAdmin))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
        assertThat(db.queryForList("SELECT role_code FROM user_role WHERE user_id = ?", String.class, id))
                .containsExactly("DEVELOPER");
    }

    @Test
    void onlyAnAdministratorMayChangeRoles() throws Exception {
        long id = TestAccounts.create("Not Promoted", PlatformRole.DEVELOPER);
        for (PlatformRole role : List.of(PlatformRole.DEVELOPER, PlatformRole.TECH_LEAD, PlatformRole.DBA)) {
            mvc.perform(roles(id, "[\"ADMINISTRATOR\"]").with(SignedIn.as(developer, role)))
                    .andExpect(status().isForbidden());
        }
        assertThat(db.queryForList("SELECT role_code FROM user_role WHERE user_id = ?", String.class, id))
                .containsExactly("DEVELOPER");
    }

    // ---------------------------------------------------------------- helpers

    private void expectFieldError(MockHttpServletRequestBuilder request, String field, String code) throws Exception {
        mvc.perform(request)
                .andExpect(status().is(422))
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.fieldErrors[0].field").value(field))
                .andExpect(jsonPath("$.fieldErrors[0].code").value(code));
    }

    static MockHttpServletRequestBuilder addUser(String email, String fullName, String password, String... roles) {
        String roleList = String.join(",", java.util.Arrays.stream(roles).map(r -> "\"" + r + "\"").toList());
        return post("/api/v1/users").with(SignedIn.csrfToken()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"" + email + "\",\"fullName\":\"" + fullName + "\",\"roles\":[" + roleList
                        + "],\"temporaryPassword\":\"" + password + "\"}");
    }

    static MockHttpServletRequestBuilder deactivate(long id, String json) {
        return patch("/api/v1/users/" + id).with(SignedIn.csrfToken()).contentType(MediaType.APPLICATION_JSON)
                .content(json);
    }

    static MockHttpServletRequestBuilder roles(long id, String rolesJson) {
        return put("/api/v1/users/" + id + "/roles").with(SignedIn.csrfToken()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"roles\":" + rolesJson + "}");
    }
}
