package io.github.akulebyakin.qopt.platform.web;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import io.github.akulebyakin.qopt.platform.verification.VerificationAlreadyActiveException;
import io.github.akulebyakin.qopt.platform.verification.VerificationService;

/**
 * Test-only {@link VerificationService} for the page tests of issue #61: suggestions, snapshots and verifications
 * live in maps; {@link #start} queues, {@link #finish} stores a verdict, {@link #decide} follows the lifecycle of
 * UX specification 3.6 and the I-08 rule like the database implementation.
 */
class InMemoryVerificationService implements VerificationService {

    final Map<Long, Suggestion> suggestions = new LinkedHashMap<>();
    final Map<Long, Verification> verifications = new LinkedHashMap<>();
    final List<Snapshot> snapshots = new ArrayList<>();
    final List<HistoryEntry> history = new ArrayList<>();
    long workload = 1840;
    int started;
    private long nextId = 100;

    void reset() {
        suggestions.clear();
        verifications.clear();
        snapshots.clear();
        history.clear();
        workload = 1840;
        started = 0;
        nextId = 100;
    }

    Suggestion addSuggestion(long id, String status, boolean changesData) {
        Suggestion s = new Suggestion(id, 7, 11, "N_PLUS_ONE", "GET /owners", "N_PLUS_ONE_FIX", status,
                "Load visits in batches", "@BatchSize(size = 20) on Pet.visits", changesData);
        suggestions.put(id, s);
        return s;
    }

    void setStatus(long id, String status) {
        Suggestion s = suggestions.get(id);
        suggestions.put(id, new Suggestion(s.id(), s.projectId(), s.problemId(), s.problemType(), s.endpoint(),
                s.kind(), status, s.summary(), s.change(), s.changesData()));
        verifications.replaceAll((k, v) -> v.suggestion().id() == id ? with(v, suggestions.get(id)) : v);
    }

    private static Verification with(Verification v, Suggestion s) {
        return new Verification(v.id(), s, v.status(), v.failureReason(), v.requestedBy(), v.requestedAt(),
                v.startedAt(), v.finishedAt(), v.snapshotFile(), v.repetitions(), v.warmupRuns(), v.orderSeed(),
                v.synthesisSeed(), v.latencyMs(), v.cpuLimit(), v.memoryLimitMb(), v.imageDigest(), v.queuedAhead(),
                v.runs(), v.verdict(), v.metrics(), v.beforePlans(), v.afterPlans());
    }

    Verification put(long id, long suggestionId, String status, String reason, Verdict verdict) {
        List<Run> runs = new ArrayList<>();
        Metrics metrics = null;
        if (verdict != null) {
            for (int i = 1; i <= 20; i++) {
                String variant = i % 2 == 1 ? "BEFORE" : "AFTER";
                long base = "BEFORE".equals(variant) ? 14_200_000L : (long) (14_200_000L * verdict.ratio());
                runs.add(new Run(i, variant, false, base + (i % 5) * 100_000L, "BEFORE".equals(variant) ? 21 : 8));
            }
            metrics = new Metrics(10, 10, 14_400_000, 14_400_000 * verdict.ratio(), 14_600_000,
                    14_600_000 * verdict.ratio(), 1 / verdict.ratio(), 21, 8);
        }
        Verification v = new Verification(id, suggestions.get(suggestionId), status, reason, "D. K.",
                Instant.parse("2026-11-23T10:00:00Z"), "QUEUED".equals(status) ? null : Instant.parse("2026-11-23T10:00:05Z"),
                verdict == null ? null : Instant.parse("2026-11-23T10:02:15Z"), "petclinic-copy.dump", 10, 3, 42, 7,
                "1", "2", 2048, "sha256:" + "ab".repeat(32), 1, runs, verdict, metrics,
                List.of(new Plan("statement 1", "[{\"Plan\": {\"Node Type\": \"Seq Scan\"}}]")),
                List.of(new Plan("statement 1", "[{\"Plan\": {\"Node Type\": \"Index Scan\"}}]")));
        verifications.put(id, v);
        return v;
    }

    @Override
    public Optional<Suggestion> suggestion(long projectId, long recommendationId) {
        return Optional.ofNullable(suggestions.get(recommendationId)).filter(s -> s.projectId() == projectId);
    }

    @Override
    public List<Snapshot> snapshots(long projectId) {
        return snapshots;
    }

    @Override
    public long workloadRequests(long projectId, long recommendationId) {
        return workload;
    }

    @Override
    public long start(long projectId, long recommendationId, long snapshotId, int runs, long userId) {
        boolean active = verifications.values().stream().anyMatch(v -> v.suggestion().id() == recommendationId
                && ("QUEUED".equals(v.status()) || "RUNNING".equals(v.status())));
        if (active) {
            throw new VerificationAlreadyActiveException(recommendationId, null);
        }
        started++;
        long id = nextId++;
        put(id, recommendationId, "QUEUED", null, null);
        return id;
    }

    @Override
    public Optional<Verification> verification(long projectId, long verificationId) {
        return Optional.ofNullable(verifications.get(verificationId));
    }

    @Override
    public Optional<Long> latestVerification(long projectId, long recommendationId) {
        return verifications.values().stream().filter(v -> v.suggestion().id() == recommendationId)
                .map(Verification::id).reduce((a, b) -> b);
    }

    @Override
    public List<HistoryEntry> history(long recommendationId) {
        return history;
    }

    @Override
    public String decide(Decision d) {
        Suggestion s = suggestions.get(d.recommendationId());
        if (!s.status().equals(d.expectedStatus())) {
            throw new DecisionConflictException(s.status(), "T. L.", Instant.parse("2026-11-23T10:05:00Z"));
        }
        String verdict = verifications.values().stream().filter(v -> v.suggestion().id() == s.id()
                && v.verdict() != null).map(v -> v.verdict().code()).reduce((a, b) -> b).orElse(null);
        String target;
        switch (d.action()) {
            case ACCEPT -> {
                if (!"VERIFIED".equals(s.status()) || !"IMPROVES".equals(verdict)) {
                    throw new DecisionNotAllowedException("I-08");
                }
                target = "ACCEPTED";
            }
            case REJECT -> target = "REJECTED";
            default -> target = "ACCEPTED".equals(s.status()) ? "VERIFIED" : "UNVERIFIED";
        }
        setStatus(s.id(), target);
        history.addFirst(new HistoryEntry(s.status(), target, Instant.now(), "T. L.", d.reason()));
        return target;
    }

    @Override
    public List<SuggestionRow> suggestions(long projectId, String status, String kind, String verdict) {
        return suggestions.values().stream().filter(s -> status == null || status.equals(s.status()))
                .map(s -> new SuggestionRow(s.id(), s.summary(), s.problemId(), s.problemType(), s.endpoint(), s.kind(),
                        s.status(), null, null, null, null)).toList();
    }

    @Override
    public List<VerificationRow> verifications(long projectId) {
        return verifications.values().stream().map(v -> new VerificationRow(v.id(), v.suggestion().id(),
                v.suggestion().summary(), v.status(), v.verdict() == null ? null : v.verdict().code(), v.requestedBy(),
                v.requestedAt(), v.verdict() == null ? null : 130L)).toList();
    }
}
