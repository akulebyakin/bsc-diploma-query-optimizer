package io.github.akulebyakin.qopt.api.verification.service;

import java.math.BigDecimal;
import java.security.SecureRandom;
import java.sql.SQLException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import io.github.akulebyakin.qopt.api.error.ApiException;
import io.github.akulebyakin.qopt.api.error.FieldErrorCode;
import io.github.akulebyakin.qopt.api.error.ProblemFactory;
import io.github.akulebyakin.qopt.api.error.ProblemFactory.FieldErrorItem;
import io.github.akulebyakin.qopt.api.messaging.EventPublisher;
import io.github.akulebyakin.qopt.api.problem.service.ProblemTexts;
import io.github.akulebyakin.qopt.api.problem.service.SuggestionTitles;
import io.github.akulebyakin.qopt.api.verification.persistence.ScenarioVersionRepository;
import io.github.akulebyakin.qopt.api.verification.persistence.ScenarioVersionRow;
import io.github.akulebyakin.qopt.api.security.CurrentUser;
import io.github.akulebyakin.qopt.api.verification.persistence.HistoryRow;
import io.github.akulebyakin.qopt.api.verification.persistence.LatestDone;
import io.github.akulebyakin.qopt.api.verification.persistence.LatestRun;
import io.github.akulebyakin.qopt.api.verification.persistence.QueuedRun;
import io.github.akulebyakin.qopt.api.verification.persistence.ResultFacts;
import io.github.akulebyakin.qopt.api.verification.persistence.SnapshotRow;
import io.github.akulebyakin.qopt.api.verification.persistence.SuggestionFacts;
import io.github.akulebyakin.qopt.api.verification.persistence.VerificationListRow;
import io.github.akulebyakin.qopt.api.verification.persistence.VerificationMeasurementEntity;
import io.github.akulebyakin.qopt.api.verification.persistence.VerificationRow;
import io.github.akulebyakin.qopt.api.verification.persistence.VerificationRunRepository;
import io.github.akulebyakin.qopt.commons.error.ErrorCode;
import io.github.akulebyakin.qopt.commons.events.VerificationRequested;
import io.github.akulebyakin.qopt.commons.reference.RecommendationKind;
import io.github.akulebyakin.qopt.commons.reference.VerdictCode;
import io.github.akulebyakin.qopt.commons.reference.VerificationStatus;
import io.github.akulebyakin.qopt.scenario.Scenario;
import tools.jackson.databind.json.JsonMapper;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Limit;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Verifications (step B10, ADR 0018, 0021): options of the Verify form, start, status, list, cancellation and result.
 * Ported from the platform's {@code JdbcVerificationService} and the worker's {@code VerificationRepository.request}.
 *
 * <p>A start inserts the job as QUEUED and publishes {@code VerificationRequested} after the commit; the partial
 * unique index {@code verification_run_one_active_uq} decides whether another job is active (409
 * {@code VERIFICATION_RUNNING}). A cancellation changes only the status, and only from QUEUED (the API role has no
 * other right on the table, migration V14).
 */
@Service
public class VerificationService {

    /** Unique index that allows one queued or running job per recommendation (V9). */
    static final String ONE_ACTIVE_INDEX = "verification_run_one_active_uq";
    static final Set<VerificationStatus> ACTIVE = EnumSet.of(VerificationStatus.QUEUED, VerificationStatus.RUNNING);
    private static final double NANOS_PER_MILLI = 1_000_000.0;
    private static final Pattern SERVER_VERSION = Pattern.compile("\\d+(?:\\.\\d+)*");
    /** Largest value of {@code verification_run.latency_ms} ({@code numeric(8,3)}). */
    static final BigDecimal MAX_LATENCY_MS = new BigDecimal("99999.999");

    /** Seeds stay below 2^53, the largest range that JavaScript shows exactly, so a result can be repeated. */
    static final long MAX_SEED = 1L << 53;

    private final VerificationRunRepository runs;
    private final RecordedRequestsCounter recordedRequests;
    private final EventPublisher events;
    private final CurrentUser currentUser;
    private final Clock clock;
    private final TransactionTemplate writing;
    private final TransactionTemplate reading;
    private final SecureRandom random = new SecureRandom();
    private final BigDecimal nPlusOneLatencyMs;
    private final ScenarioVersionRepository scenarios;
    private final JsonMapper json;

    /**
     * @param nPlusOneLatencyMs latency per replayed statement for N+1 suggestions
     *                          ({@code qopt.verification.n-plus-one-latency-ms}, default 0: only the round trip to
     *                          the copy's container counts; ADR 0035). Index suggestions are replayed without one.
     */
    public VerificationService(VerificationRunRepository runs, RecordedRequestsCounter recordedRequests,
            EventPublisher events, CurrentUser currentUser, Clock clock, PlatformTransactionManager transactions,
            @Value("${qopt.verification.n-plus-one-latency-ms:0}") BigDecimal nPlusOneLatencyMs,
            ScenarioVersionRepository scenarios, JsonMapper json) {
        if (nPlusOneLatencyMs.signum() < 0 || nPlusOneLatencyMs.compareTo(MAX_LATENCY_MS) > 0) {
            throw new IllegalArgumentException("qopt.verification.n-plus-one-latency-ms must be between 0 and "
                    + MAX_LATENCY_MS);
        }
        this.nPlusOneLatencyMs = nPlusOneLatencyMs;
        this.scenarios = scenarios;
        this.json = json;
        this.runs = runs;
        this.recordedRequests = recordedRequests;
        this.events = events;
        this.currentUser = currentUser;
        this.clock = clock;
        this.writing = new TransactionTemplate(transactions);
        this.reading = new TransactionTemplate(transactions);
        this.reading.setReadOnly(true);
    }

    /** Workloads, database copies and run limits for the Verify form of the suggestion. */
    @Transactional(readOnly = true)
    public VerificationOptions options(long suggestionId) {
        SuggestionFacts suggestion = suggestion(suggestionId);
        List<SnapshotOption> snapshots = runs.findSnapshots(suggestion.projectId()).stream()
                .map(VerificationService::snapshot).toList();
        return new VerificationOptions(Workloads.options(suggestion.endpoint(), recordedRequests.cached(suggestion)),
                snapshots, VerificationRules.DEFAULT_REPETITIONS, VerificationRules.MIN_REPETITIONS,
                VerificationRules.MAX_REPETITIONS);
    }

    /**
     * Queues a verification of the suggestion for the signed-in user.
     *
     * @throws ApiException {@code NOT_FOUND} for an unknown suggestion, {@code SUGGESTION_MERGED} for a duplicate
     *                      merged into another suggestion (ADR 0034), {@code STATEMENT_CHANGES_DATA} when its
     *                      statement is not a read query (I-06; a batch write is replayed, ADR 0066), {@code NO_SNAPSHOT} when the project has no
     *                      database copy, {@code VALIDATION_FAILED} for a copy or workload that does not belong to the
     *                      suggestion, {@code NO_WORKLOAD} when no execution was recorded in the period,
     *                      {@code VALIDATION_FAILED} for a scenario version of another suggestion,
     *                      {@code INVALID_SCENARIO} for a stored version that no longer passes the rules, and
     *                      {@code VERIFICATION_RUNNING} (with {@code runningVerificationId}) when one is active
     */
    public VerificationView start(long suggestionId, StartRequest request) {
        try {
            return writing.execute(status -> queue(suggestionId, request));
        } catch (DataIntegrityViolationException e) {
            if (!violates(e, ONE_ACTIVE_INDEX)) {
                throw e;
            }
            // the failed insert rolled its transaction back; the active job is read in a new one
            Map<String, Object> running = reading.execute(status -> runs.findActiveId(suggestionId, ACTIVE)
                    .<Map<String, Object>>map(id -> Map.of("runningVerificationId", id))
                    .orElse(Map.of()));
            throw new ApiException(ErrorCode.VERIFICATION_RUNNING, "a verification of the suggestion is active",
                    Objects.requireNonNullElse(running, Map.of()));
        }
    }

    private VerificationView queue(long suggestionId, StartRequest request) {
        SuggestionFacts suggestion = suggestion(suggestionId);
        if (suggestion.mergedIntoId() != null) {
            // the same refusal as a decision on it (DecisionService); verify the survivor instead (ADR 0034)
            throw new ApiException(ErrorCode.SUGGESTION_MERGED,
                    "suggestion " + suggestionId + " was merged into suggestion " + suggestion.mergedIntoId());
        }
        if (ProblemTexts.changesData(suggestion.kind(), suggestion.beforeSql())) {
            // the same rule as SuggestionDetails.changesData, which disables Verify in the client (I-06)
            throw new ApiException(ErrorCode.STATEMENT_CHANGES_DATA, "the suggestion's statement is not a read query");
        }
        List<SnapshotRow> snapshots = runs.findSnapshots(suggestion.projectId());
        if (snapshots.isEmpty()) {
            throw new ApiException(ErrorCode.NO_SNAPSHOT, "the project has no database copy");
        }
        if (snapshots.stream().noneMatch(s -> s.id() == request.snapshotId())) {
            throw fieldError("snapshotId");
        }
        WorkloadPeriod period = Workloads.parse(suggestion.endpoint(), request.workloadId())
                .orElseThrow(() -> fieldError("workloadId"));
        if (period.of(recordedRequests.count(suggestion)) == 0) {
            throw new ApiException(ErrorCode.NO_WORKLOAD, "no recorded executions in the period");
        }
        QueuedRun run;
        if (request.scenarioVersionId() == null) {
            run = new QueuedRun(suggestion.projectId(), suggestion.id(), request.snapshotId(),
                    currentUser.id().orElse(null), request.repetitions(), VerificationRules.WARMUP_RUNS,
                    random.nextLong(MAX_SEED), random.nextLong(MAX_SEED),
                    suggestion.kind() == RecommendationKind.N_PLUS_ONE_FIX ? nPlusOneLatencyMs : BigDecimal.ZERO,
                    period.code(), null);
        } else {
            run = fromScenario(suggestion, request, period);
        }
        long id = runs.queue(run);
        events.publishAfterCommit(VerificationRequested.of(clock.instant(), suggestion.projectId(), id));
        return view(row(id));
    }

    /**
     * A job that runs a stored scenario version (ADR 0042): runs, warm-ups, seeds and latency come from the version,
     * so the job's columns show what is run; the request's repetitions are not used. The worker records the container
     * limits it applied, as for any job.
     */
    private QueuedRun fromScenario(SuggestionFacts suggestion, StartRequest request, WorkloadPeriod period) {
        ScenarioVersionRow version = scenarios.findRow(request.scenarioVersionId())
                .filter(v -> v.recommendationId() == suggestion.id())
                .orElseThrow(() -> fieldError("scenarioVersionId"));
        Scenario scenario = ScenarioRules.read(json.writeValueAsString(version.document()));
        ScenarioRules.requireSameChange(scenario, suggestion.kind(), suggestion.change(), suggestion.beforeSql());
        return new QueuedRun(suggestion.projectId(), suggestion.id(), request.snapshotId(),
                currentUser.id().orElse(null), scenario.measurement().measuredRuns(),
                scenario.measurement().warmupRuns(), scenario.measurement().orderSeed(), scenario.synthesis().seed(),
                BigDecimal.valueOf(scenario.measurement().latencyPerStatementNanos(), 6), period.code(),
                version.id());
    }

    /** Status and progress of a verification. */
    @Transactional(readOnly = true)
    public VerificationView get(long verificationId) {
        return view(row(verificationId));
    }

    /** One page of the project's verifications, newest first. */
    @Transactional(readOnly = true)
    public VerificationPage list(long projectId, int page, int size) {
        Page<VerificationListRow> rows = runs.findPage(projectId, PageRequest.of(page, size));
        return new VerificationPage(rows.getContent().stream().map(VerificationService::listItem).toList(),
                page, size, rows.getTotalElements(), rows.getTotalPages());
    }

    /**
     * Cancels a queued verification. The requesting user may cancel an own job; {@code mayCancelAny} (tech lead,
     * UX spec 3.3) allows any job.
     *
     * @throws ApiException {@code NOT_FOUND}, {@code FORBIDDEN} for someone else's job, and
     *                      {@code VERIFICATION_NOT_CANCELLABLE} when the job is no longer QUEUED
     */
    @Transactional
    public VerificationView cancel(long verificationId, boolean mayCancelAny) {
        VerificationRow row = row(verificationId);
        Long caller = currentUser.id().orElse(null);
        if (!mayCancelAny && (caller == null || !Objects.equals(caller, row.requestedByUserId()))) {
            throw new ApiException(ErrorCode.FORBIDDEN, "only the requesting user or a tech lead may cancel");
        }
        if (runs.changeStatus(verificationId, VerificationStatus.QUEUED, VerificationStatus.CANCELLED) == 0) {
            throw new ApiException(ErrorCode.VERIFICATION_NOT_CANCELLABLE, "the verification is " + row.status());
        }
        return view(row(verificationId));
    }

    /**
     * Verdict, statistics, measured runs and conditions of a verification with a verdict.
     *
     * @throws ApiException {@code NOT_FOUND} for an unknown verification and for one without a verdict yet
     */
    @Transactional(readOnly = true)
    public VerificationResultView result(long verificationId) {
        VerificationRow row = row(verificationId);
        ResultFacts facts = runs.findResultFacts(verificationId)
                .orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND, "the verification has no result"));
        SuggestionFacts suggestionFacts = suggestion(row.recommendationId());
        SuggestionView suggestion = suggestionView(suggestionFacts);
        Optional<WorkloadPeriod> period = WorkloadPeriod.ofCode(facts.workloadPeriod());
        List<MeasurementView> measurements = runs.findMeasuredRuns(verificationId).stream()
                .map(m -> measurement(m, facts.requestsPerRun())).toList();
        return new VerificationResultView(view(row), suggestion, snapshotName(facts.snapshotFileName()),
                facts.verdict(), value(facts.ratio()), value(facts.ciLower()), value(facts.ciUpper()),
                verdictSetting(facts.evidence(), "neutralLower", VerificationRules.NEUTRAL_LOWER),
                verdictSetting(facts.evidence(), "neutralUpper", VerificationRules.NEUTRAL_UPPER),
                value(facts.baselineCv()), verdictSetting(facts.evidence(), "cvLimit", VerificationRules.CV_LIMIT),
                stats(facts.beforeMedianNs(), facts.beforeP95Ns(),
                        statementsPerRequest(facts.evidence(), "beforeWorkload",
                                perRequest(facts.beforeAvgStatements(), facts.requestsPerRun()))),
                stats(facts.afterMedianNs(), facts.afterP95Ns(),
                        statementsPerRequest(facts.evidence(), "afterWorkload",
                                perRequest(facts.afterAvgStatements(), facts.requestsPerRun()))),
                measurements, Plans.first(facts.evidence(), "beforePlans"),
                Plans.first(facts.evidence(), "afterPlans"), Plans.pairs(facts.evidence()),
                QueryChanges.of(facts.evidence(), value(facts.beforeMedianNs()) / NANOS_PER_MILLI,
                        value(facts.afterMedianNs()) / NANOS_PER_MILLI),
                new RunConditions(facts.warmupRuns(), facts.cpuLimit().doubleValue(), facts.memoryLimitMb(),
                        facts.latencyMs().doubleValue(), facts.orderSeed(), facts.synthesisSeed(),
                        facts.imageDigest(), facts.scenarioVersionId(), facts.requestsPerRun(),
                        snapshotVersion(facts.evidence(), "dumpedFrom"),
                        snapshotVersion(facts.evidence(), "serverVersion"), emptyQueryMs(facts.evidence()),
                        notes(facts.evidence())),
                period.map(Workloads::label).orElse(null),
                saving(suggestionFacts, row, facts, period.orElse(WorkloadPeriod.LAST_30_DAYS)));
    }

    /** An N+1 fix replaces statements instead of shortening one, so its time per request is already the result. */
    private RunSaving saving(SuggestionFacts suggestion, VerificationRow row, ResultFacts facts,
            WorkloadPeriod period) {
        if (suggestion.kind() == RecommendationKind.N_PLUS_ONE_FIX || facts.verdict() != VerdictCode.IMPROVES) {
            return null;
        }
        return runs.findRunCost(suggestion.projectId(), suggestion.beforeSql(),
                        row.requestedAt().minus(period.length()), row.requestedAt())
                .flatMap(cost -> RunSaving.of(cost, value(facts.ratio()))).orElse(null);
    }

    private SuggestionView suggestionView(SuggestionFacts s) {
        Optional<LatestRun> latest = runs.findLatestRun(s.id(), Limit.of(1)).stream().findFirst();
        Optional<LatestDone> done = runs.findLatestDone(s.id(), VerificationStatus.DONE, Limit.of(1)).stream()
                .findFirst();
        List<StatusChangeView> history = runs.findHistory(s.id()).stream()
                .map(VerificationService::statusChange).toList();
        return new SuggestionView(s.id(), s.problemId(), ProblemTexts.title(s.problemType(), s.problemSql(),
                        new ProblemTexts.Evidence(s.scannedTable(), s.scanFilter(), s.subject(), s.endpoint())),
                s.kind(), s.status(), s.title(), done.map(LatestDone::verdict).orElse(null),
                done.map(LatestDone::speedup).orElse(null), latest.map(LatestRun::id).orElse(null),
                done.map(LatestDone::finishedAt).orElse(null), s.change(),
                ProblemTexts.changesData(s.kind(), s.beforeSql()),
                latest.filter(r -> ACTIVE.contains(r.status())).map(LatestRun::id).orElse(null), history,
                s.problemIds(), s.mergedIntoId());
    }

    private SuggestionFacts suggestion(long suggestionId) {
        return runs.findSuggestion(suggestionId)
                .orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND, "unknown suggestion"));
    }

    private VerificationRow row(long verificationId) {
        return runs.findRow(verificationId, VerificationStatus.QUEUED)
                .orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND, "unknown verification"));
    }

    static VerificationView view(VerificationRow r) {
        boolean queued = r.status() == VerificationStatus.QUEUED;
        return new VerificationView(r.id(), r.recommendationId(), SuggestionTitles.of(r.suggestionTitle()), r.problemId(), r.status(),
                r.requestedAt(), r.startedAt(), r.finishedAt(), r.requestedBy(), r.repetitions(),
                queued ? Math.toIntExact(r.queuedAhead() + 1) : null,
                step(r), r.status() == VerificationStatus.RUNNING ? r.progressRun() : null, null,
                r.failureReason(), r.verdict());
    }

    private static Integer step(VerificationRow r) {
        return switch (r.status()) {
            case RUNNING -> Objects.requireNonNullElse(r.progressStep(), VerificationRules.FIRST_STEP);
            case DONE -> VerificationRules.LAST_STEP;
            default -> null;
        };
    }

    static VerificationListItem listItem(VerificationListRow r) {
        boolean judged = r.verdict() != null;
        return new VerificationListItem(r.id(), r.recommendationId(), SuggestionTitles.of(r.suggestionTitle()), r.status(), r.verdict(),
                r.requestedBy(), r.requestedAt(), durationSeconds(r.startedAt(), r.finishedAt()),
                judged ? millis(r.beforeMedianNs()) : null, judged ? millis(r.afterMedianNs()) : null,
                judged ? r.speedup() : null);
    }

    /** Nanoseconds as milliseconds; null stays null. */
    static Double millis(Double nanos) {
        return nanos == null ? null : nanos / 1_000_000d;
    }

    /** Seconds from start to end, rounded; null until both are known. */
    static Long durationSeconds(Instant started, Instant finished) {
        if (started == null || finished == null) {
            return null;
        }
        return Math.round(Duration.between(started, finished).toMillis() / 1000.0);
    }

    private static SnapshotOption snapshot(SnapshotRow s) {
        return new SnapshotOption(s.id(), s.fileName(), s.serverVersion(), s.sizeBytes(), s.registeredAt(),
                s.registeredBy(), s.uploaded());
    }

    private static StatusChangeView statusChange(HistoryRow h) {
        return new StatusChangeView(h.oldStatus(), h.newStatus(), h.changedAt(), h.changedBy(), h.reason());
    }

    /** The time of one request: a measured run repeats the workload to reach the minimum run time (ADR 0074). */
    private static MeasurementView measurement(VerificationMeasurementEntity m, int requestsPerRun) {
        return new MeasurementView(m.getSequenceNo(), m.getVariant(), m.getDurationNs() / NANOS_PER_MILLI / requestsPerRun,
                m.getStatementCount());
    }

    /** A measured run repeats the request, so its statements are a multiple too. */
    private static Number perRequest(Number perRun, int requestsPerRun) {
        return perRun == null ? null : perRun.doubleValue() / requestsPerRun;
    }

    /**
     * Statements one replayed request sends: the statements of one execution of the variant's workload divided by
     * its parameter sets (one parameter set of the replayed, or for an N+1 the parent, statement stands for one
     * request). A measured run repeats the workload, so its own count is a multiple of this (ADR 0035). Falls back to
     * {@code average} (of the measured runs) when the evidence lacks these keys, as for a batch write.
     */
    static Number statementsPerRequest(Map<String, Object> evidence, String workloadKey, Number average) {
        if (evidence != null && evidence.get(workloadKey) instanceof Map<?, ?> workload
                && workload.get("statements") instanceof Number statements
                && evidence.get("statements") instanceof List<?> replayed && !replayed.isEmpty()
                && replayed.get(0) instanceof Map<?, ?> first
                && first.get("parameterSets") instanceof Number sets && sets.intValue() > 0) {
            return statements.doubleValue() / sets.intValue();
        }
        return average;
    }

    /**
     * A setting of the verdict as the worker applied it ({@code evidence.scenario.verdict}, ADR 0042): a scenario may
     * set the neutral zone and the variation limit. Falls back to the platform default for results without it.
     */
    static double verdictSetting(Map<String, Object> evidence, String key, double fallback) {
        if (evidence != null && evidence.get("scenario") instanceof Map<?, ?> scenario
                && scenario.get("verdict") instanceof Map<?, ?> verdict && verdict.get(key) instanceof Number n) {
            return n.doubleValue();
        }
        return fallback;
    }

    /** {@code 17.6} from {@code evidence.snapshot} ({@code 17.6 (Debian ...)} or {@code PostgreSQL 17.6 ...}). */
    static String snapshotVersion(Map<String, Object> evidence, String key) {
        if (evidence.get("snapshot") instanceof Map<?, ?> snapshot && snapshot.get(key) instanceof String full) {
            Matcher m = SERVER_VERSION.matcher(full);
            return m.find() ? m.group() : null;
        }
        return null;
    }

    /** Median time of an empty query on the copy; null for results before it was measured. */
    static Double emptyQueryMs(Map<String, Object> evidence) {
        return evidence.get("emptyQueryNanos") instanceof Number n ? n.doubleValue() / NANOS_PER_MILLI : null;
    }

    /** Caveats the worker recorded with the replay, in its order. */
    static List<String> notes(Map<String, Object> evidence) {
        return evidence.get("notes") instanceof List<?> notes ? notes.stream().map(String::valueOf).toList()
                : List.of();
    }

    static VariantStats stats(Double medianNs, Double p95Ns, Number statements) {
        return new VariantStats(value(medianNs) / NANOS_PER_MILLI, value(p95Ns) / NANOS_PER_MILLI,
                statements == null ? 0 : statements.doubleValue());
    }

    /** Name of a database copy without the {@code .dump} extension. */
    static String snapshotName(String fileName) {
        return fileName != null && fileName.endsWith(".dump")
                ? fileName.substring(0, fileName.length() - ".dump".length()) : fileName;
    }

    private static double value(Double number) {
        return number == null ? 0 : number;
    }

    private static ApiException fieldError(String field) {
        return new ApiException(ErrorCode.VALIDATION_FAILED, "invalid " + field,
                Map.of(ProblemFactory.FIELD_ERRORS, List.of(new FieldErrorItem(field, FieldErrorCode.FORMAT))));
    }

    /** True when the cause chain names the given constraint or index (PostgreSQL unique violation 23505). */
    static boolean violates(Throwable error, String constraint) {
        for (Throwable t = error; t != null; t = t.getCause() == t ? null : t.getCause()) {
            if (t instanceof SQLException sql && "23505".equals(sql.getSQLState())
                    && String.valueOf(sql.getMessage()).contains(constraint)) {
                return true;
            }
        }
        return false;
    }
}
