package io.github.akulebyakin.qopt.platform.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.sql.SQLException;
import java.util.List;

import io.github.akulebyakin.qopt.platform.reference.PlatformRole;
import io.github.akulebyakin.qopt.platform.testsupport.AbstractPostgresIT;
import io.github.akulebyakin.qopt.platform.testsupport.FormSignIn;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Users and roles in the database (GitHub issue #44, US7.2): sign-in by e-mail regardless of case, inactive users
 * refused, only bcrypt / Argon2id hashes accepted by the database, the signed-in user's id visible to the database
 * inside a transaction. Needs Docker. Passwords below are test-only values, not real credentials.
 */
class UserAccountIT extends AbstractPostgresIT {

    private static final String PASSWORD = "anna-test-only-password";

    @Autowired
    UserAccountRepository users;

    @Autowired
    PasswordEncoder encoder;

    @Autowired
    PlatformTransactionManager transactionManager;

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    private long createAnna(PlatformRole role) {
        return users.create("anna@example.org", "Anna Petrova", encoder.encode(PASSWORD), List.of(role));
    }

    @Test
    void userWithBcryptHashSignsIn() throws Exception {
        long id = createAnna(PlatformRole.ADMINISTRATOR);
        assertThat(jdbc.queryForObject("SELECT password_hash FROM user_account WHERE id = ?", String.class, id))
                .startsWith("{bcrypt}$2a$10$");
        mvc.perform(get("/projects").session(FormSignIn.session(mvc, "anna@example.org", PASSWORD)))
                .andExpect(status().isOk());
        assertThat(FormSignIn.post(mvc, "anna@example.org", "wrong").getResponse().getRedirectedUrl())
                .isEqualTo("/login?error=ERR-01");
    }

    @Test
    void inactiveUserCannotSignIn() throws Exception {
        long id = createAnna(PlatformRole.ADMINISTRATOR);
        jdbc.update("UPDATE user_account SET is_active = false WHERE id = ?", id);
        assertThat(FormSignIn.post(mvc, "anna@example.org", PASSWORD).getResponse().getRedirectedUrl())
                .isEqualTo("/login?error=ERR-02");
        mvc.perform(get("/api/v1/projects/1/problems").with(httpBasic("anna@example.org", PASSWORD)))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void emailIsMatchedRegardlessOfCaseAndSignInIsRecorded() throws Exception {
        long id = createAnna(PlatformRole.ADMINISTRATOR);
        assertThat(jdbc.queryForObject("SELECT last_login_at FROM user_account WHERE id = ?", Object.class, id))
                .isNull();
        FormSignIn.session(mvc, "ANNA@EXAMPLE.ORG", PASSWORD);
        assertThat(jdbc.queryForObject("SELECT last_login_at FROM user_account WHERE id = ?", Object.class, id))
                .isNotNull();
    }

    @Test
    void rolesBecomeAuthorities() throws Exception {
        createAnna(PlatformRole.DEVELOPER);
        // signed in: a developer sees the project list but cannot register projects or use the API
        var session = FormSignIn.session(mvc, "anna@example.org", PASSWORD);
        mvc.perform(get("/projects").session(session)).andExpect(status().isOk());
        mvc.perform(post("/projects").session(session).with(csrf()).param("name", "x"))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/projects/1/problems").with(httpBasic("anna@example.org", PASSWORD)))
                .andExpect(status().isForbidden());
        assertThat(new JdbcUserDetailsService(users).loadUserByUsername("Anna@Example.org").getAuthorities())
                .extracting(Object::toString).containsExactly("ROLE_DEVELOPER");
    }

    @Test
    void duplicateEmailInOtherLetterCaseIsRejected() {
        createAnna(PlatformRole.DEVELOPER);
        assertThatThrownBy(() -> users.create("Anna@Example.ORG", "Anna P", encoder.encode(PASSWORD), List.of()))
                .rootCause().isInstanceOf(SQLException.class)
                .extracting(e -> ((SQLException) e).getSQLState()).isEqualTo("23505");
    }

    @Test
    void md5AndPlainTextPasswordsAreRejectedByTheDatabase() {
        for (String hashExpression : List.of("md5('x')", "'plain-text-password'",
                "encode(sha256('x'::bytea), 'hex')")) {
            assertThatThrownBy(() -> jdbc.update("INSERT INTO user_account (email, full_name, password_hash)"
                    + " VALUES ('weak@example.org', 'Weak', " + hashExpression + ")"))
                    .as(hashExpression)
                    .rootCause().isInstanceOf(SQLException.class)
                    .extracting(e -> ((SQLException) e).getSQLState()).isEqualTo("23514");
        }
    }

    @Test
    void transactionOfASignedInUserCarriesTheUserId() {
        long id = createAnna(PlatformRole.DEVELOPER);
        PlatformUser anna = (PlatformUser) new JdbcUserDetailsService(users).loadUserByUsername("anna@example.org");
        TransactionTemplate tx = new TransactionTemplate(transactionManager);

        assertThat((String) tx.execute(s -> currentUserSetting())).isNullOrEmpty();

        SecurityContextHolder.getContext().setAuthentication(
                UsernamePasswordAuthenticationToken.authenticated(anna, null, anna.getAuthorities()));
        assertThat((String) tx.execute(s -> currentUserSetting())).isEqualTo(Long.toString(id));

        // SET LOCAL ends with the transaction: nothing is left on the pooled connection
        SecurityContextHolder.clearContext();
        assertThat((String) tx.execute(s -> currentUserSetting())).isNullOrEmpty();
        assertThat(currentUserSetting()).isNullOrEmpty();
    }

    private String currentUserSetting() {
        return jdbc.queryForObject("SELECT current_setting('qopt.current_user_id', true)", String.class);
    }

    @Test
    void administratorFromEnvironmentWasCreatedAtStartup() {
        assertThat(jdbc.queryForObject("""
                SELECT count(*) FROM user_account u JOIN user_role r ON r.user_id = u.id
                WHERE lower(u.email) = lower(?) AND r.role_code = 'ADMINISTRATOR' AND u.is_active""",
                Integer.class, ADMIN_USER)).isEqualTo(1);
    }
}
