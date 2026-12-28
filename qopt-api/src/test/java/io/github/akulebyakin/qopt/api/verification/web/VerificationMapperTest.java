package io.github.akulebyakin.qopt.api.verification.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.List;

import io.github.akulebyakin.qopt.api.verification.service.MeasurementView;
import io.github.akulebyakin.qopt.api.verification.service.PlanPair;
import io.github.akulebyakin.qopt.api.verification.service.QueryChange;
import io.github.akulebyakin.qopt.api.verification.service.RunConditions;
import io.github.akulebyakin.qopt.api.verification.service.RunSaving;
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
import io.github.akulebyakin.qopt.api.verification.web.dto.QueryChangeInfo;
import io.github.akulebyakin.qopt.api.verification.web.dto.QueryLoadInfo;
import io.github.akulebyakin.qopt.api.verification.web.dto.RunSavingInfo;
import io.github.akulebyakin.qopt.api.verification.web.dto.VerificationResultInfo;
import io.github.akulebyakin.qopt.commons.reference.RecommendationKind;
import io.github.akulebyakin.qopt.commons.reference.RecommendationStatus;
import io.github.akulebyakin.qopt.commons.reference.VerdictCode;
import io.github.akulebyakin.qopt.commons.reference.VerificationStatus;

import org.junit.jupiter.api.Test;

class VerificationMapperTest {

    static final Instant T = Instant.parse("2026-11-25T10:00:00Z");

    static VerificationView view() {
        return new VerificationView(7, 3, "Index", 2, VerificationStatus.DONE, T, T, T.plusSeconds(60), "D. D.", 10,
                null, 4, null, null, null, VerdictCode.IMPROVES);
    }

    @Test
    void optionsAndListsKeepEveryField() {
        var options = VerificationMapper.toInfo(new VerificationOptions(
                List.of(new WorkloadOption("GET /a|24h", "label", 5)),
                List.of(new SnapshotOption(1, "a.dump", "18.0", 10, T, "T. L.", true)), 10, 10, 50));
        assertThat(options.workloads().getFirst().requests()).isEqualTo(5);
        assertThat(options.snapshots().getFirst().registeredBy()).isEqualTo("T. L.");
        assertThat(options.snapshots().getFirst().uploaded()).isTrue();
        assertThat(options.maxRepetitions()).isEqualTo(50);

        var list = VerificationMapper.toInfo(new VerificationPage(List.of(new VerificationListItem(7, 3, "Index",
                VerificationStatus.DONE, VerdictCode.IMPROVES, "D. D.", T, 60L, 14.2, 3.1, 4.6)), 0, 50, 1, 1));
        assertThat(list.items().getFirst().durationSeconds()).isEqualTo(60L);
        assertThat(list.items().getFirst().beforeMedianMs()).isEqualTo(14.2);
        assertThat(list.items().getFirst().afterMedianMs()).isEqualTo(3.1);
        assertThat(list.items().getFirst().speedup()).isEqualTo(4.6);
        assertThat(list.page().totalElements()).isEqualTo(1);

        assertThat(VerificationMapper.toInfo(view()).verdict()).isEqualTo(VerdictCode.IMPROVES);
    }

    @Test
    void theResultCarriesTheSuggestionAndTheEvidence() {
        SuggestionView suggestion = new SuggestionView(3, 2, "Search without an index: owners",
                RecommendationKind.CREATE_INDEX, RecommendationStatus.VERIFIED, "Index", VerdictCode.IMPROVES, 10.0,
                7L, T, "CREATE INDEX ...", false, null, List.of(new StatusChangeView(RecommendationStatus.UNVERIFIED,
                RecommendationStatus.VERIFIED, T, null, null)), List.of(2L, 5L), null);
        VerificationResultInfo info = VerificationMapper.toInfo(new VerificationResultView(view(), suggestion, "copy",
                VerdictCode.IMPROVES, 0.1, 0.09, 0.11, 0.95, 1.05, 0.03, 0.1, new VariantStats(100, 110, 2),
                new VariantStats(10, 11, 2), List.of(new MeasurementView(7, "BEFORE", 100, 2)), "[]", null,
                List.of(new PlanPair("child -> batch", "select 1", "select 2", "[]", "[{}]")),
                List.of(new QueryChange("child", "select 1", new QueryChange.Load(14, 90), null)),
                new RunConditions(3, 2.0, 1024, 0.5, 1, 2, null, null, 4, "17.6", "17.12", 0.05,
                        List.of("a note")), "Recorded executions of the query, last 7 days",
                new RunSaving("JOB InvoiceJob.sendPending", "run", 900, 1200)));

        assertThat(info.suggestion().history()).hasSize(1);
        assertThat(info.suggestion().diff()).isNull();
        assertThat(info.workload()).isEqualTo("Recorded executions of the query, last 7 days");
        assertThat(info.saving()).isEqualTo(new RunSavingInfo("JOB InvoiceJob.sendPending", "RUN", 900, 1200));
        assertThat(info.conditions().requestsPerRun()).isEqualTo(4);
        assertThat(info.conditions().copyVersion()).isEqualTo("17.6");
        assertThat(info.conditions().notes()).containsExactly("a note");
        assertThat(info.before().p95Ms()).isEqualTo(110);
        assertThat(info.measurements().getFirst().variant()).isEqualTo("BEFORE");
        assertThat(info.conditions().memoryLimitMb()).isEqualTo(1024);
        assertThat(info.planBefore()).isEqualTo("[]");
        assertThat(info.queries()).containsExactly(
                new QueryChangeInfo("child", "select 1", new QueryLoadInfo(14, 90), null));
        assertThat(info.plans()).singleElement().satisfies(p -> {
            assertThat(p.label()).isEqualTo("child -> batch");
            assertThat(p.sqlAfter()).isEqualTo("select 2");
            assertThat(p.after()).isEqualTo("[{}]");
        });
    }
}
