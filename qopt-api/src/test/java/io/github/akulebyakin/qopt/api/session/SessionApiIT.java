package io.github.akulebyakin.qopt.api.session;

import io.github.akulebyakin.qopt.api.testsupport.AbstractApiIT;
import io.github.akulebyakin.qopt.api.testsupport.ApiDatabase;
import io.github.akulebyakin.qopt.api.testsupport.SignedIn;
import io.github.akulebyakin.qopt.commons.reference.PlatformRole;
import org.junit.jupiter.api.Test;

import org.springframework.http.MediaType;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Operation {@code getSession} (contract schema {@code CurrentUser}). */
class SessionApiIT extends AbstractApiIT {

    @Test
    void theSignedInUserGetsMaskedNameOwnEmailAndCurrentRoles() throws Exception {
        long id = accountId("Denis.Dev@Example.org");
        // authorities of the session do not matter: roles are read from user_role
        statements.reset();
        mvc.perform(get("/api/v1/session").with(SignedIn.as(id, PlatformRole.ADMINISTRATOR)))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.id").value(id))
                .andExpect(jsonPath("$.displayName").value("D. D."))
                .andExpect(jsonPath("$.email").value("Denis.Dev@Example.org"))
                .andExpect(jsonPath("$.roles.length()").value(1))
                .andExpect(jsonPath("$.roles[0]").value("DEVELOPER"))
                .andExpect(jsonPath("$.lastProjectId").isEmpty());
        // set_config of the acting user (CurrentUserJpaTransactionManager) and one query for profile and roles
        assertThat(statements.count()).isEqualTo(2);
    }

    @Test
    void aUserWithSeveralRolesGetsAllOfThem() throws Exception {
        mvc.perform(get("/api/v1/session").with(SignedIn.as(accountId("timur.lead@example.org"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.roles[0]").value("DEVELOPER"))
                .andExpect(jsonPath("$.roles[1]").value("TECH_LEAD"));
    }

    @Test
    void aGuestGetsNoContent() throws Exception {
        mvc.perform(get("/api/v1/session")).andExpect(status().isNoContent());
    }

    @Test
    void aSessionOfADeactivatedOrUnknownAccountShowsAsGuest() throws Exception {
        mvc.perform(get("/api/v1/session").with(SignedIn.as(accountId("irina.former@example.org"))))
                .andExpect(status().isNoContent());
        mvc.perform(get("/api/v1/session").with(SignedIn.as(987_654_321L))).andExpect(status().isNoContent());
    }

    private static long accountId(String email) {
        return ApiDatabase.adminJdbc().queryForObject("SELECT id FROM user_account WHERE email = ?", Long.class,
                email);
    }
}
