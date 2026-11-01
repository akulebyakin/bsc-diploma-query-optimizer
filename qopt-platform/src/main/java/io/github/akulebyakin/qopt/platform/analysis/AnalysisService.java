package io.github.akulebyakin.qopt.platform.analysis;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

import io.github.akulebyakin.qopt.platform.analysis.AnalysisDatabase.Session;
import io.github.akulebyakin.qopt.platform.analysis.AnalysisDatabase.Table;
import io.github.akulebyakin.qopt.platform.analysis.AnalysisRepository.FingerprintGroup;
import io.github.akulebyakin.qopt.platform.analysis.AnalysisRepository.ProblemDraft;
import io.github.akulebyakin.qopt.platform.analysis.FilterPredicates.Kind;
import io.github.akulebyakin.qopt.platform.analysis.FilterPredicates.Predicate;
import io.github.akulebyakin.qopt.platform.analysis.JdbcAnalysisDatabase.AnalysisDatabaseException;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * On-demand analysis of one project (PLAN.md Phase 2a steps 7 and 8): fingerprints, N+1 detection (US2.1), full-scan
 * detection on the analysis database (US2.2) and recommendations (US3.1, US3.2). Synchronous in the MVP; each run
 * replaces the project's problems and recommendations. Logs carry counts only, never SQL text.
 */
@Service
public class AnalysisService {

    static final int MIN_GENERIC_PLAN_VERSION = 16;

    private static final Logger log = LoggerFactory.getLogger(AnalysisService.class);

    private final AnalysisRepository repository;
    private final AnalysisDatabase database;
    private final AnalysisProperties properties;
    private final Clock clock;

    AnalysisService(AnalysisRepository repository, AnalysisDatabase database, AnalysisProperties properties,
                    Clock clock) {
        this.repository = repository;
        this.database = database;
        this.properties = properties;
        this.clock = clock;
    }

    /** Runs the analysis; empty if the project does not exist. */
    public Optional<AnalysisRun> analyze(long projectId) {
        if (!repository.projectExists(projectId)) {
            return Optional.empty();
        }
        Instant started = clock.instant();
        repository.backfillFingerprints(projectId);
        long[] counts = repository.counts(projectId);
        Map<String, Long> endpointTotals = repository.endpointTotals(projectId);
        NPlusOneDetector detector = new NPlusOneDetector(properties.nPlusOneThreshold());
        repository.forEachRequest(projectId, detector::acceptRequest);
        List<NPlusOneFinding> nPlusOne = detector.findings(endpointTotals);

        FullScanResult fullScan;
        List<ProblemDraft> drafts = new ArrayList<>();
        if (!database.configured()) {
            fullScan = FullScanResult.skipped("no analysis database configured (qopt.analysis.jdbc-url); full-scan"
                    + " detection and index recommendations need a copy restored from a snapshot");
            nPlusOne.forEach(f -> drafts.add(nPlusOneDraft(f, null)));
        } else {
            try (Session session = database.open()) {
                int version = session.serverMajorVersion();
                if (version < MIN_GENERIC_PLAN_VERSION) {
                    fullScan = FullScanResult.skipped("analysis database is PostgreSQL " + version
                            + "; EXPLAIN (GENERIC_PLAN) needs " + MIN_GENERIC_PLAN_VERSION + " or later");
                } else {
                    fullScan = detectFullScans(projectId, session, endpointTotals);
                }
                for (NPlusOneFinding f : nPlusOne) {
                    drafts.add(nPlusOneDraft(f, session));
                }
            } catch (AnalysisDatabaseException e) {
                log.warn("Analysis database failed for project={}: {}", projectId, e.getMessage());
                fullScan = FullScanResult.skipped("analysis database failed: " + e.getMessage());
                drafts.clear();
                nPlusOne.forEach(f -> drafts.add(nPlusOneDraft(f, null)));
            }
            drafts.addAll(fullScan.drafts());
        }

        AnalysisRun run = repository.saveRun(new AnalysisRun(null, projectId, started, clock.instant(), counts[0],
                counts[1], properties.nPlusOneThreshold(), properties.fullScanRowThreshold(), fullScan.status(),
                fullScan.note(), fullScan.explained(), fullScan.failed(), 0, 0, 0), drafts);
        log.info("Analysis done: project={} statements={} requests={} nPlusOne={} fullScan={} fullScanStatus={}"
                        + " plansExplained={} plansFailed={}", projectId, run.statements(), run.requests(),
                run.nPlusOneProblems(), run.fullScanProblems(), run.fullScanStatus(), run.plansExplained(),
                run.plansFailed());
        return Optional.of(run);
    }

    private record FullScanResult(String status, String note, int explained, int failed, List<ProblemDraft> drafts) {

        static FullScanResult skipped(String note) {
            return new FullScanResult(AnalysisRun.SKIPPED, note, 0, 0, List.of());
        }
    }

    /** US2.2 and US3.1: one generic plan per SELECT fingerprint, one problem per flagged table and endpoint. */
    private FullScanResult detectFullScans(long projectId, Session session, Map<String, Long> endpointTotals) {
        Map<String, List<FingerprintGroup>> byFingerprint = new LinkedHashMap<>();
        for (FingerprintGroup g : repository.fingerprintGroups(projectId)) {
            byFingerprint.computeIfAbsent(g.fingerprint(), k -> new ArrayList<>()).add(g);
        }
        Map<String, Optional<Table>> tables = new HashMap<>();
        List<ProblemDraft> drafts = new ArrayList<>();
        int explained = 0;
        int failed = 0;
        for (Map.Entry<String, List<FingerprintGroup>> entry : byFingerprint.entrySet()) {
            String sql = entry.getValue().get(0).sql();
            if (!isSelect(sql)) {
                continue;
            }
            String plan;
            try {
                plan = session.explainGenericPlan(Fingerprints.toPositional(sql));
                explained++;
            } catch (AnalysisDatabaseException | IllegalArgumentException e) {
                failed++;
                log.info("EXPLAIN failed: project={} fingerprint={} reason={}", projectId, entry.getKey(),
                        e.getMessage());
                continue; // e.g. a masked literal in a position where PostgreSQL needs a constant
            }
            for (PlanParser.SeqScan scan : PlanParser.seqScans(plan)) {
                Optional<Table> table = tables.computeIfAbsent(scan.relation(), session::table);
                if (table.isEmpty() || table.get().estimatedRows() <= properties.fullScanRowThreshold()) {
                    continue;
                }
                Table t = table.get();
                List<Predicate> predicates = FilterPredicates.parse(scan.filter(), scan.alias());
                IndexAdvisor.Advice advice = IndexAdvisor.advise(t, predicates, session.columns(t.oid()),
                        repository.likeShapes(projectId, entry.getKey()), session.indexes(t.oid()));
                for (FingerprintGroup g : entry.getValue()) {
                    drafts.add(fullScanDraft(g, t, scan, advice, endpointTotals));
                }
            }
        }
        return new FullScanResult(AnalysisRun.DONE, null, explained, failed, drafts);
    }

    private static ProblemDraft fullScanDraft(FingerprintGroup g, Table t, PlanParser.SeqScan scan,
                                              IndexAdvisor.Advice advice, Map<String, Long> endpointTotals) {
        long total = endpointTotals.getOrDefault(g.endpoint(), 0L);
        Problem problem = new Problem(null, Problem.FULL_SCAN, Problem.OPEN, g.endpoint(), g.fingerprint(), g.sql(),
                g.calls(), g.durationNanos(), total == 0 ? 0.0 : (double) g.durationNanos() / total, g.location(),
                null, new Problem.FullScan(t.schema(), t.name(), t.estimatedRows(), scan.planRows(), scan.filter()));
        List<Recommendation> recommendations = advice.candidate()
                .map(c -> List.of(new Recommendation(null, null, Recommendation.CREATE_INDEX,
                        Recommendation.UNVERIFIED,
                        "Sequential scan on " + t.schema() + "." + t.name() + " (about " + Math.round(t.estimatedRows())
                                + " rows); proposed index on " + columnList(c),
                        c.ddl(), g.sql(), null, null, null, null, null, null, null, null)))
                .orElse(List.of());
        return new ProblemDraft(problem, recommendations);
    }

    /** US3.2; {@code session} null when no analysis database is available. */
    private ProblemDraft nPlusOneDraft(NPlusOneFinding f, Session session) {
        Problem problem = new Problem(null, Problem.N_PLUS_ONE, Problem.OPEN, f.endpoint(), f.fingerprint(), f.sql(),
                f.calls(), f.durationNanos(), f.shareOfEndpointTime(), f.location(),
                new Problem.NPlusOne(f.parentSql(), f.repeatMax(), f.repeatMedian(), f.affectedRequests()), null);
        Optional<NPlusOneAdvisor.Fix> withoutCatalog = NPlusOneAdvisor.advise(f, Optional.empty());
        if (withoutCatalog.isEmpty()) {
            return new ProblemDraft(problem, List.of());
        }
        NPlusOneAdvisor.Fix fix = withoutCatalog.get();
        String supportingIndex = null;
        if (session != null) {
            Optional<Table> child = session.table(fix.childTable());
            if (child.isPresent()) {
                Optional<String> referenced = session.referencedTable(child.get().oid(), fix.fkColumn());
                if (referenced.isPresent()) {
                    fix = NPlusOneAdvisor.advise(f, referenced).orElse(fix);
                }
                supportingIndex = IndexAdvisor.advise(child.get(),
                                List.of(new Predicate(fix.fkColumn(), Kind.EQUALITY, 1)),
                                session.columns(child.get().oid()), new IndexAdvisor.LikeShapes(Map.of()),
                                session.indexes(child.get().oid()))
                        .candidate().map(IndexAdvisor.IndexCandidate::ddl).orElse(null);
            }
        }
        Recommendation recommendation = new Recommendation(null, null, Recommendation.N_PLUS_ONE_FIX,
                Recommendation.UNVERIFIED, fix.summary(), supportingIndex, fix.beforeSql(), fix.afterSqlTemplate(),
                fix.parentSql(), fix.childTable(), fix.fkColumn(), fix.parentTable(), fix.association(),
                fix.batchSize(), fix.ormChanges());
        return new ProblemDraft(problem, List.of(recommendation));
    }

    static boolean isSelect(String sql) {
        String head = sql.stripLeading().toLowerCase(Locale.ROOT);
        return head.startsWith("select") || head.startsWith("with");
    }

    private static String columnList(IndexAdvisor.IndexCandidate c) {
        List<String> parts = new ArrayList<>();
        c.columns().forEach(col -> parts.add(col.name() + (col.opclass() == null ? "" : " " + col.opclass())));
        return String.join(", ", parts);
    }
}
