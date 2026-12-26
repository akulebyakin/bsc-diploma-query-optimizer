package io.github.akulebyakin.qopt.api.snapshot;

import static io.github.akulebyakin.qopt.api.testsupport.StatementCounts.assertStatementCount;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.Arrays;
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
import org.springframework.test.web.servlet.ResultActions;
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
    void aDbaOrAnAdministratorMayAddACopy() throws Exception {
        String file = SnapshotFolder.dump("18.0");
        for (PlatformRole role : List.of(PlatformRole.DEVELOPER, PlatformRole.TECH_LEAD)) {
            mvc.perform(add(project, file).with(SignedIn.as(developer, role)))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value("FORBIDDEN"));
            mvc.perform(get(path(project)).with(SignedIn.as(developer, role)))
                    .andExpect(jsonPath("$.folder").doesNotExist())
                    .andExpect(jsonPath("$.upload").doesNotExist());
        }
        mvc.perform(add(project, file).with(SignedIn.as(dba, PlatformRole.ADMINISTRATOR)))
                .andExpect(status().isCreated());
    }

    @Test
    void theListShowsTheFolderOnTheHostItsFilesAndTheUploadLimits() throws Exception {
        String file = SnapshotFolder.dump("18.0");
        long size = Files.size(Path.of(SnapshotFolder.path(), file));
        mvc.perform(get(path(project)).with(SignedIn.as(dba, PlatformRole.DBA)))
                .andExpect(jsonPath("$.folder.path").value("/srv/qopt/snapshots"))
                .andExpect(jsonPath("$.folder.files[?(@.fileName == '" + file + "')].sizeBytes").value((int) size))
                .andExpect(jsonPath("$.upload.maxBytes").value(2L * 1024 * 1024 * 1024))
                .andExpect(jsonPath("$.upload.partBytes").value(8 * 1024 * 1024));
    }

    @Test
    void aFileUploadedInPartsBecomesACopyAndItsFileIsErasedWithIt() throws Exception {
        byte[] dump = dumpOf(2500);
        String upload = start("my shop.dump", dump.length);
        send(upload, 0, dump, 1024).andExpect(status().isOk()).andExpect(jsonPath("$.offset").value(1024));

        // the page is opened again: the same file continues where it stopped
        assertThat(start("my shop.dump", dump.length)).isEqualTo(upload);
        send(upload, 0, dump, 1024).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SNAPSHOT_UPLOAD_OFFSET"))
                .andExpect(jsonPath("$.offset").value(1024));
        complete(upload).andExpect(status().isConflict());
        send(upload, 1024, dump, 1024).andExpect(status().isOk());
        send(upload, 2048, dump, 452).andExpect(status().isOk());

        String body = complete(upload).andExpect(status().isCreated())
                .andExpect(jsonPath("$.fileName").value("my-shop.dump"))
                .andExpect(jsonPath("$.sizeBytes").value(2500))
                .andExpect(jsonPath("$.uploaded").value(true))
                .andReturn().getResponse().getContentAsString();
        long id = ((Number) JsonPath.read(body, "$.id")).longValue();
        Path stored = Path.of(SnapshotFolder.uploadPath(), upload + ".dump");
        assertThat(stored).hasBinaryContent(dump);

        mvc.perform(delete(path(project) + "/" + id).with(SignedIn.csrfToken())
                .with(SignedIn.as(dba, PlatformRole.DBA))).andExpect(status().isNoContent());
        assertThat(stored).doesNotExist();
        assertThat(db.queryForObject("SELECT count(*) FROM database_snapshot WHERE id = ? AND file_deleted_at IS NOT "
                + "NULL", Long.class, id)).as("the row stays for the results").isEqualTo(1);
        mvc.perform(get(path(project)).with(SignedIn.as(developer, PlatformRole.DEVELOPER)))
                .andExpect(jsonPath("$.items.length()").value(0));
        mvc.perform(get("/api/v1/projects/" + project).with(SignedIn.as(developer, PlatformRole.DEVELOPER)))
                .andExpect(jsonPath("$.hasSnapshot").value(false));

        // the same file may come back
        String again = start("my shop.dump", dump.length);
        for (int offset = 0; offset < dump.length; offset += 1024) {
            send(again, offset, dump, Math.min(1024, dump.length - offset)).andExpect(status().isOk());
        }
        complete(again).andExpect(status().isCreated());
    }

    @Test
    void aWrongFileIsRefusedAndRemovedWithItsFirstPart() throws Exception {
        byte[] text = "-- PostgreSQL database dump, plain SQL".getBytes(StandardCharsets.US_ASCII);
        String upload = start("plain.sql", text.length);
        send(upload, 0, text, text.length).andExpect(status().is(422))
                .andExpect(jsonPath("$.code").value("SNAPSHOT_FORMAT"));
        assertThat(Path.of(SnapshotFolder.uploadPath(), upload + ".part")).doesNotExist();
    }

    @Test
    void aFileOverTheLimitIsRefusedBeforeAnythingIsSent() throws Exception {
        mvc.perform(startRequest("big.dump", 2L * 1024 * 1024 * 1024 + 1)).andExpect(status().is(422))
                .andExpect(jsonPath("$.code").value("SNAPSHOT_TOO_LARGE"))
                .andExpect(jsonPath("$.maxBytes").value(2L * 1024 * 1024 * 1024));
    }

    @Test
    void aCancelledUploadIsGone() throws Exception {
        String upload = start("shop.dump", 100);
        mvc.perform(delete(uploads() + "/" + upload).with(SignedIn.csrfToken())
                .with(SignedIn.as(dba, PlatformRole.DBA))).andExpect(status().isNoContent());
        complete(upload).andExpect(status().isNotFound());
    }

    @Test
    void aCopyOfAnotherProjectCannotBeDeleted() throws Exception {
        insertCopies(1);
        long id = db.queryForObject("SELECT id FROM database_snapshot WHERE project_id = ?", Long.class, project);
        newProject();
        mvc.perform(delete(path(project) + "/" + id).with(SignedIn.csrfToken())
                .with(SignedIn.as(dba, PlatformRole.DBA))).andExpect(status().isNotFound());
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
        assertStatementCount(mvc, statements, list, 4).andExpect(jsonPath("$.items.length()").value(1));
        long one = statements.count();
        insertCopies(49);
        assertStatementCount(mvc, statements, list, 4).andExpect(jsonPath("$.items.length()").value(50));
        assertThat(statements.count()).isEqualTo(one);
    }

    private void insertCopies(int count) {
        for (int i = 0; i < count; i++) {
            db.update("INSERT INTO database_snapshot (project_id, file_name, file_sha256, size_bytes, server_version, "
                    + "registered_by_user_id) VALUES (?, ?, encode(sha256(?::bytea), 'hex'), 1, '18.0', ?)",
                    project, "bulk-" + i + ".dump", UUID.randomUUID().toString(), i % 2 == 0 ? dba : developer);
        }
    }

    /** A dump header followed by zeros. */
    private static byte[] dumpOf(int size) {
        return Arrays.copyOf(SnapshotFolder.header("18.0"), size);
    }

    private String uploads() {
        return "/api/v1/projects/" + project + "/snapshot-uploads";
    }

    private MockHttpServletRequestBuilder startRequest(String fileName, long size) {
        return post(uploads()).with(SignedIn.csrfToken()).with(SignedIn.as(dba, PlatformRole.DBA))
                .contentType(MediaType.APPLICATION_JSON).content("{\"fileName\":\"" + fileName + "\",\"sizeBytes\":"
                        + size + ",\"lastModified\":1000}");
    }

    private String start(String fileName, long size) throws Exception {
        return JsonPath.read(mvc.perform(startRequest(fileName, size)).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(), "$.id");
    }

    private ResultActions send(String upload, int offset, byte[] file, int length)
            throws Exception {
        return mvc.perform(put(uploads() + "/" + upload).param("offset", String.valueOf(offset))
                .with(SignedIn.csrfToken()).with(SignedIn.as(dba, PlatformRole.DBA))
                .contentType(MediaType.APPLICATION_OCTET_STREAM)
                .content(Arrays.copyOfRange(file, offset, offset + length)));
    }

    private ResultActions complete(String upload) throws Exception {
        return mvc.perform(post(uploads() + "/" + upload + "/complete").with(SignedIn.csrfToken())
                .with(SignedIn.as(dba, PlatformRole.DBA)));
    }

    private static String path(long projectId) {
        return "/api/v1/projects/" + projectId + "/snapshots";
    }

    private static MockHttpServletRequestBuilder add(long projectId, String fileName) {
        return post(path(projectId)).with(SignedIn.csrfToken()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"fileName\":\"" + fileName + "\"}");
    }
}
