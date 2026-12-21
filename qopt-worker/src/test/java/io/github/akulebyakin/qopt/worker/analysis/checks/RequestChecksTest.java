package io.github.akulebyakin.qopt.worker.analysis.checks;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;

import io.github.akulebyakin.qopt.commons.workload.StatementFingerprint;
import io.github.akulebyakin.qopt.worker.analysis.Problem;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class RequestChecksTest {

    static final String VETS = "select v1_0.id,v1_0.first_name from vets v1_0";
    static final String OWNER = "select o1_0.id from owners o1_0 where o1_0.id=?";
    static final String INSERT_VISIT = "insert into visits (pet_id,visit_date,description) values (?,?,?)";
    static final String UPDATE_PET = "update pets set name=? where id=?";
    static final String NEXTVAL = "select nextval(?)";

    // C03

    @Test
    void identicalSelectRepeatedInOneRequestIsFound() {
        List<CheckFinding> findings = new Trace().add("r1", "GET /vets", VETS, 3).add("r2", "GET /vets", VETS, 2)
                .run(new RepeatedQueryCheck());

        assertThat(findings).singleElement().satisfies(f -> {
            assertThat(f.type()).isEqualTo("REPEATED_QUERY");
            assertThat(f.fingerprint()).isEqualTo(StatementFingerprint.of(VETS));
            assertThat(f.calls()).isEqualTo(5);
            assertThat(Trace.fact(f, "repeats_max")).isEqualTo("3");
            assertThat(Trace.fact(f, "repeats_median")).isEqualTo("2.5");
            assertThat(Trace.fact(f, "redundant_executions")).isEqualTo("3");
            assertThat(f.location()).isEqualTo(Trace.LOCATION);
        });
    }

    @Test
    void repeatsWithPlaceholdersOrOncePerRequestAreNotRepeatedQueries() {
        assertThat(new Trace().add("r1", "GET /owners/{id}", OWNER, 4).add("r2", "GET /vets", VETS, 1)
                .add("r3", "GET /vets", VETS, 1).run(new RepeatedQueryCheck())).isEmpty();
    }

    @Test
    void writeBetweenRepeatsMayChangeTheResult() {
        assertThat(new Trace().add("r1", "POST /vets", VETS, 1).add("r1", "POST /vets", UPDATE_PET, 1)
                .add("r1", "POST /vets", VETS, 1).run(new RepeatedQueryCheck())).isEmpty();
    }

    // C04

    @Test
    void petClinicOwnerPageIsChattyAndNamesThePetsRepeats() {
        Trace trace = new Trace();
        for (String r : List.of("a", "b", "c")) {
            trace.add(r, "GET /owners", "select count(o1_0.id) from owners o1_0 where o1_0.last_name like ?", 1)
                    .add(r, "GET /owners", "select o1_0.id from owners o1_0 where o1_0.last_name like ? limit ?", 1)
                    .add(r, "GET /owners", "select p1_0.id from pets p1_0 where p1_0.owner_id=?", 5)
                    .add(r, "GET /owners", "select v1_0.id from visits v1_0 where v1_0.pet_id=?", 14);
        }
        List<CheckFinding> findings = trace.run(new ChattyRequestCheck(20));

        assertThat(findings).singleElement().satisfies(f -> {
            assertThat(f.type()).isEqualTo("CHATTY_REQUEST");
            assertThat(f.endpoint()).isEqualTo("GET /owners");
            assertThat(f.subject()).isEqualTo("endpoint");
            assertThat(f.calls()).isEqualTo(63);
            assertThat(Trace.fact(f, "statements_median")).isEqualTo("21");
            assertThat(Trace.fact(f, "top_1")).startsWith("14.0 per request: select v1_0.id from visits");
            assertThat(Trace.fact(f, "top_2")).startsWith("5.0 per request: select p1_0.id from pets");
        });
    }

    @ParameterizedTest
    @CsvSource({"19, false", "20, true"})
    void chattyThresholdIsTheMedian(int statements, boolean found) {
        Trace trace = new Trace().add("r1", "GET /a", OWNER, statements).add("r2", "GET /a", OWNER, statements)
                .add("r3", "GET /a", OWNER, 100);
        assertThat(trace.run(new ChattyRequestCheck(20))).hasSize(found ? 1 : 0);
    }

    // C05

    @Test
    void insertsOneByOneAreFoundWithBatchingAdvice() {
        List<CheckFinding> findings = new Trace().add("r1", "POST /import", INSERT_VISIT, 12)
                .run(new WriteOneByOneCheck(10));

        assertThat(findings).singleElement().satisfies(f -> {
            assertThat(f.type()).isEqualTo("WRITE_ONE_BY_ONE");
            assertThat(Trace.fact(f, "statement_kind")).isEqualTo("INSERT");
            assertThat(Trace.fact(f, "table")).isEqualTo("visits");
            assertThat(Trace.fact(f, "advice")).contains("hibernate.jdbc.batch_size", "IDENTITY");
            assertThat(f.suggestion().kind()).isEqualTo("BATCH_WRITE");
            assertThat(f.suggestion().batchSize()).isEqualTo(12);
        });
    }

    @Test
    void batchedWritesAndFewWritesAreNotFound() {
        assertThat(new Trace().add("r1", "POST /import", INSERT_VISIT, 12, 30).run(new WriteOneByOneCheck(10)))
                .isEmpty();
        assertThat(new Trace().add("r1", "POST /import", UPDATE_PET, 9).run(new WriteOneByOneCheck(10))).isEmpty();
        assertThat(new Trace().add("r1", "GET /owners/{id}", OWNER, 12).run(new WriteOneByOneCheck(10))).isEmpty();
    }

    @Test
    void updatesOneByOneGetBulkUpdateAdvice() {
        List<CheckFinding> findings = new Trace().add("r1", "POST /pets", UPDATE_PET, 10)
                .run(new WriteOneByOneCheck(10));
        assertThat(Trace.fact(findings.get(0), "advice")).contains("bulk UPDATE");
        assertThat(findings.get(0).suggestion()).isNull();
        assertThat(Trace.fact(findings.get(0), "no_suggestion_reason")).contains("ADR 0066");
    }

    // C06

    @Test
    void sequenceCallPerNewRowIsFound() {
        List<CheckFinding> findings = new Trace().add("r1", "POST /import", NEXTVAL, 10)
                .add("r1", "POST /import", INSERT_VISIT, 10, 10).run(new SequencePerRowCheck(10));

        assertThat(findings).singleElement().satisfies(f -> {
            assertThat(f.type()).isEqualTo("SEQUENCE_PER_ROW");
            assertThat(Trace.fact(f, "calls_max")).isEqualTo("10");
            assertThat(Trace.fact(f, "advice")).contains("allocationSize");
        });
        assertThat(new Trace().add("r1", "POST /import", NEXTVAL, 9).run(new SequencePerRowCheck(10))).isEmpty();
    }

    // shared

    @Test
    void thresholdsBelowTwoAreRefused() {
        assertThatThrownBy(() -> new ChattyRequestCheck(1)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new WriteOneByOneCheck(1)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new SequencePerRowCheck(1)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void everyFindingEndsWithAdviceAndTheReasonWhyThereIsNoSuggestionUnlessItHasOne() {
        Trace trace = new Trace().add("r1", "POST /x", VETS, 2).add("r1", "POST /x", INSERT_VISIT, 10)
                .add("r1", "POST /x", NEXTVAL, 10);
        for (RequestCheck check : Checks.requestChecks(CheckProperties.defaults(), 10)) {
            for (CheckFinding f : trace.run(check)) {
                List<Problem.Fact> facts = f.facts();
                if (f.suggestion() == null) {
                    assertThat(facts.get(facts.size() - 2).name()).isEqualTo("advice");
                    assertThat(facts.get(facts.size() - 1).name()).isEqualTo("no_suggestion_reason");
                } else {
                    // ADR 0066: a replayable single-row INSERT carries a BATCH_WRITE suggestion instead of the reason
                    assertThat(facts.get(facts.size() - 1).name()).isEqualTo("advice");
                    assertThat(f.suggestion().kind()).isEqualTo("BATCH_WRITE");
                }
                assertThat(f.toProblem().generic().facts()).isEqualTo(facts);
            }
        }
    }

    @Test
    void disabledChecksRunNothing() {
        CheckProperties off = new CheckProperties(false, 20, 1000);
        assertThat(Checks.requestChecks(off, 10)).isEmpty();
        assertThat(Checks.planChecks(off, 10_000)).isEmpty();
        assertThat(Checks.catalogChecks(off)).isEmpty();
    }
}
