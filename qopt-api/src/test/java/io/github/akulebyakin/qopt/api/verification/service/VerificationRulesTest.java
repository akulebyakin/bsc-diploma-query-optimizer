package io.github.akulebyakin.qopt.api.verification.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.sql.SQLException;
import java.time.Instant;
import java.util.List;
import java.util.Map;

import io.github.akulebyakin.qopt.commons.reference.ProblemType;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.dao.DataIntegrityViolationException;

class VerificationRulesTest {

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "select o.id from owners o|false",
            "  (SELECT 1)|false",
            "WITH x AS (select 1) select * from x|false",
            "selection_of_rows()|true",
            "insert into owners values (?)|true",
            "update owners set a = ?|true",
            "with_cte|true",
            "select|false"})
    void onlyReadQueriesDoNotChangeData(String sql, boolean changesData) {
        assertThat(VerificationRules.changesData(sql)).isEqualTo(changesData);
    }

    @Test
    void aMissingStatementCountsAsChangingData() {
        assertThat(VerificationRules.changesData(null)).isTrue();
    }

    @Test
    void problemTitlesNameTypeAndEndpoint() {
        assertThat(VerificationRules.problemTitle(ProblemType.N_PLUS_ONE, "GET /owners"))
                .isEqualTo("Repeated queries (N+1) in GET /owners");
        assertThat(VerificationRules.problemTitle(ProblemType.FULL_SCAN, null)).isEqualTo("Full table scan");
        assertThat(VerificationRules.problemTitle(ProblemType.FULL_SCAN, " ")).isEqualTo("Full table scan");
    }

    @Test
    void workloadIdsBelongToTheEndpointAndAPeriod() {
        assertThat(Workloads.id("GET /owners", WorkloadPeriod.LAST_7_DAYS)).isEqualTo("GET /owners|7d");
        assertThat(Workloads.parse("GET /owners", "GET /owners|30d")).contains(WorkloadPeriod.LAST_30_DAYS);
        assertThat(Workloads.parse("GET /owners", "GET /vets|30d")).isEmpty();
        assertThat(Workloads.parse("GET /owners", "GET /owners|1y")).isEmpty();
        assertThat(Workloads.parse("GET /owners", "GET /owners")).isEmpty();
        assertThat(Workloads.parse("GET /owners", null)).isEmpty();
        assertThat(Workloads.parse(null, Workloads.NO_ENDPOINT + "|24h")).contains(WorkloadPeriod.LAST_24_HOURS);
        assertThat(Workloads.label(null, WorkloadPeriod.LAST_24_HOURS))
                .isEqualTo("Recorded requests of requests without endpoint, last 24 hours");
    }

    @Test
    void optionsListEveryPeriodWithItsCount() {
        List<WorkloadOption> options = Workloads.options("GET /a", new RecordedRequests(1, 2, 3));
        assertThat(options).extracting(WorkloadOption::requests).containsExactly(1L, 2L, 3L);
        assertThat(WorkloadPeriod.ofCode("7d")).contains(WorkloadPeriod.LAST_7_DAYS);
        assertThat(WorkloadPeriod.ofCode("8d")).isEmpty();
    }

    @Test
    void plansAreReadFromTheEvidence() {
        assertThat(Plans.first(Map.of("beforePlans", List.of(Map.of("label", "q", "json", "[1]"))), "beforePlans"))
                .isEqualTo("[1]");
        assertThat(Plans.first(Map.of("beforePlans", List.of()), "beforePlans")).isNull();
        assertThat(Plans.first(Map.of("beforePlans", List.of("text")), "beforePlans")).isNull();
        assertThat(Plans.first(Map.of("beforePlans", List.of(Map.of("label", "q"))), "beforePlans")).isNull();
        assertThat(Plans.first(Map.of(), "beforePlans")).isNull();
        assertThat(Plans.first(null, "beforePlans")).isNull();
    }

    @Test
    void helpersOfTheService() {
        Instant start = Instant.parse("2026-11-25T10:00:00Z");
        assertThat(VerificationService.durationSeconds(start, start.plusMillis(61_600))).isEqualTo(62L);
        assertThat(VerificationService.durationSeconds(start, null)).isNull();
        assertThat(VerificationService.durationSeconds(null, start)).isNull();
        assertThat(VerificationService.snapshotName("petclinic.dump")).isEqualTo("petclinic");
        assertThat(VerificationService.snapshotName("petclinic.sql")).isEqualTo("petclinic.sql");
        assertThat(VerificationService.snapshotName(null)).isNull();
        assertThat(VerificationService.stats(100_000_000.0, null, new BigDecimal("2.5")))
                .isEqualTo(new VariantStats(100.0, 0.0, 2.5));
        assertThat(VerificationService.stats(null, 1_000_000.0, null)).isEqualTo(new VariantStats(0.0, 1.0, 0.0));
    }

    @Test
    void onlyTheActiveJobIndexMeansVerificationRunning() {
        SQLException unique = new SQLException("duplicate key value violates unique constraint "
                + "\"verification_run_one_active_uq\"", "23505");
        assertThat(VerificationService.violates(new DataIntegrityViolationException("x", unique),
                VerificationService.ONE_ACTIVE_INDEX)).isTrue();
        SQLException other = new SQLException("duplicate key value violates unique constraint \"other\"", "23505");
        assertThat(VerificationService.violates(new DataIntegrityViolationException("x", other),
                VerificationService.ONE_ACTIVE_INDEX)).isFalse();
        SQLException foreignKey = new SQLException("verification_run_one_active_uq", "23503");
        assertThat(VerificationService.violates(new DataIntegrityViolationException("x", foreignKey),
                VerificationService.ONE_ACTIVE_INDEX)).isFalse();
        assertThat(VerificationService.violates(new DataIntegrityViolationException("x"),
                VerificationService.ONE_ACTIVE_INDEX)).isFalse();
    }
}
