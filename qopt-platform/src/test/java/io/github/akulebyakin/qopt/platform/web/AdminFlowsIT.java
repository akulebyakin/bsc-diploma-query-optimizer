package io.github.akulebyakin.qopt.platform.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import io.github.akulebyakin.qopt.platform.ingest.TestBatches;
import io.github.akulebyakin.qopt.platform.reference.PlatformRole;
import io.github.akulebyakin.qopt.platform.security.UserAccountRepository;
import io.github.akulebyakin.qopt.platform.testsupport.AbstractPostgresIT;
import io.github.akulebyakin.qopt.platform.testsupport.FormSignIn;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/**
 * Issue #62 end to end on PostgreSQL: project names unique in any letter case (ERR-03), the access key only in the
 * registration response, a new key locks out the old one, users and their deactivation, and database copies from the
 * folder of ADR 0010 with a real {@code pg_dump -Fc} file. Needs Docker.
 */
@ExtendWith(OutputCaptureExtension.class)
class AdminFlowsIT extends AbstractPostgresIT {

    static final Path DUMPS;

    static {
        try {
            DUMPS = Files.createTempDirectory("qopt-dumps");
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    @DynamicPropertySource
    static void snapshotFolder(DynamicPropertyRegistry registry) {
        registry.add("qopt.snapshots.dir", DUMPS::toString);
    }

    // test-only value, not a real credential
    static final String DBA_PASSWORD = "it-dba-password-123";

    @Autowired
    UserAccountRepository users;

    @Autowired
    PasswordEncoder encoder;

    private MockHttpSession admin() throws Exception {
        return FormSignIn.session(mvc, ADMIN_USER, ADMIN_PASSWORD);
    }

    private static String keyOf(String page) {
        Matcher m = Pattern.compile("id=\"access-key\"[^>]*value=\"([A-Za-z0-9_-]{43})\"").matcher(page);
        assertThat(m.find()).as("key field in the response").isTrue();
        return m.group(1);
    }

    @Test
    void keyIsShownOnlyOnceAndANewKeyLocksOutTheOldOne(CapturedOutput output) throws Exception {
        MockHttpSession session = admin();
        String registered = mvc.perform(post("/projects").session(session).with(csrf()).param("name", "PetClinic"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        String key = keyOf(registered);
        long id = jdbc.queryForObject("SELECT id FROM project WHERE name = 'PetClinic'", Long.class);

        // ERR-03 without regard to letter case
        String duplicate = mvc.perform(post("/projects").session(session).with(csrf()).param("name", "petclinic"))
                .andExpect(status().isConflict()).andReturn().getResponse().getContentAsString();
        assertThat(duplicate).contains("A project named &quot;petclinic&quot; already exists.").doesNotContain(key);
        assertThat(count("project")).isEqualTo(1);

        // the key is in no later page, and only its last 4 characters are on the connection page
        for (String url : List.of("/projects", "/projects/" + id + "/settings/connection",
                "/projects/" + id + "/settings/database-copies", "/projects/" + id + "/problems")) {
            String page = mvc.perform(get(url).session(session)).andExpect(status().isOk())
                    .andReturn().getResponse().getContentAsString();
            assertThat(page).as(url).doesNotContain(key);
        }
        String connection = mvc.perform(get("/projects/" + id + "/settings/connection").session(session))
                .andReturn().getResponse().getContentAsString();
        assertThat(connection).contains("••••" + key.substring(key.length() - 4));

        // data arrive: S-03 with the counts
        ingest(key, TestBatches.twoStatements()).andExpect(status().isAccepted());
        String statusCard = mvc.perform(get("/projects/" + id + "/settings/connection/status").session(session)
                        .param("since", "0"))
                .andReturn().getResponse().getContentAsString();
        assertThat(statusCard).contains("First queries received: 2 queries from");

        // a new key: the old one gets 401 at once, the new one works
        String renewed = mvc.perform(post("/projects/" + id + "/settings/connection/key").session(session).with(csrf()))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        String newKey = keyOf(renewed);
        assertThat(newKey).isNotEqualTo(key);
        ingest(key, TestBatches.twoStatements()).andExpect(status().isUnauthorized());
        ingest(newKey, TestBatches.twoStatements()).andExpect(status().isAccepted());

        assertThat(output.getAll()).doesNotContain(key).doesNotContain(newKey);
    }

    @Test
    void usersAreAddedOnceAndCannotDeactivateThemselves() throws Exception {
        MockHttpSession session = admin();
        mvc.perform(post("/admin/users").session(session).with(csrf()).param("email", "Dana.Dev@example.org")
                        .param("fullName", "Dana Developer").param("roles", "DEVELOPER")
                        .param("password", "temporary-password-1"))
                .andExpect(status().is3xxRedirection());
        String hash = jdbc.queryForObject("SELECT password_hash FROM user_account WHERE email = 'Dana.Dev@example.org'",
                String.class);
        assertThat(hash).startsWith("{bcrypt}").doesNotContain("temporary-password-1");
        mvc.perform(post("/admin/users").session(session).with(csrf()).param("email", "dana.dev@EXAMPLE.org")
                        .param("fullName", "Dana Again").param("roles", "DBA").param("password", "temporary-password-2"))
                .andExpect(status().isConflict());

        String list = mvc.perform(get("/admin/users").session(session)).andReturn().getResponse().getContentAsString();
        assertThat(list).contains(ADMIN_USER).doesNotContain("Dana.Dev@example.org").doesNotContain("Dana Developer");

        long admin = jdbc.queryForObject("SELECT id FROM user_account WHERE lower(email) = lower(?)", Long.class,
                ADMIN_USER);
        mvc.perform(post("/admin/users/" + admin + "/deactivate").session(session).with(csrf()));
        assertThat(jdbc.queryForObject("SELECT is_active FROM user_account WHERE id = ?", Boolean.class, admin)).isTrue();

        long dana = jdbc.queryForObject("SELECT id FROM user_account WHERE email = 'Dana.Dev@example.org'", Long.class);
        // a developer cannot open the users page
        MockHttpSession developer = FormSignIn.session(mvc, "dana.dev@example.org", "temporary-password-1");
        mvc.perform(get("/admin/users").session(developer)).andExpect(status().isForbidden());

        mvc.perform(post("/admin/users/" + dana + "/deactivate").session(session).with(csrf()));
        assertThat(FormSignIn.post(mvc, "dana.dev@example.org", "temporary-password-1").getResponse()
                .getRedirectedUrl()).isEqualTo("/login?error=ERR-02");
    }

    @Test
    void databaseCopiesComeFromTheConfiguredFolder() throws Exception {
        users.create("dina.dba@example.org", "Dina DBA", encoder.encode(DBA_PASSWORD), List.of(PlatformRole.DBA));
        MockHttpSession dba = FormSignIn.session(mvc, "dina.dba@example.org", DBA_PASSWORD);
        String token = registerProject("orders");
        long id = jdbc.queryForObject("SELECT id FROM project WHERE name = 'orders'", Long.class);
        String url = "/projects/" + id + "/settings/database-copies";

        customFormatDump("qopt", DUMPS.resolve("qopt.dump"));
        Files.writeString(DUMPS.resolve("notes.txt"), "not a dump", StandardCharsets.UTF_8);

        mvc.perform(post(url).session(dba).with(csrf()).param("fileName", "qopt.dump"))
                .andExpect(status().is3xxRedirection());
        assertThat(jdbc.queryForObject("SELECT server_version FROM database_snapshot WHERE project_id = ?",
                String.class, id)).isEqualTo("18.0");
        assertThat(jdbc.queryForObject("SELECT size_bytes FROM database_snapshot WHERE project_id = ?", Long.class, id))
                .isEqualTo(Files.size(DUMPS.resolve("qopt.dump")));

        String again = mvc.perform(post(url).session(dba).with(csrf()).param("fileName", "qopt.dump"))
                .andExpect(status().isBadRequest()).andReturn().getResponse().getContentAsString();
        assertThat(again).contains("This file is already registered as qopt.dump on ");
        assertThat(mvc.perform(post(url).session(dba).with(csrf()).param("fileName", "notes.txt"))
                .andReturn().getResponse().getContentAsString())
                .contains("This file is not a pg_dump custom-format file.");
        for (String name : List.of("missing.dump", "../etc/passwd", "/etc/passwd")) {
            assertThat(mvc.perform(post(url).session(dba).with(csrf()).param("fileName", name))
                    .andExpect(status().isBadRequest()).andReturn().getResponse().getContentAsString())
                    .as(name).contains("in the folder for database copies");
        }
        assertThat(count("database_snapshot")).isEqualTo(1);
        assertThat(mvc.perform(get(url).session(dba)).andReturn().getResponse().getContentAsString())
                .contains("qopt.dump", "18.0", "D. D.");
        assertThat(token).isNotBlank();
    }
}
