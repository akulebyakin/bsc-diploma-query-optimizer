package io.github.akulebyakin.qopt.api.user;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;

import io.github.akulebyakin.qopt.api.testsupport.AbstractApiIT;
import io.github.akulebyakin.qopt.api.testsupport.ApiDatabase;
import io.github.akulebyakin.qopt.api.testsupport.IdentityProvider;
import io.github.akulebyakin.qopt.api.testsupport.SignedIn;
import io.github.akulebyakin.qopt.api.testsupport.TestAccounts;
import io.github.akulebyakin.qopt.commons.reference.PlatformRole;

import org.junit.jupiter.api.Test;
import org.keycloak.representations.idm.UserRepresentation;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** The profile page's operations {@code getProfile} and {@code updateProfile} (ADR 0056) end to end. */
class ProfileApiIT extends AbstractApiIT {

    final JdbcTemplate db = ApiDatabase.adminJdbc();

    @Test
    void everyRoleReadsTheOwnAccountInClear() throws Exception {
        String email = "Pia.Profile-" + UUID.randomUUID() + "@Example.org";
        long id = TestAccounts.create(email, "Pia Profile", PlatformRole.DBA, PlatformRole.DEVELOPER);

        mvc.perform(get("/api/v1/profile").with(SignedIn.as(id, PlatformRole.DBA, PlatformRole.DEVELOPER)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(id))
                .andExpect(jsonPath("$.fullName").value("Pia Profile"))
                .andExpect(jsonPath("$.email").value(email))
                .andExpect(jsonPath("$.roles").value(contains("DEVELOPER", "DBA")))
                .andExpect(jsonPath("$.lastSignInAt").isEmpty());
    }

    @Test
    void renamingStoresTheNameAndSetsItInKeycloak() throws Exception {
        String email = "rene.rename-" + UUID.randomUUID() + "@example.org";
        UUID subject = IdentityProvider.createUser(email, true);
        long id = TestAccounts.create(email, "Rene Rename", PlatformRole.DEVELOPER);
        db.update("UPDATE user_account SET idp_subject = ? WHERE id = ?", subject, id);

        mvc.perform(rename("  Renate   van Rename  ").with(SignedIn.as(id, PlatformRole.DEVELOPER)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fullName").value("Renate van Rename"))
                .andExpect(jsonPath("$.email").value(email));

        assertThat(db.queryForObject("SELECT full_name FROM user_account WHERE id = ?", String.class, id))
                .isEqualTo("Renate van Rename");
        assertThat(TestAccounts.auditActors("user_account", id)).as("the user changed the own row").endsWith(id);
        UserRepresentation identity = IdentityProvider.realm().users().get(subject.toString()).toRepresentation();
        assertThat(identity.getFirstName()).isEqualTo("Renate van");
        assertThat(identity.getLastName()).isEqualTo("Rename");
        assertThat(identity.getEmail()).isEqualTo(email);
        assertThat(identity.isEmailVerified()).as("the other attributes are kept").isTrue();

        mvc.perform(get("/api/v1/session").with(SignedIn.as(id, PlatformRole.DEVELOPER)))
                .andExpect(jsonPath("$.displayName").value("R. v. R."));
    }

    @Test
    void anAccountWithoutKeycloakUserIsRenamedInThePlatform() throws Exception {
        long id = TestAccounts.create("Una Linked", PlatformRole.TECH_LEAD);

        mvc.perform(rename("Una Unlinked").with(SignedIn.as(id, PlatformRole.TECH_LEAD)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fullName").value("Una Unlinked"));
    }

    @Test
    void aBlankOrTooLongNameIsRefused() throws Exception {
        long id = TestAccounts.create("Val Idation", PlatformRole.DEVELOPER);
        for (String name : new String[] {" ", "x".repeat(201)}) {
            mvc.perform(rename(name).with(SignedIn.as(id, PlatformRole.DEVELOPER)))
                    .andExpect(status().is(422))
                    .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                    .andExpect(jsonPath("$.fieldErrors[0].field").value("fullName"));
        }
        assertThat(db.queryForObject("SELECT full_name FROM user_account WHERE id = ?", String.class, id))
                .isEqualTo("Val Idation");
    }

    @Test
    void aGuestIsRefused() throws Exception {
        mvc.perform(get("/api/v1/profile")).andExpect(status().isUnauthorized());
    }

    static MockHttpServletRequestBuilder rename(String fullName) {
        return patch("/api/v1/profile").with(SignedIn.csrfToken()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"fullName\":\"" + fullName + "\"}");
    }
}
