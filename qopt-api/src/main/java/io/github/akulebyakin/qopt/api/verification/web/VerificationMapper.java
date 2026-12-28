package io.github.akulebyakin.qopt.api.verification.web;

import io.github.akulebyakin.qopt.api.PageInfo;
import io.github.akulebyakin.qopt.api.verification.service.MeasurementView;
import io.github.akulebyakin.qopt.api.verification.service.PlanPair;
import io.github.akulebyakin.qopt.api.verification.service.QueryChange;
import io.github.akulebyakin.qopt.api.verification.service.RunConditions;
import io.github.akulebyakin.qopt.api.verification.service.SnapshotOption;
import io.github.akulebyakin.qopt.api.verification.service.StatusChangeView;
import io.github.akulebyakin.qopt.api.verification.service.SuggestionView;
import io.github.akulebyakin.qopt.api.verification.service.VariantStats;
import io.github.akulebyakin.qopt.api.verification.service.VerificationListItem;
import io.github.akulebyakin.qopt.api.verification.service.VerificationOptions;
import io.github.akulebyakin.qopt.api.verification.service.VerificationPage;
import io.github.akulebyakin.qopt.api.verification.service.VerificationResultView;
import io.github.akulebyakin.qopt.api.verification.service.VerificationView;
import io.github.akulebyakin.qopt.api.verification.service.WorkloadOption;
import io.github.akulebyakin.qopt.api.verification.web.dto.ConditionsInfo;
import io.github.akulebyakin.qopt.api.verification.web.dto.MeasurementInfo;
import io.github.akulebyakin.qopt.api.verification.web.dto.PlanPairInfo;
import io.github.akulebyakin.qopt.api.verification.web.dto.QueryChangeInfo;
import io.github.akulebyakin.qopt.api.verification.web.dto.QueryLoadInfo;
import io.github.akulebyakin.qopt.api.verification.web.dto.RunSavingInfo;
import io.github.akulebyakin.qopt.api.verification.web.dto.SnapshotInfo;
import io.github.akulebyakin.qopt.api.verification.web.dto.StatusChangeInfo;
import io.github.akulebyakin.qopt.api.verification.web.dto.SuggestionInfo;
import io.github.akulebyakin.qopt.api.verification.web.dto.VariantStatsInfo;
import io.github.akulebyakin.qopt.api.verification.web.dto.VerificationInfo;
import io.github.akulebyakin.qopt.api.verification.web.dto.VerificationList;
import io.github.akulebyakin.qopt.api.verification.web.dto.VerificationOptionsInfo;
import io.github.akulebyakin.qopt.api.verification.web.dto.VerificationResultInfo;
import io.github.akulebyakin.qopt.api.verification.web.dto.VerificationSummaryInfo;
import io.github.akulebyakin.qopt.api.verification.web.dto.Workload;
import java.util.Locale;

/** Maps the verification feature's service records to the contract's DTOs (hand-written, ADR 0021). */
final class VerificationMapper {

    private VerificationMapper() {
    }

    static VerificationOptionsInfo toInfo(VerificationOptions o) {
        return new VerificationOptionsInfo(o.workloads().stream().map(VerificationMapper::toInfo).toList(),
                o.snapshots().stream().map(VerificationMapper::toInfo).toList(), o.defaultRepetitions(),
                o.minRepetitions(), o.maxRepetitions());
    }

    static Workload toInfo(WorkloadOption w) {
        return new Workload(w.id(), w.label(), w.requests());
    }

    static SnapshotInfo toInfo(SnapshotOption s) {
        return new SnapshotInfo(s.id(), s.fileName(), s.serverVersion(), s.sizeBytes(), s.registeredAt(),
                s.registeredBy(), s.uploaded());
    }

    static VerificationInfo toInfo(VerificationView v) {
        return new VerificationInfo(v.id(), v.suggestionId(), v.suggestionTitle(), v.problemId(), v.status(),
                v.requestedAt(), v.startedAt(), v.finishedAt(), v.requestedBy(), v.repetitions(), v.queuePosition(),
                v.step(), v.run(), v.secondsLeft(), v.failureReason(), v.verdict());
    }

    static VerificationList toInfo(VerificationPage page) {
        return new VerificationList(page.items().stream().map(VerificationMapper::toInfo).toList(),
                new PageInfo(page.number(), page.size(), page.totalElements(), page.totalPages()));
    }

    static VerificationSummaryInfo toInfo(VerificationListItem i) {
        return new VerificationSummaryInfo(i.id(), i.suggestionId(), i.suggestionTitle(), i.status(), i.verdict(),
                i.requestedBy(), i.requestedAt(), i.durationSeconds(), i.beforeMedianMs(), i.afterMedianMs(),
                i.speedup());
    }

    static VerificationResultInfo toInfo(VerificationResultView r) {
        return new VerificationResultInfo(toInfo(r.verification()), toInfo(r.suggestion()), r.workload(), r.snapshotName(),
                r.verdict(), r.ratio(), r.ciLower(), r.ciUpper(), r.neutralLower(), r.neutralUpper(), r.baselineCv(),
                r.cvLimit(), toInfo(r.before()), toInfo(r.after()),
                r.measurements().stream().map(VerificationMapper::toInfo).toList(), r.planBefore(), r.planAfter(),
                r.plans().stream().map(VerificationMapper::toInfo).toList(),
                r.queries().stream().map(VerificationMapper::toInfo).toList(), toInfo(r.conditions()),
                r.saving() == null ? null : new RunSavingInfo(r.saving().endpoint(),
                        r.saving().unit().toUpperCase(Locale.ROOT), r.saving().savedMs(), r.saving().databaseMs()));
    }

    static PlanPairInfo toInfo(PlanPair p) {
        return new PlanPairInfo(p.label(), p.sqlBefore(), p.sqlAfter(), p.before(), p.after());
    }

    static QueryChangeInfo toInfo(QueryChange q) {
        return new QueryChangeInfo(q.label(), q.sql(), toInfo(q.before()), toInfo(q.after()));
    }

    private static QueryLoadInfo toInfo(QueryChange.Load load) {
        return load == null ? null : new QueryLoadInfo(load.runs(), load.ms());
    }

    static SuggestionInfo toInfo(SuggestionView s) {
        return new SuggestionInfo(s.id(), s.problemId(), s.problemTitle(), s.kind(), s.status(), s.title(),
                s.verdict(), s.speedup(), s.lastVerificationId(), s.lastTestedAt(), s.change(), null, null,
                s.changesData(), s.runningVerificationId(),
                s.history().stream().map(VerificationMapper::toInfo).toList(), s.problemIds(), s.mergedIntoId());
    }

    static StatusChangeInfo toInfo(StatusChangeView h) {
        return new StatusChangeInfo(h.oldStatus(), h.newStatus(), h.changedAt(), h.changedBy(), h.reason());
    }

    static VariantStatsInfo toInfo(VariantStats s) {
        return new VariantStatsInfo(s.medianMs(), s.p95Ms(), s.queriesPerRequest());
    }

    static MeasurementInfo toInfo(MeasurementView m) {
        return new MeasurementInfo(m.sequenceNo(), m.variant(), m.durationMs(), m.statementCount());
    }

    static ConditionsInfo toInfo(RunConditions c) {
        return new ConditionsInfo(c.warmupRuns(), c.cpuLimit(), c.memoryLimitMb(), c.latencyMs(), c.orderSeed(),
                c.synthesisSeed(), c.imageDigest(), c.scenarioVersionId(), c.requestsPerRun(), c.copyVersion(),
                c.serverVersion(), c.emptyQueryMs(), c.notes());
    }
}
