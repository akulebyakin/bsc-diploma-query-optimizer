package io.github.akulebyakin.qopt.worker.analysis;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

import io.github.akulebyakin.qopt.worker.testsupport.AbstractWorkerIT;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/**
 * The analysis copy of ADR 0005 (amendment "wave 3"): without {@code qopt.analysis.jdbc-url} the worker restores the
 * project's latest registered snapshot into a fresh container with {@code qopt-replay}, takes the execution plans
 * there, records the snapshot with the run and removes the container. Without a usable copy the run still stores the
 * N+1 findings and says why plans are missing. Needs Docker.
 */
class AnalysisCopyIT extends AbstractWorkerIT {

    static final Path COPIES;
    static final Path UPLOADS;

    static {
        try {
            COPIES = Files.createTempDirectory("qopt-copies");
            UPLOADS = Files.createTempDirectory("qopt-uploads");
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    @DynamicPropertySource
    static void copies(DynamicPropertyRegistry registry) {
        registry.add("qopt.snapshots.dir", COPIES::toString);
        registry.add("qopt.snapshots.upload-dir", UPLOADS::toString);
        registry.add("qopt.analysis.restore-snapshot", () -> "true");
    }

    @BeforeAll
    static void dumpOfThePetClinicCopy() {
        createDatabase("petclinic_dump_source", "/petclinic/schema.sql", "/petclinic/scale-data.sql");
        customFormatDump("petclinic_dump_source", COPIES.resolve("petclinic.dump"));
    }

    @Autowired
    AnalysisService service;

    @Autowired
    AnalysisCopies copies;

    private long spike() {
        long project = fixtures.project("petclinic");
        SpikeBatches s = SpikeBatches.start();
        fixtures.batch(project, SpikeBatches.ownerList(s, "req-abc", 3, 3, 3, 3, 2));
        fixtures.batch(project, SpikeBatches.ownerList(s, "req-page3", 4, 4, 3, 3, 3));
        return project;
    }

    @Test
    void latestSnapshotIsRestoredForTheRunAndRecordedWithIt() {
        long project = spike();
        fixtures.snapshot(project, "older-and-missing.dump");
        long snapshot = fixtures.snapshot(project, "petclinic.dump");

        AnalysisRun run = service.analyze(project).orElseThrow();

        assertThat(run.fullScanStatus()).as("note: %s", run.fullScanNote()).isEqualTo("DONE");
        assertThat(run.fullScanProblems()).isEqualTo(2);
        assertThat(run.nPlusOneProblems()).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT snapshot_id FROM analysis_run WHERE id = ?", Long.class, run.id()))
                .isEqualTo(snapshot);
    }

    /** DEF-65: the wrapper of the restored copy hid the keys that C21 and the loads by id need. */
    @Test
    void theCatalogOfARestoredCopyIsReadCompletely() {
        long project = spike();
        fixtures.snapshot(project, "petclinic.dump");
        try (AnalysisDatabase.Session session = copies.forProject(project).open()) {
            AnalysisDatabase.Table pets = session.table("public", "pets").orElseThrow();
            AnalysisDatabase.Table owners = session.table("public", "owners").orElseThrow();
            assertThat(session.foreignKeysWithoutIndex()).extracting(AnalysisDatabase.ForeignKey::name)
                    .contains("pets_type_id_fkey");
            assertThat(session.primaryKey(pets.oid())).contains("id");
            assertThat(session.references(pets.oid(), owners.oid())).isTrue();
            assertThat(session.references(owners.oid(), pets.oid())).isFalse();
            assertThat(session.indexCatalog()).isNotEmpty();
        }
    }

    @Test
    void uploadedCopyIsRestoredAndADeletedOneIsNot() throws IOException {
        long project = spike();
        String stored = UUID.randomUUID() + ".dump";
        Files.copy(COPIES.resolve("petclinic.dump"), UPLOADS.resolve(stored));
        long uploaded = fixtures.uploadedSnapshot(project, "uploaded-by-the-dba.dump", stored);
        fixtures.deleteSnapshot(fixtures.snapshot(project, "newer-and-deleted.dump"));

        AnalysisRun run = service.analyze(project).orElseThrow();

        assertThat(run.fullScanStatus()).as("note: %s", run.fullScanNote()).isEqualTo("DONE");
        assertThat(jdbc.queryForObject("SELECT snapshot_id FROM analysis_run WHERE id = ?", Long.class, run.id()))
                .isEqualTo(uploaded);
    }

    @Test
    void withoutARegisteredSnapshotTheFullScanStepIsSkippedAndSaysWhy() {
        long project = spike();
        AnalysisRun run = service.analyze(project).orElseThrow();
        assertThat(run.fullScanStatus()).isEqualTo("SKIPPED");
        assertThat(run.fullScanNote()).startsWith("no analysis database configured")
                .contains("no database copy is registered");
        assertThat(run.nPlusOneProblems()).isEqualTo(1);
    }

    @Test
    void snapshotWhoseFileIsGoneIsReported() {
        long project = spike();
        fixtures.snapshot(project, "deleted.dump");
        AnalysisRun run = service.analyze(project).orElseThrow();
        assertThat(run.fullScanStatus()).isEqualTo("SKIPPED");
        assertThat(run.fullScanNote()).contains("database copy file not found: deleted.dump");
        assertThat(jdbc.queryForObject("SELECT snapshot_id FROM analysis_run WHERE id = ?", Long.class, run.id()))
                .isNull();
    }

    @Test
    void fileThatIsNotADumpFailsTheRestoreButNotTheRun() throws IOException {
        long project = spike();
        Files.writeString(COPIES.resolve("broken.dump"), "not a pg_dump archive");
        fixtures.snapshot(project, "broken.dump");
        AnalysisRun run = service.analyze(project).orElseThrow();
        assertThat(run.fullScanStatus()).isEqualTo("SKIPPED");
        assertThat(run.fullScanNote()).startsWith("analysis database failed: cannot restore the snapshot");
        assertThat(run.nPlusOneProblems()).isEqualTo(1);
    }
}
