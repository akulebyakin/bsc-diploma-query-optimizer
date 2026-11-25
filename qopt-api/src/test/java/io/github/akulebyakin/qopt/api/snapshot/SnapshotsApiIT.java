package io.github.akulebyakin.qopt.api.snapshot;

import static io.github.akulebyakin.qopt.api.testsupport.StatementCounts.assertStatementCount;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.jayway.jsonpath.JsonPath;
import io.github.akulebyakin.qopt.api.testsupport.AbstractApiIT;
import io.github.akulebyakin.qopt.api.testsupport.ApiDatabase;
import io.github.akulebyakin.qopt.api.testsupport.SignedIn;
import io.github.akulebyakin.qopt.api.testsupport.SnapshotFolder;
import io.github.akulebyakin.qopt.api.testsupport.TestAccounts;
import io.github.akulebyakin.qopt.commons.reference.PlatformRole;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** Database copies end to end (B8): {@code listSnapshots} and {@code addSnapshot} with files in the test folder. */
class SnapshotsApiIT extends AbstractApiIT {

    static long dba;
    static long developer;

    final JdbcTemplate db = ApiDatabase.adminJdbc();
    long project;

    @BeforeAll
    static void accounts() {
        dba = TestAccounts.create("Dora Baker", PlatformRole.DBA);
        developer = TestAccounts.create("Dev Eloper", PlatformRole.DEVELOPER);
    }

    @BeforeEach
    void newProject() {
        project = db.queryForObject("INSERT INTO project (name, token_sha256) VALUES (?, sha256(?::bytea)) "
                + "RETURNING id", Long.class, "copies-" + UUID.randomUUID(), UUID.randomUUID().toString());
    }

    @Test
    void aNewProjectHasNoCopiesAndTheFolderIsConfigured() throws Exception {
        mvc.perform(get(path(project)).with(SignedIn.as(developer, PlatformRole.DEVELOPER)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(0))
                .andExpect(jsonPath("$.folderConfigured").value(true));
    }

    @Test
    void aDbaRegistersADumpAndEveryoneSeesIt() throws Exception {
        String file = SnapshotFolder.dump("18.0");
        byte[] content = Files.readAllBytes(Path.of(SnapshotFolder.path(), file));

        String body = mvc.perform(add(project, file).with(SignedIn.as(dba, PlatformRole.DBA)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.fileName").value(file))
                .andExpect(jsonPath("$.serverVersion").value("18.0"))
                .andExpect(jsonPath("$.sizeBytes").value(content.length))
                .andExpect(jsonPath("$.registeredBy").value("D. B."))
                .andExpect(jsonPath("$.registeredAt").isNotEmpty())
                .andReturn().getResponse().getContentAsString();
        long id = ((Number) JsonPath.read(body, "$.id")).longValue();

        Map<String, Object> row = db.queryForMap("SELECT project_id, file_sha256, registered_by_user_id "
                + "FROM database_snapshot WHERE id = ?", id);
        assertThat(((Number) row.get("project_id")).longValue()).isEqualTo(project);
        assertThat(row.get("file_sha256"))
                .isEqualTo(HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(content)));
        assertThat(((Number) row.get("registered_by_user_id")).longValue()).isEqualTo(dba);
        assertThat(TestAccounts.auditActors("database_snapshot", id)).containsExactly(dba);

        mvc.perform(get(path(project)).with(SignedIn.as(developer, PlatformRole.DEVELOPER)))
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].id").value(id))
                .andExpect(jsonPath("$.items[0].registeredBy").value("D. B."));
        mvc.perform(get("/api/v1/projects/" + project).with(SignedIn.as(developer, PlatformRole.DEVELOPER)))
                .andExpect(jsonPath("$.hasSnapshot").value(true));
    }

    @Test
    void theSameFileTwiceIsAConflictEvenUnderAnotherName() throws Exception {
        String file = SnapshotFolder.dump("17.2");
        mvc.perform(add(project, file).with(SignedIn.as(dba, PlatformRole.DBA))).andExpect(status().isCreated());

        for (String name : List.of(file, SnapshotFolder.copyOf(file))) {
            mvc.perform(add(project, name).with(SignedIn.as(dba, PlatformRole.DBA)))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.code").value("SNAPSHOT_EXISTS"));
        }
        assertThat(db.queryForObject("SELECT count(*) FROM database_snapshot WHERE project_id = ?", Long.class, project))
                .isEqualTo(1);
    }

    @Test
    void theSameFileMayBeRegisteredForAnotherProject() throws Exception {
        String file = SnapshotFolder.dump("16.4");
        mvc.perform(add(project, file).with(SignedIn.as(dba, PlatformRole.DBA))).andExpect(status().isCreated());
        newProject();
        mvc.perform(add(project, file).with(SignedIn.as(dba, PlatformRole.DBA))).andExpect(status().isCreated());
    }

    @Test
    void aFileOutsideTheFolderOrMissingIsNotInTheFolder() throws Exception {
        for (String name : List.of("missing-" + UUID.randomUUID() + ".dump", "../etc/passwd", ".hidden.dump",
                "sub/dir.dump")) {
            mvc.perform(add(project, name).with(SignedIn.as(dba, PlatformRole.DBA)))
                    .andExpect(status().is(422))
                    .andExpect(jsonPath("$.code").value("SNAPSHOT_NOT_IN_FOLDER"));
        }
    }

    @Test
    void aFileThatIsNotACustomFormatDumpIsRefused() throws Exception {
        mvc.perform(add(project, SnapshotFolder.plainSql()).with(SignedIn.as(dba, PlatformRole.DBA)))
                .andExpect(status().is(422))
                .andExpect(jsonPath("$.code").value("SNAPSHOT_FORMAT"));
    }

    @Test
    void aDumpOfAnUnsupportedVersionIsRefused() throws Exception {
        for (String version : List.of("8.4", "19.0")) {
            mvc.perform(add(project, SnapshotFolder.dump(version)).with(SignedIn.as(dba, PlatformRole.DBA)))
                    .andExpect(status().is(422))
                    .andExpect(jsonPath("$.code").value("SNAPSHOT_VERSION"));
        }
    }

    @Test
    void theFileNameIsRequiredAndAtMost255Characters() throws Exception {
        mvc.perform(post(path(project)).with(SignedIn.csrfToken()).contentType(MediaType.APPLICATION_JSON).content("{}")
                        .with(SignedIn.as(dba, PlatformRole.DBA)))
                .andExpect(status().is(422))
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.fieldErrors[0].field").value("fileName"))
                .andExpect(jsonPath("$.fieldErrors[0].code").value("REQUIRED"));
        mvc.perform(add(project, "a".repeat(256)).with(SignedIn.as(dba, PlatformRole.DBA)))
                .andExpect(status().is(422))
                .andExpect(jsonPath("$.fieldErrors[0].code").value("TOO_LONG"));
    }

    @Test
    void onlyADbaMayAddACopy() throws Exception {
        String file = SnapshotFolder.dump("18.0");
        for (PlatformRole role : List.of(PlatformRole.DEVELOPER, PlatformRole.TECH_LEAD, PlatformRole.ADMINISTRATOR)) {
            mvc.perform(add(project, file).with(SignedIn.as(developer, role)))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value("FORBIDDEN"));
        }
    }

    @Test
    void anUnknownProjectIsNotFound() throws Exception {
        mvc.perform(get(path(987654321L)).with(SignedIn.as(developer, PlatformRole.DEVELOPER)))
                .andExpect(status().isNotFound());
        mvc.perform(add(987654321L, SnapshotFolder.dump("18.0")).with(SignedIn.as(dba, PlatformRole.DBA)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
    }

    @Test
    void theListNeedsTheSameStatementsForOneAndForFiftyCopies() throws Exception {
        insertCopies(1);
        MockHttpServletRequestBuilder list = get(path(project)).with(SignedIn.as(developer, PlatformRole.DEVELOPER));
        assertStatementCount(mvc, statements, list, 3).andExpect(jsonPath("$.items.length()").value(1));
        long one = statements.count();
        insertCopies(49);
        assertStatementCount(mvc, statements, list, 3).andExpect(jsonPath("$.items.length()").value(50));
        assertThat(statements.count()).isEqualTo(one);
    }

    private void insertCopies(int count) {
        for (int i = 0; i < count; i++) {
            db.update("INSERT INTO database_snapshot (project_id, file_name, file_sha256, size_bytes, server_version, "
                    + "registered_by_user_id) VALUES (?, ?, encode(sha256(?::bytea), 'hex'), 1, '18.0', ?)",
                    project, "bulk-" + i + ".dump", UUID.randomUUID().toString(), i % 2 == 0 ? dba : developer);
        }
    }

    private static String path(long projectId) {
        return "/api/v1/projects/" + projectId + "/snapshots";
    }

    private static MockHttpServletRequestBuilder add(long projectId, String fileName) {
        return post(path(projectId)).with(SignedIn.csrfToken()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"fileName\":\"" + fileName + "\"}");
    }
}
