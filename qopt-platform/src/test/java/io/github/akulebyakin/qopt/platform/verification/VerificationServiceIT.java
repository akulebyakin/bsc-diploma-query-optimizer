package io.github.akulebyakin.qopt.platform.verification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import io.github.akulebyakin.qopt.platform.testsupport.FormSignIn;
import io.github.akulebyakin.qopt.platform.verification.VerificationService.Action;
import io.github.akulebyakin.qopt.platform.verification.VerificationService.Decision;
import io.github.akulebyakin.qopt.worker.verification.VerificationAlreadyActiveException;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * {@link JdbcVerificationService} on PostgreSQL (issue #61): queueing with the one-active-run index (ERR-06), a
 * stored replay result read back for SCR-09, decisions through the V10 lifecycle triggers with history, the I-08 rule
 * and the optimistic check (ERR-09), and the pages rendering real data. Needs Docker.
 */
class VerificationServiceIT extends AbstractVerificationIT {

    @Autowired
    VerificationService service;

    private long adminId() {
        return jdbc.queryForObject("SELECT id FROM user_account WHERE lower(email) = lower(?)", Long.class, ADMIN_USER);
    }

    @Test
    void startQueuesOnceAndTheResultCanBeDecided() throws Exception {
        Ids ids = setUpProject();
        long user = adminId();
        long id = service.start(ids.project(), ids.recommendation(), ids.snapshot(), 12, user);
        var queued = service.verification(ids.project(), id).orElseThrow();
        assertThat(queued.status()).isEqualTo("QUEUED");
        assertThat(queued.repetitions()).isEqualTo(12);
        assertThat(queued.queuedAhead()).isZero();
        assertThat(queued.snapshotFile()).isEqualTo("petclinic.dump");
        assertThatThrownBy(() -> service.start(ids.project(), ids.recommendation(), ids.snapshot(), 10, user))
                .isInstanceOf(VerificationAlreadyActiveException.class);

        // what the verification job will do: claim, replay, store
        assertThat(verifications.claimNext()).isPresent();
        verifications.storeResult(id, replayLikeResult(), null);

        var done = service.verification(ids.project(), id).orElseThrow();
        assertThat(done.status()).isEqualTo("DONE");
        assertThat(done.verdict().code()).isEqualTo("IMPROVES");
        assertThat(done.metrics().beforeRuns()).isEqualTo(10);
        assertThat(done.metrics().speedup()).isGreaterThan(2);
        assertThat(done.runs()).hasSize(26);
        assertThat(done.suggestion().status()).isEqualTo("VERIFIED");
        assertThat(done.imageDigest()).isEqualTo(DIGEST);

        // ERR-09: the page showed "Not tested", the status is "Tested" now
        assertThatThrownBy(() -> service.decide(new Decision(ids.project(), ids.recommendation(), Action.REJECT,
                "UNVERIFIED", "Makes the owner search slower", user)))
                .isInstanceOf(VerificationService.DecisionConflictException.class);

        assertThat(service.decide(new Decision(ids.project(), ids.recommendation(), Action.ACCEPT, "VERIFIED",
                "Ship it", user))).isEqualTo("ACCEPTED");
        assertThatThrownBy(() -> service.decide(new Decision(ids.project(), ids.recommendation(), Action.ACCEPT,
                "VERIFIED", null, user)))
                .isInstanceOf(VerificationService.DecisionConflictException.class)
                .satisfies(e -> assertThat(((VerificationService.DecisionConflictException) e).currentStatus())
                        .isEqualTo("ACCEPTED"));
        assertThat(service.decide(new Decision(ids.project(), ids.recommendation(), Action.REOPEN, "ACCEPTED",
                null, user))).isEqualTo("VERIFIED");
        assertThat(service.decide(new Decision(ids.project(), ids.recommendation(), Action.REJECT, "VERIFIED",
                "Makes the owner search slower", user))).isEqualTo("REJECTED");

        var history = service.history(ids.recommendation());
        assertThat(history).extracting(VerificationService.HistoryEntry::newStatus)
                .containsExactly("REJECTED", "VERIFIED", "ACCEPTED", "VERIFIED", "UNVERIFIED");
        assertThat(history.getFirst().reason()).isEqualTo("Makes the owner search slower");
        assertThat(history.getFirst().changedBy()).isNotNull().doesNotContain("@");

        assertThat(service.suggestions(ids.project(), "REJECTED", null, null)).singleElement()
                .satisfies(r -> assertThat(r.verdict()).isEqualTo("IMPROVES"));
        assertThat(service.verifications(ids.project())).singleElement()
                .satisfies(r -> assertThat(r.durationSeconds()).isNotNull());

        // the pages render the stored evidence
        var session = FormSignIn.session(mvc, ADMIN_USER, ADMIN_PASSWORD);
        String result = mvc.perform(get("/projects/" + ids.project() + "/verifications/" + id).session(session))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(result).contains("<span>Improves</span>", "Duration of each run", "How certain the result is",
                "Measured runs", "petclinic.dump", "Makes the owner search slower");
        mvc.perform(get("/projects/" + ids.project() + "/suggestions").session(session)).andExpect(status().isOk());
        mvc.perform(get("/projects/" + ids.project() + "/verifications").session(session)).andExpect(status().isOk());
        mvc.perform(get("/projects/" + ids.project() + "/suggestions/" + ids.recommendation() + "/verify")
                .session(session)).andExpect(status().isOk());
    }

    @Test
    void acceptNeedsATestedSuggestionWithImproves() throws Exception {
        Ids ids = setUpProject();
        assertThatThrownBy(() -> service.decide(new Decision(ids.project(), ids.recommendation(), Action.ACCEPT,
                "UNVERIFIED", null, adminId())))
                .isInstanceOf(VerificationService.DecisionNotAllowedException.class);
        assertThat(jdbc.queryForObject("SELECT status FROM recommendation WHERE id = ?", String.class,
                ids.recommendation())).isEqualTo("UNVERIFIED");
    }
}
