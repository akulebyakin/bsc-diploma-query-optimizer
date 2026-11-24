package io.github.akulebyakin.qopt.platform.verification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;

import io.github.akulebyakin.qopt.platform.ingest.TestBatches;
import io.github.akulebyakin.qopt.platform.reference.PlatformRole;
import io.github.akulebyakin.qopt.platform.security.UserAccountRepository;
import io.github.akulebyakin.qopt.platform.testsupport.AbstractPostgresIT;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/**
 * The asynchronous verification workflow end to end (issue #119, US4.1): a user starts a verification of an index
 * suggestion through the same service as the "Start verification" button; the request returns at once with a QUEUED
 * job; the scheduled worker claims it, restores the registered database copy into a fresh container, replays the
 * recorded statement before and after the index, and stores runs and verdict, so the job reaches DONE without any
 * further call. A suggestion the job cannot replay reaches REFUSED with a reason. Needs Docker.
 */
class VerificationWorkflowIT extends AbstractPostgresIT {

    static final Path COPIES;

    static {
        try {
            COPIES = Files.createTempDirectory("qopt-copies");
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private static final Set<String> FINAL = Set.of("DONE", "FAILED", "REFUSED");
    private static final Duration TIMEOUT = Duration.ofMinutes(4);

    @DynamicPropertySource
    static void worker(DynamicPropertyRegistry registry) {
        registry.add("qopt.snapshots.dir", COPIES::toString);
        registry.add("qopt.verification.worker.enabled", () -> "true");
        registry.add("qopt.verification.worker.poll-interval", () -> "200ms");
    }

    @BeforeAll
    static void copyOfTheApplicationDatabase() {
        createDatabase("shop_copy", "/verification/owners-copy.sql");
        customFormatDump("shop_copy", COPIES.resolve("shop.dump"));
    }

    @Autowired
    VerificationService verifications;

    @Autowired
    SnapshotService snapshots;

    @Autowired
    UserAccountRepository users;

    @Autowired
    PasswordEncoder encoder;

    record Setup(long project, long recommendation, long snapshot, long user) {
    }

    /** A project with the recorded owners statement, an index suggestion for it and the registered copy. */
    private Setup setUp(String kind, String indexDdl) throws Exception {
        String token = registerProject("shop");
        ingest(token, TestBatches.twoStatements()).andExpect(status().isAccepted());
        long project = jdbc.queryForObject("SELECT id FROM project", Long.class);
        long fingerprint = jdbc.queryForObject("""
                SELECT fingerprint_id FROM statement_text WHERE normalized_sql = ?""", Long.class,
                TestBatches.OWNERS_SQL);
        long problem = jdbc.queryForObject("""
                INSERT INTO problem (project_id, problem_key, type, fingerprint_id)
                VALUES (?, repeat('a', 64), 'FULL_SCAN', ?) RETURNING id""", Long.class, project, fingerprint);
        long recommendation = jdbc.queryForObject("""
                INSERT INTO recommendation (project_id, problem_id, recommendation_key, kind, summary, before_sql)
                VALUES (?, ?, repeat('b', 64), ?, 'Index owners.last_name', ?) RETURNING id""",
                Long.class, project, problem, kind, TestBatches.OWNERS_SQL);
        if (indexDdl != null) {
            jdbc.update("""
                    INSERT INTO index_recommendation (recommendation_id, table_schema, table_name, index_ddl)
                    VALUES (?, 'public', 'owners', ?)""", recommendation, indexDdl);
        }
        // test-only value, not a real credential
        long user = users.create("dev@example.org", "Dev Eloper", encoder.encode("it-dev-password-1"),
                List.of(PlatformRole.DEVELOPER));
        long snapshot = snapshots.add(project, "shop.dump", user);
        return new Setup(project, recommendation, snapshot, user);
    }

    private String awaitFinalStatus(long verification) throws InterruptedException {
        Instant deadline = Instant.now().plus(TIMEOUT);
        String status;
        do {
            status = jdbc.queryForObject("SELECT status FROM verification_run WHERE id = ?", String.class,
                    verification);
            if (FINAL.contains(status)) {
                return status;
            }
            Thread.sleep(250);
        } while (Instant.now().isBefore(deadline));
        return status;
    }

    @Test
    void startedVerificationIsQueuedAtOnceAndReachesDoneWithAVerdict() throws Exception {
        Setup s = setUp("CREATE_INDEX",
                "CREATE INDEX owners_last_name_pattern_idx ON owners (last_name text_pattern_ops)");

        long id = verifications.start(s.project(), s.recommendation(), s.snapshot(), 10, s.user());
        assertThat(jdbc.queryForObject("SELECT status FROM verification_run WHERE id = ?", String.class, id))
                .as("the request does not wait for the replay").isIn("QUEUED", "RUNNING");

        assertThat(awaitFinalStatus(id)).as("final status, reason: %s",
                jdbc.queryForObject("SELECT failure_reason FROM verification_run WHERE id = ?", String.class, id))
                .isEqualTo("DONE");
        Map<String, Object> run = jdbc.queryForMap("""
                SELECT started_at <= finished_at AS ordered, repetitions, image_digest, evidence IS NOT NULL AS evidence
                FROM verification_run WHERE id = ?""", id);
        assertThat(run).containsEntry("ordered", true).containsEntry("repetitions", 10).containsEntry("evidence", true);
        assertThat((String) run.get("image_digest")).startsWith("sha256:");
        assertThat(jdbc.queryForObject("""
                SELECT count(*) FROM verification_measurement WHERE verification_run_id = ? AND NOT is_warmup""",
                Long.class, id)).isEqualTo(20L);
        // a prefix LIKE on 20000 rows is faster with a text_pattern_ops index; the verdict comes from qopt-verdict
        assertThat(jdbc.queryForObject("SELECT verdict FROM verification_verdict WHERE verification_run_id = ?",
                String.class, id)).isIn("IMPROVES", "INCONCLUSIVE", "NEUTRAL", "REGRESSES");
        assertThat(jdbc.queryForObject("SELECT status FROM recommendation WHERE id = ?", String.class,
                s.recommendation())).isEqualTo("VERIFIED");
        assertThat(verifications.verification(s.project(), id)).hasValueSatisfying(v ->
                assertThat(v.status()).isEqualTo("DONE"));
    }

    @Test
    void suggestionTheJobCannotReplayIsRefusedWithAReason() throws Exception {
        Setup s = setUp("N_PLUS_ONE_FIX", null);
        long id = verifications.start(s.project(), s.recommendation(), s.snapshot(), 10, s.user());

        assertThat(awaitFinalStatus(id)).isEqualTo("REFUSED");
        assertThat(jdbc.queryForObject("SELECT failure_reason FROM verification_run WHERE id = ?", String.class, id))
                .isNotBlank();
        assertThat(jdbc.queryForObject("SELECT status FROM recommendation WHERE id = ?", String.class,
                s.recommendation())).isEqualTo("UNVERIFIED");
    }
}
