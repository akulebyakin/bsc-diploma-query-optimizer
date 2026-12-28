package io.github.akulebyakin.qopt.worker.analysis;

import java.util.ArrayList;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;

import io.github.akulebyakin.qopt.commons.workload.StatementFingerprint;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class NPlusOneDetectorTest {

    @ParameterizedTest
    @CsvSource({"9, false", "10, true", "11, true"})
    void thresholdBoundary(int repeats, boolean found) {
        Rows rows = new Rows().add("r1", Rows.PETS_SQL);
        for (int i = 0; i < repeats; i++) {
            rows.add("r1", Rows.VISITS_SQL);
        }
        List<NPlusOneFinding> findings = NPlusOneDetector.detect(rows.list(), 10);
        assertThat(findings).hasSize(found ? 1 : 0);
        if (found) {
            assertThat(findings.get(0).repeatMax()).isEqualTo(repeats);
            assertThat(findings.get(0).parentSql()).isEqualTo(Rows.PETS_SQL);
        }
    }

    @Test
    void petClinicOwnerPageFindsVisitsButNotPets() {
        // spike: 14 and 17 visits statements, 5 pets statements per owner list page
        Rows rows = new Rows().ownerPage("a", 3, 3, 3, 3, 2).ownerPage("b", 4, 4, 3, 3, 3);
        List<NPlusOneFinding> findings = NPlusOneDetector.detect(rows.list(), 10);

        assertThat(findings).singleElement().satisfies(f -> {
            assertThat(f.sql()).isEqualTo(Rows.VISITS_SQL);
            assertThat(f.endpoint()).isEqualTo("GET /owners");
            assertThat(f.repeatMax()).isEqualTo(17);
            assertThat(f.repeatMedian()).isEqualTo(15.5);
            assertThat(f.affectedRequests()).isEqualTo(2);
            assertThat(f.calls()).isEqualTo(31);
            // interleaved with pets: the nearest different statement before the first visits query is pets
            assertThat(f.parentSql()).isEqualTo(Rows.PETS_SQL);
            assertThat(f.location()).isEqualTo(Rows.CONTROLLER);
            // all statements take the same time: 31 of 2 + 10 + 31 = 43
            assertThat(f.shareOfEndpointTime()).isCloseTo(31.0 / 43, org.assertj.core.data.Offset.offset(1e-9));
        });
    }

    /** RealWorld, GET /articles: the page, its count(*), then per article the tags and the favourites. */
    @Test
    void parentIsTheStatementOnTheReferencedTableNotItsCountOrASibling() {
        String page = "select a.id, a.title from articles a fetch first ? rows only";
        String count = "select count(a.id) from articles a";
        String tags = "select t.article_id, t.tag_id from articles_tags t where t.article_id=?";
        String favourites = "select f.article_id, f.user_id from article_favorites f where f.article_id=?";
        Rows rows = new Rows().add("r1", page).add("r1", count);
        for (int i = 0; i < 10; i++) {
            rows.add("r1", tags).add("r1", favourites);
        }
        List<NPlusOneFinding> findings = NPlusOneDetector.detect(rows.list(), 10);

        assertThat(findings).hasSize(2).allSatisfy(f -> {
            NPlusOneFinding known = f.withParentOn("articles");
            assertThat(known.parentSql()).isEqualTo(page);
            assertThat(known.parentFingerprint()).isEqualTo(StatementFingerprint.of(page));
            assertThat(f.withParentOn("users")).isEqualTo(f); // no such statement before the repeats
        });
        // without a catalog a count(*) is still no parent: it returns no ids
        assertThat(findings).filteredOn(f -> f.sql().equals(tags)).singleElement()
                .satisfies(f -> assertThat(f.parentSql()).isEqualTo(page));
    }

    @Test
    void interleavedRequestsAreCountedSeparately() {
        // two requests of 6 repeats each, interleaved in time: 12 statements together, but 6 per request
        Rows rows = new Rows().add("r1", Rows.PETS_SQL).add("r2", Rows.PETS_SQL);
        for (int i = 0; i < 6; i++) {
            rows.add("r1", Rows.VISITS_SQL).add("r2", Rows.VISITS_SQL);
        }
        assertThat(NPlusOneDetector.detect(rows.list(), 10)).isEmpty();

        for (int i = 0; i < 4; i++) {
            rows.add("r1", Rows.VISITS_SQL);
        }
        assertThat(NPlusOneDetector.detect(rows.list(), 10)).singleElement()
                .satisfies(f -> assertThat(f.repeatMax()).isEqualTo(10));
    }

    @Test
    void statementsOutsideARequestAreIgnored() {
        Rows rows = new Rows().add(null, null, Rows.PETS_SQL, 1);
        for (int i = 0; i < 20; i++) {
            rows.add(null, null, Rows.VISITS_SQL, 1);
        }
        assertThat(NPlusOneDetector.detect(rows.list(), 10)).isEmpty();
    }

    @Test
    void fingerprintGroupsCaseWhitespaceAndInListLength() {
        Rows rows = new Rows().add("r1", Rows.PETS_SQL);
        for (int i = 0; i < 5; i++) {
            rows.add("r1", "select * from visits v where v.pet_id in (?, ?) and v.id = ?");
            rows.add("r1", "SELECT *  FROM visits v\n WHERE v.pet_id IN (?,?,?,?) AND v.id = ?");
        }
        assertThat(NPlusOneDetector.detect(rows.list(), 10)).singleElement()
                .satisfies(f -> assertThat(f.repeatMax()).isEqualTo(10));
    }

    @Test
    void repeatsWithoutParametersOrWithoutAPrecedingStatementAreNotNPlusOne() {
        Rows noParams = new Rows().add("r1", Rows.PETS_SQL);
        for (int i = 0; i < 12; i++) {
            noParams.add("r1", "select now()");
        }
        assertThat(NPlusOneDetector.detect(noParams.list(), 10)).isEmpty();

        Rows noParent = new Rows();
        for (int i = 0; i < 12; i++) {
            noParent.add("r1", Rows.VISITS_SQL);
        }
        assertThat(NPlusOneDetector.detect(noParent.list(), 10)).isEmpty();
    }

    @Test
    void repeatedWritesAreNotNPlusOne() {
        // 10 deletes in a loop: a batching problem, not an N+1 load
        Rows rows = new Rows().add("r1", Rows.PETS_SQL);
        for (int i = 0; i < 12; i++) {
            rows.add("r1", "delete from visits where id = ?");
        }
        assertThat(NPlusOneDetector.detect(rows.list(), 10)).isEmpty();
    }

    @Test
    void findingsAreSeparatedByEndpointAndThresholdIsConfigurable() {
        Rows rows = new Rows();
        rows.add("a", "GET /owners", Rows.PETS_SQL, 1);
        rows.add("b", "GET /owners/{ownerId}", Rows.PETS_SQL, 1);
        for (int i = 0; i < 6; i++) {
            rows.add("a", "GET /owners", Rows.VISITS_SQL, 1);
            rows.add("b", "GET /owners/{ownerId}", Rows.VISITS_SQL, 1);
        }
        assertThat(NPlusOneDetector.detect(rows.list(), 10)).isEmpty();
        assertThat(NPlusOneDetector.detect(rows.list(), 5)).extracting(NPlusOneFinding::endpoint)
                .containsExactlyInAnyOrder("GET /owners", "GET /owners/{ownerId}");
        assertThatThrownBy(() -> new NPlusOneDetector(0)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void medianOfEvenAndOddCounts() {
        assertThat(NPlusOneDetector.median(List.of(14, 17))).isEqualTo(15.5);
        assertThat(NPlusOneDetector.median(List.of(17, 10, 14))).isEqualTo(14.0);
    }

    @Test
    void thresholdOfOneIsAccepted() {
        Rows rows = new Rows().add("r1", Rows.PETS_SQL).add("r1", Rows.VISITS_SQL);
        assertThat(NPlusOneDetector.detect(rows.list(), 1)).extracting(NPlusOneFinding::sql)
                .containsExactly(Rows.VISITS_SQL);
    }

    @Test
    void emptyRequestsAndRequestsWithoutIdAreIgnored() {
        NPlusOneDetector detector = new NPlusOneDetector(2);
        detector.acceptRequest(List.of());
        Rows outside = new Rows().add(null, "GET /owners", Rows.PETS_SQL, 1);
        for (int i = 0; i < 3; i++) {
            outside.add(null, "GET /owners", Rows.VISITS_SQL, 1);
        }
        detector.acceptRequest(outside.list());
        assertThat(detector.findings(java.util.Map.of())).isEmpty();
    }

    @Test
    void parentIsTheStatementBeforeTheFirstRepeatNotAfterIt() {
        Rows rows = new Rows().add("r1", Rows.OWNERS_SQL).add("r1", Rows.VISITS_SQL).add("r1", Rows.PETS_SQL);
        for (int i = 0; i < 9; i++) {
            rows.add("r1", Rows.VISITS_SQL);
        }
        assertThat(NPlusOneDetector.detect(rows.list(), 10)).singleElement()
                .satisfies(f -> assertThat(f.parentSql()).isEqualTo(Rows.OWNERS_SQL));
    }

    @Test
    void parentTiesGoToTheParentSeenFirst() {
        // two requests, each 10 visits statements; one after pets, one after owners: one each, pets seen first
        Rows rows = new Rows().add("a", Rows.PETS_SQL);
        for (int i = 0; i < 10; i++) {
            rows.add("a", Rows.VISITS_SQL);
        }
        rows.add("b", Rows.OWNERS_SQL);
        for (int i = 0; i < 10; i++) {
            rows.add("b", Rows.VISITS_SQL);
        }
        assertThat(NPlusOneDetector.detect(rows.list(), 10)).singleElement().satisfies(f -> {
            assertThat(f.parentSql()).isEqualTo(Rows.PETS_SQL);
            assertThat(f.parentFingerprint()).isEqualTo(StatementFingerprint.of(Rows.PETS_SQL));
        });
    }

    @Test
    void withoutEndpointTimeOrKnownLocationTheShareIsZeroAndTheLocationUnknown() {
        NPlusOneDetector detector = new NPlusOneDetector(3);
        java.util.List<StatementRow> request = new java.util.ArrayList<>();
        request.add(new StatementRow(1, "r", "GET /x", 5, Rows.PETS_SQL, StatementFingerprint.of(Rows.PETS_SQL), null));
        for (int i = 0; i < 3; i++) {
            request.add(new StatementRow(2 + i, "r", "GET /x", 5, Rows.VISITS_SQL, StatementFingerprint.of(Rows.VISITS_SQL),
                    new StatementRow.Location(null, "m", 1)));
        }
        detector.acceptRequest(request);
        assertThat(detector.findings(java.util.Map.of())).singleElement().satisfies(f -> {
            assertThat(f.shareOfEndpointTime()).isZero();
            assertThat(f.durationNanos()).isEqualTo(15);
            assertThat(f.location()).isEqualTo(StatementRow.Location.UNKNOWN);
        });
    }

    @Test
    void findingsAreOrderedByShareOfEndpointTimeLargestFirst() {
        Rows rows = new Rows();
        rows.add("a", "GET /small", Rows.PETS_SQL, 100);
        rows.add("b", "GET /large", Rows.PETS_SQL, 1);
        for (int i = 0; i < 3; i++) {
            rows.add("a", "GET /small", Rows.VISITS_SQL, 1);
            rows.add("b", "GET /large", Rows.VISITS_SQL, 100);
        }
        // small: 3 of 103; large: 300 of 301
        assertThat(NPlusOneDetector.detect(rows.list(), 3)).extracting(NPlusOneFinding::endpoint)
                .containsExactly("GET /large", "GET /small");
    }

    private static StatementRow row(int id, String sql, Integer transaction) {
        return new StatementRow(id, "r", "JOB Mailer.send", 5, sql, StatementFingerprint.of(sql), null, 1, id, null, null,
                null, transaction);
    }

    /** ADR 0105: a batch cannot reach over the end of a transaction. */
    @Test
    void tellsRepeatsInTransactionsOfTheirOwn() {
        for (Integer[] transactions : new Integer[][] {{2, 3, 4, 5, 6}, {1, 1, 1, 1, 1}, {null, null, null, null, null}}) {
            List<StatementRow> request = new ArrayList<>(List.of(row(1, Rows.PETS_SQL, 1)));
            for (int i = 0; i < transactions.length; i++) {
                request.add(row(2 + i, Rows.VISITS_SQL, transactions[i]));
            }
            assertThat(NPlusOneDetector.detect(request, 5)).singleElement().satisfies(f ->
                    assertThat(f.ownTransactions()).isEqualTo(Integer.valueOf(2).equals(transactions[0])));
        }
    }
}
