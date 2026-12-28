package io.github.akulebyakin.qopt.worker.analysis;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Function;
import java.util.stream.Collectors;

import io.github.akulebyakin.qopt.protocol.MappingReport;
import io.github.akulebyakin.qopt.protocol.MappingReport.AssociationMapping;
import io.github.akulebyakin.qopt.worker.analysis.AnalysisDatabase.Session;
import io.github.akulebyakin.qopt.worker.analysis.AnalysisDatabase.Table;
import io.github.akulebyakin.qopt.worker.analysis.AnalysisRepository.FingerprintGroup;
import io.github.akulebyakin.qopt.worker.analysis.AnalysisRepository.ProblemDraft;
import io.github.akulebyakin.qopt.worker.analysis.FilterPredicates.Kind;
import io.github.akulebyakin.qopt.worker.analysis.FilterPredicates.Predicate;
import io.github.akulebyakin.qopt.worker.analysis.JdbcAnalysisDatabase.AnalysisDatabaseException;
import io.github.akulebyakin.qopt.worker.analysis.checks.CatalogCheck;
import io.github.akulebyakin.qopt.worker.analysis.checks.CheckFinding;
import io.github.akulebyakin.qopt.worker.analysis.checks.CheckProperties;
import io.github.akulebyakin.qopt.worker.analysis.checks.DuplicateIndexCheck;
import io.github.akulebyakin.qopt.worker.analysis.checks.HeldConnectionCheck;
import io.github.akulebyakin.qopt.worker.analysis.checks.MappingCauses;
import io.github.akulebyakin.qopt.worker.analysis.checks.MappingCheck;
import io.github.akulebyakin.qopt.worker.analysis.checks.Mappings;
import io.github.akulebyakin.qopt.worker.analysis.checks.Checks;
import io.github.akulebyakin.qopt.worker.analysis.checks.PlanCheck;
import io.github.akulebyakin.qopt.worker.analysis.checks.RequestCheck;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;

/**
 * On-demand analysis of one project (PLAN.md Phase 2a steps 7 and 8): fingerprints, N+1 detection (US2.1), full-scan
 * detection on the analysis database (US2.2) and recommendations (US3.1, US3.2). Synchronous in the MVP; the
 * full-scan step is bounded by {@code qopt.analysis.max-planning-time} and {@code max-fingerprints}. The checks of the
 * catalog (ADR 0050) run alongside: request checks with the N+1 detector, plan checks on every plan the full-scan step
 * takes, catalog checks once on the analysis copy. A check that fails is logged and left out; the run goes on. Logs
 * carry counts and fingerprints only, never SQL text.
 */
@Service
public class AnalysisService {

    static final int MIN_GENERIC_PLAN_VERSION = 12;
    static final String NO_FILTER = "the query reads the whole table: it has no condition on it, so no index can help";
    static final String ONLY_ALTERNATIVES = "the condition combines columns with OR, which qopt cannot analyze, so it"
            + " names no index. An index on each of the columns can help";

    private static final Logger log = LoggerFactory.getLogger(AnalysisService.class);

    private final AnalysisRepository repository;
    private final AnalysisCopies copies;
    private final AnalysisProperties properties;
    private final CheckProperties checks;
    private final Clock clock;

    @Autowired
    AnalysisService(AnalysisRepository repository, AnalysisCopies copies, AnalysisProperties properties,
                    CheckProperties checks, Clock clock) {
        this.repository = repository;
        this.copies = copies;
        this.properties = properties;
        this.checks = checks;
        this.clock = clock;
    }

    /** With the default checks (tests). */
    AnalysisService(AnalysisRepository repository, AnalysisCopies copies, AnalysisProperties properties, Clock clock) {
        this(repository, copies, properties, CheckProperties.defaults(), clock);
    }

    /** With one analysis database for every project and the default checks (tests). */
    public AnalysisService(AnalysisRepository repository, AnalysisDatabase database, AnalysisProperties properties,
                           Clock clock) {
        this(repository, database, properties, CheckProperties.defaults(), clock);
    }

    /** With one analysis database for every project (tests). */
    public AnalysisService(AnalysisRepository repository, AnalysisDatabase database, AnalysisProperties properties,
                           CheckProperties checks, Clock clock) {
        this(repository, projectId -> database, properties, checks, clock);
    }

    /** Runs the analysis; empty if the project does not exist. */
    public Optional<AnalysisRun> analyze(long projectId) {
        if (!repository.projectExists(projectId)) {
            return Optional.empty();
        }
        Instant started = clock.instant();
        // ADR 0036: only the statements of the window before the newest one, so a fixed problem can disappear
        AnalysisWindow window = repository.window(projectId, properties.window());
        long[] counts = repository.counts(projectId, window);
        Map<String, Long> endpointTotals = repository.endpointTotals(projectId, window);
        List<RequestCheck> requestChecks = new ArrayList<>(Checks.requestChecks(checks, properties.nPlusOneThreshold()));
        // ADR 0064: the newest mapping report names causes of trace findings and feeds the mapping checks; ADR 0098:
        // of every service, which is checked with its own statements only
        List<ServiceMapping> services = checks.enabled() ? repository.latestMappings(projectId).entrySet().stream()
                .map(e -> new ServiceMapping(e.getKey(), e.getValue(), new ArrayList<>(Checks.mappingChecks(checks))))
                .toList() : List.of();
        Set<String> senders = services.isEmpty() ? Set.of() : repository.services(projectId);
        boolean several = senders.size() > 1;
        Set<String> openInView = services.stream().filter(s -> s.report().openInView()).map(ServiceMapping::name)
                .collect(Collectors.toSet());
        NPlusOneDetector detector = new NPlusOneDetector(properties.nPlusOneThreshold(), openInView);
        if (checks.enabled()) {
            requestChecks.add(new HeldConnectionCheck(
                    repository.longConnectionUses(projectId, window, checks.heldConnection()), openInView,
                    several));
        }
        repository.forEachRequest(projectId, window, request -> {
            detector.acceptRequest(request);
            services.stream().filter(s -> s.name().equals(request.getFirst().service())).forEach(s -> s.checks()
                    .removeIf(check -> !safely(projectId, check, () -> check.acceptRequest(s.report(), request))));
            requestChecks.removeIf(check -> !safely(projectId, check, () -> check.acceptRequest(request)));
        });
        List<NPlusOneFinding> nPlusOne = detector.findings(endpointTotals);
        List<FingerprintGroup> groups = repository.fingerprintGroups(projectId, window);
        Map<String, List<FingerprintGroup>> byService = several
                ? repository.fingerprintGroupsByService(projectId, window)
                : senders.stream().collect(Collectors.toMap(Function.identity(), s -> groups));
        List<ProblemDraft> traceDrafts = new ArrayList<>();
        for (RequestCheck check : requestChecks) {
            safely(projectId, check, () -> check.findings(endpointTotals)
                    .forEach(f -> traceDrafts.add(draft(sender(f.fingerprint(), f.endpoint(), services, byService).map(s -> MappingCauses.explain(
                            f, s.report(), byService.get(s.name()))).orElse(f)))));
        }
        for (ServiceMapping service : services) {
            List<FingerprintGroup> own = byService.getOrDefault(service.name(), List.of());
            for (MappingCheck check : service.checks()) {
                safely(projectId, check, () -> check.check(service.report(), own, endpointTotals)
                        .forEach(f -> traceDrafts.add(draft(several ? f.ofService(service.name()) : f))));
            }
        }

        Function<NPlusOneFinding, Optional<AssociationMapping>> oneToOne = f -> sender(f.fingerprint(), f.endpoint(),
                services, byService).flatMap(s -> Mappings.inverseOneToOne(s.report(), f.sql()));
        FullScanResult fullScan;
        List<ProblemDraft> drafts = new ArrayList<>();
        AnalysisDatabase database = copies.forProject(projectId);
        Long snapshotId = null;
        if (!database.configured()) {
            fullScan = FullScanResult.skipped(database.unavailableReason());
            nPlusOne.forEach(f -> drafts.add(nPlusOneDraft(f, null, oneToOne.apply(f))));
            drafts.addAll(traceDrafts);
        } else {
            try (Session session = database.open()) {
                snapshotId = database.snapshotId();
                int version = session.serverMajorVersion();
                if (version < MIN_GENERIC_PLAN_VERSION) {
                    fullScan = FullScanResult.skipped("analysis database is PostgreSQL " + version
                            + "; the plan checks need " + MIN_GENERIC_PLAN_VERSION + " or later");
                } else {
                    fullScan = detectFullScans(projectId, window, session, groups, endpointTotals, started);
                }
                for (NPlusOneFinding f : nPlusOne) {
                    drafts.add(nPlusOneDraft(f, session, oneToOne.apply(f)));
                }
                drafts.addAll(traceDrafts);
                for (CatalogCheck check : Checks.catalogChecks(checks)) {
                    List<ProblemDraft> scans = fullScan.drafts();
                    safely(projectId, check, () -> check.check(session, groups)
                            .forEach(f -> drafts.add(withMissingIndex(draft(f), scans))));
                }
            } catch (AnalysisDatabaseException e) {
                log.warn("Analysis database failed for project={}: {}", projectId, e.getMessage());
                fullScan = FullScanResult.skipped("analysis database failed: " + e.getMessage());
                snapshotId = null;
                drafts.clear();
                nPlusOne.forEach(f -> drafts.add(nPlusOneDraft(f, null, oneToOne.apply(f))));
                drafts.addAll(traceDrafts);
            }
            drafts.addAll(fullScan.drafts());
        }

        AnalysisRun run = repository.saveRun(new AnalysisRun(null, projectId, started, clock.instant(), counts[0],
                counts[1], properties.nPlusOneThreshold(), properties.fullScanRowThreshold(), fullScan.status(),
                fullScan.note(), fullScan.explained(), fullScan.failed(), 0, 0, 0), snapshotId, drafts);
        if (run.id() != null) {
            // before/after of a fix by the trace (ADR 0065): auxiliary, so a failure leaves the run as stored
            try {
                repository.measureTrace(projectId, run.id(), window);
            } catch (DataAccessException e) {
                log.warn("Trace measures not stored: project={} run={}", projectId, run.id(), e);
            }
        }
        log.info("Analysis done: project={} since={} statements={} requests={} nPlusOne={} fullScan={}"
                        + " fullScanStatus={} plansExplained={} plansFailed={}", projectId, window, run.statements(),
                run.requests(),
                run.nPlusOneProblems(), run.fullScanProblems(), run.fullScanStatus(), run.plansExplained(),
                run.plansFailed());
        return Optional.of(run);
    }

    /** The mapping report of one service and its checks (ADR 0098). */
    private record ServiceMapping(String name, MappingReport report, List<MappingCheck> checks) {
    }

    /** The service that spent the most time in a statement of an endpoint, if it sent a mapping report. */
    private static Optional<ServiceMapping> sender(String fingerprint, String endpoint, List<ServiceMapping> services,
                                                   Map<String, List<FingerprintGroup>> byService) {
        return byService.entrySet().stream()
                .flatMap(e -> e.getValue().stream().filter(g -> g.fingerprint().equals(fingerprint)
                        && Objects.equals(g.endpoint(), endpoint))
                        .map(g -> Map.entry(e.getKey(), g.durationNanos())))
                .max(Map.Entry.comparingByValue())
                .flatMap(e -> services.stream().filter(s -> s.name().equals(e.getKey())).findFirst());
    }

    private record FullScanResult(String status, String note, int explained, int failed, List<ProblemDraft> drafts) {

        static FullScanResult skipped(String note) {
            return new FullScanResult(AnalysisRun.SKIPPED, note, 0, 0, List.of());
        }
    }

    /**
     * US2.2 and US3.1: one generic plan per SELECT fingerprint, largest total time first, one problem per flagged
     * table and endpoint. A parameter with a prefix-shaped value is planned with {@link Fingerprints#PREFIX_LITERAL}
     * (a planning aid: a pattern index needs a constant), all other parameters stay generic.
     */
    private FullScanResult detectFullScans(long projectId, AnalysisWindow window, Session session,
                                           List<FingerprintGroup> groups, Map<String, Long> endpointTotals,
                                           Instant started) {
        Map<String, List<FingerprintGroup>> byFingerprint = new LinkedHashMap<>();
        Map<String, List<FingerprintGroup>> byEndpoint = new HashMap<>();
        for (FingerprintGroup g : groups) {
            byEndpoint.computeIfAbsent(g.endpoint(), k -> new ArrayList<>()).add(g);
            if (Fingerprints.isQuery(g.sql())) {
                byFingerprint.computeIfAbsent(g.fingerprint(), k -> new ArrayList<>()).add(g);
            }
        }
        List<PlanCheck> planChecks = new ArrayList<>(Checks.planChecks(checks, properties.fullScanRowThreshold()));
        List<Map.Entry<String, List<FingerprintGroup>>> ordered = new ArrayList<>(byFingerprint.entrySet());
        ordered.sort(Comparator.comparingLong((Map.Entry<String, List<FingerprintGroup>> e) ->
                e.getValue().stream().mapToLong(FingerprintGroup::durationNanos).sum()).reversed());

        Instant deadline = started.plus(properties.maxPlanningTime());
        Map<String, Optional<Table>> tables = new HashMap<>();
        TreeSet<String> withoutStatistics = new TreeSet<>();
        List<ProblemDraft> drafts = new ArrayList<>();
        int explained = 0;
        int failed = 0;
        String limit = null;
        for (int i = 0; i < ordered.size(); i++) {
            if (i >= properties.maxFingerprints()) {
                limit = "fingerprint limit " + properties.maxFingerprints();
            } else if (clock.instant().isAfter(deadline)) {
                limit = "time limit " + properties.maxPlanningTime();
            }
            if (limit != null) {
                limit = "planned " + i + " of " + ordered.size() + " SELECT fingerprints (" + limit
                        + "); the rest were not checked";
                break;
            }
            Map.Entry<String, List<FingerprintGroup>> entry = ordered.get(i);
            String sql = entry.getValue().get(0).sql();
            IndexAdvisor.LikeShapes shapes = repository.likeShapes(projectId, window, entry.getKey());
            String plan;
            try {
                plan = session.explainGenericPlan(Fingerprints.toPlanningSql(sql, prefixLiterals(shapes)));
                explained++;
            } catch (AnalysisDatabaseException | IllegalArgumentException e) {
                failed++;
                log.info("EXPLAIN failed: project={} fingerprint={} reason={}", projectId, entry.getKey(),
                        e.getMessage());
                continue; // e.g. a masked literal in a position where PostgreSQL needs a constant
            }
            String planned = plan;
            for (Iterator<PlanCheck> it = planChecks.iterator(); it.hasNext();) {
                PlanCheck check = it.next();
                if (!safely(projectId, check, () -> check.check(entry.getValue(), planned, session, byEndpoint,
                        endpointTotals).forEach(f -> drafts.add(draft(f))))) {
                    it.remove();
                }
            }
            for (PlanParser.SeqScan scan : PlanParser.seqScans(plan)) {
                Optional<Table> table = tables.computeIfAbsent(scan.schema() + "." + scan.relation(),
                        k -> session.table(scan.schema(), scan.relation()));
                if (table.isEmpty()) {
                    continue;
                }
                Table t = table.get();
                if (!t.analyzed()) {
                    withoutStatistics.add(t.qualifiedName());
                    continue;
                }
                if (t.estimatedRows() <= properties.fullScanRowThreshold()) {
                    continue;
                }
                List<Predicate> predicates = FilterPredicates.parse(scan.filter(), scan.alias());
                IndexAdvisor.Advice advice = scan.filter() == null
                        ? new IndexAdvisor.Advice(Optional.empty(), NO_FILTER)
                        : IndexAdvisor.advise(t, predicates, session.columns(t.oid()), shapes,
                                session.indexes(t.oid()), scan.planRows());
                if (advice.candidate().isEmpty() && scan.join() != null) {
                    IndexAdvisor.Advice joined = IndexAdvisor.adviseJoin(t, scan.join(), session.columns(t.oid()),
                            session.indexes(t.oid()));
                    // without a candidate the join explains the scan only if nothing else filters the table
                    if (joined.candidate().isPresent() || scan.filter() == null || (predicates.isEmpty()
                            && !FilterPredicates.joinColumns(scan.filter(), scan.alias()).isEmpty())) {
                        advice = joined;
                    }
                }
                if (advice.candidate().isEmpty() && predicates.isEmpty()
                        && FilterPredicates.hasAlternatives(scan.filter())) {
                    advice = new IndexAdvisor.Advice(Optional.empty(), ONLY_ALTERNATIVES);
                }
                for (FingerprintGroup g : entry.getValue()) {
                    drafts.add(fullScanDraft(g, t, scan, advice, endpointTotals));
                }
            }
        }
        List<String> notes = new ArrayList<>();
        if (limit != null) {
            notes.add(limit);
        }
        if (!withoutStatistics.isEmpty()) {
            notes.add("tables without statistics (reltuples = -1), not checked; run ANALYZE on the analysis copy: "
                    + String.join(", ", withoutStatistics));
        }
        return new FullScanResult(limit == null ? AnalysisRun.DONE : AnalysisRun.PARTIAL,
                notes.isEmpty() ? null : String.join("; ", notes), explained, failed, drafts);
    }

    /** A finding of a check as a problem, with its replayable suggestion if it has one (ADR 0066). */
    private static ProblemDraft draft(CheckFinding finding) {
        return new ProblemDraft(finding.toProblem(),
                finding.suggestion() == null ? List.of() : List.of(finding.suggestion()));
    }

    /**
     * An index created on the wrong table and the missing one on the right table are one mistake: a finding that names
     * the missing index ({@link DuplicateIndexCheck#MISSING_INDEX}) gets the suggestion of the full scan that needs it,
     * so both are linked to one suggestion (ADR 0034) and one verification.
     */
    private static ProblemDraft withMissingIndex(ProblemDraft draft, List<ProblemDraft> scans) {
        return draft.problem().generic().facts().stream()
                .filter(f -> DuplicateIndexCheck.MISSING_INDEX.equals(f.name()))
                .flatMap(f -> scans.stream().flatMap(s -> s.recommendations().stream())
                        .filter(r -> f.value().equals(r.indexDdl())))
                .findFirst().map(r -> new ProblemDraft(draft.problem(), List.of(r))).orElse(draft);
    }

    /**
     * Runs one step of a check; a runtime failure is logged with the check's class and the check is dropped for the
     * rest of the run, so one faulty check cannot stop the analysis.
     *
     * @return false if the step failed
     */
    private static boolean safely(long projectId, Object check, Runnable step) {
        try {
            step.run();
            return true;
        } catch (RuntimeException e) {
            log.warn("Check {} failed for project={}; left out of this run: {}", check.getClass().getSimpleName(),
                    projectId, e.toString());
            return false;
        }
    }

    /** Placeholders whose stored value shapes include a prefix pattern, planned with a constant prefix. */
    static Map<Integer, String> prefixLiterals(IndexAdvisor.LikeShapes shapes) {
        Map<Integer, String> literals = new HashMap<>();
        shapes.prefixAndTotalByParam().keySet().forEach(index -> {
            if (shapes.prefix(index)) {
                literals.put(index, Fingerprints.PREFIX_LITERAL);
            }
        });
        return literals;
    }

    private static ProblemDraft fullScanDraft(FingerprintGroup g, Table t, PlanParser.SeqScan scan,
                                              IndexAdvisor.Advice advice, Map<String, Long> endpointTotals) {
        long total = endpointTotals.getOrDefault(g.endpoint(), 0L);
        Problem problem = new Problem(null, Problem.FULL_SCAN, Problem.OPEN, g.endpoint(), g.fingerprint(), g.sql(),
                g.calls(), g.durationNanos(), total == 0 ? 0.0 : (double) g.durationNanos() / total, g.location(),
                null, new Problem.FullScan(t.schema(), t.name(), t.estimatedRows(), scan.planRows(), scan.filter(),
                        advice.candidate().isEmpty() ? advice.reason() : null));
        List<Recommendation> recommendations = advice.candidate()
                .map(c -> List.of(new Recommendation(null, null, Recommendation.CREATE_INDEX,
                        Recommendation.UNVERIFIED,
                        "Add an index on " + t.name() + (c.columns().size() == 1
                                && c.columns().get(0).opclass() == null ? "." + columnList(c)
                                : " (" + columnList(c) + ")"),
                        c.ddl(), g.sql(), null, null, null, null, null, null, null, null, null)))
                .orElse(List.of());
        return new ProblemDraft(problem, recommendations);
    }

    /**
     * US3.2; {@code session} null when no analysis database is available, {@code oneToOne} the association that the
     * repeated statement loads if it is one that Hibernate cannot batch (ADR 0105).
     */
    private ProblemDraft nPlusOneDraft(NPlusOneFinding found, Session session, Optional<AssociationMapping> oneToOne) {
        Optional<NPlusOneAdvisor.Fix> withoutCatalog = NPlusOneAdvisor.advise(found, Optional.empty());
        Optional<Table> child = session == null ? Optional.empty()
                : withoutCatalog.flatMap(fix -> session.table(null, fix.childTable()));
        Optional<String> referenced = child.flatMap(t -> session.referencedTable(t.oid(),
                withoutCatalog.orElseThrow().fkColumn()));
        boolean byId = withoutCatalog.isPresent() && referenced.isEmpty() && oneToOne.isEmpty()
                && loadedById(withoutCatalog.get(), child.orElse(null), session);
        // the GROUP BY query for aggregates is replayed with the ids of the parent statement (DEF-84)
        boolean noParent = byId || found.ownTransactions() && !NPlusOneAdvisor.isAggregate(found.sql());
        NPlusOneFinding f = noParent ? found.withoutParent() : referenced.map(found::withParentOn).orElse(found);
        Problem problem = new Problem(null, Problem.N_PLUS_ONE, Problem.OPEN, f.endpoint(), f.fingerprint(), f.sql(),
                f.calls(), f.durationNanos(), f.shareOfEndpointTime(), f.location(),
                new Problem.NPlusOne(f.parentSql(), f.repeatMax(), f.repeatMedian(), f.affectedRequests()), null);
        if (withoutCatalog.isEmpty()) {
            return new ProblemDraft(problem, List.of());
        }
        NPlusOneAdvisor.Fix fix = byId ? NPlusOneAdvisor.adviseById(f).orElseThrow()
                : oneToOne.isPresent() ? NPlusOneAdvisor.adviseOneToOne(f, referenced, oneToOne.get()).orElseThrow()
                : NPlusOneAdvisor.advise(f, referenced).orElseThrow();
        String supportingIndex = null;
        if (child.isPresent()) {
            supportingIndex = IndexAdvisor.advise(child.get(),
                            List.of(new Predicate(fix.fkColumn(), Kind.EQUALITY, 1)),
                            session.columns(child.get().oid()), new IndexAdvisor.LikeShapes(Map.of()),
                            session.indexes(child.get().oid()))
                    .candidate().map(IndexAdvisor.IndexCandidate::ddl).orElse(null);
        }
        Recommendation recommendation = new Recommendation(null, null, Recommendation.N_PLUS_ONE_FIX,
                Recommendation.UNVERIFIED, fix.summary(), supportingIndex, fix.beforeSql(), fix.afterSqlTemplate(),
                fix.afterSqlNote(), fix.parentSql(), fix.childTable(), fix.fkColumn(), fix.parentTable(),
                fix.association(), fix.batchSize(), fix.ormChanges());
        return new ProblemDraft(problem, List.of(recommendation));
    }

    /**
     * Whether the repeated statement reads rows by their own primary key and not for an association: the statement
     * before it reads the same table, or a table without a foreign key to this one (ADR 0098). Without the table in a
     * copy, only a column {@code id} after a statement on the same table or none counts.
     */
    private static boolean loadedById(NPlusOneAdvisor.Fix fix, Table table, Session session) {
        String parent = fix.parentTable();
        boolean ownTable = parent == null || parent.equalsIgnoreCase(fix.childTable());
        if (table == null) {
            return ownTable && "id".equalsIgnoreCase(fix.fkColumn());
        }
        return session.primaryKey(table.oid()).filter(fix.fkColumn()::equalsIgnoreCase).isPresent()
                && (ownTable || session.table(null, parent).filter(t -> session.references(t.oid(), table.oid()))
                        .isEmpty());
    }

    private static String columnList(IndexAdvisor.IndexCandidate c) {
        List<String> parts = new ArrayList<>();
        c.columns().forEach(col -> parts.add(col.name() + (col.opclass() == null ? "" : " " + col.opclass())));
        return String.join(", ", parts);
    }
}
