package io.github.akulebyakin.qopt.worker.analysis;

import java.util.ArrayList;
import java.util.List;

import io.github.akulebyakin.qopt.protocol.CodeLocation;
import io.github.akulebyakin.qopt.protocol.EventBatch;
import io.github.akulebyakin.qopt.protocol.LengthBucket;
import io.github.akulebyakin.qopt.protocol.ParamShape;
import io.github.akulebyakin.qopt.protocol.Protocol;
import io.github.akulebyakin.qopt.protocol.StatementEvent;

/**
 * Batches shaped like the PetClinic spike (bench/petclinic/README.md, Hibernate SQL log in
 * bench/petclinic/raw/2026-10-29-linux/): SQL as the collector before 2026-11-25 normalized it ({@code escape '\'} and
 * everything after it masked to one {@code ?}; the current collector keeps {@code fetch first ? rows only}, see
 * {@code PetClinicAnalysisIT}), one batch per request. Statement counts follow the spike: 21 and 24 statements on the
 * owner list (14 and 17 repeated {@code visits}, 5 {@code pets}), 6 {@code visits} on an owner page.
 */
final class SpikeBatches {

    static final String OWNERS_COUNT_SQL = "select count(o1_0.id) from owners o1_0 where o1_0.last_name like ? escape ?";
    static final String OWNER_BY_ID_SQL = "select o1_0.id,o1_0.address,o1_0.city,o1_0.first_name,o1_0.last_name,"
            + "o1_0.telephone,p1_0.owner_id,p1_0.id,p1_0.birth_date,p1_0.name,t1_0.id,t1_0.name from owners o1_0"
            + " left join pets p1_0 on o1_0.id=p1_0.owner_id left join types t1_0 on t1_0.id=p1_0.type_id"
            + " where o1_0.id=? order by p1_0.name";
    static final String PET_BY_ID_SQL = "select p1_0.id,p1_0.birth_date,p1_0.name,p1_0.owner_id,p1_0.type_id"
            + " from pets p1_0 where p1_0.id=?";
    static final String VISIT_COUNT_SQL = "select count(v1_0.id) from visits v1_0 where v1_0.pet_id=?";
    static final CodeLocation FIND_FORM = new CodeLocation(
            "org.springframework.samples.petclinic.owner.OwnerController", "processFindForm", 112);
    static final CodeLocation SHOW_OWNER = new CodeLocation(
            "org.springframework.samples.petclinic.owner.OwnerController", "showOwner", 165);

    private static final ParamShape PREFIX = new ParamShape(1, "VARCHAR", false, LengthBucket.UP_TO_8, false, true);
    private static final ParamShape INT_1 = new ParamShape(1, "INTEGER", false, LengthBucket.NOT_APPLICABLE, false,
            false);
    private static final ParamShape INT_2 = new ParamShape(2, "INTEGER", false, LengthBucket.NOT_APPLICABLE, false,
            false);

    private long clock = 1793567999000L;

    private SpikeBatches() {
    }

    /** Owner list page ({@code GET /owners?lastName=Abc}) with the given number of visits per pet query. */
    static EventBatch ownerList(SpikeBatches s, String requestId, int... visitsPerOwner) {
        List<StatementEvent> events = new ArrayList<>();
        events.add(s.event(requestId, "GET /owners", Rows.OWNERS_SQL, 900_000, List.of(PREFIX, INT_2), FIND_FORM));
        for (int visits : visitsPerOwner) {
            events.add(s.event(requestId, "GET /owners", Rows.PETS_SQL, 120_000, List.of(INT_1), FIND_FORM));
            for (int i = 0; i < visits; i++) {
                events.add(s.event(requestId, "GET /owners", Rows.VISITS_SQL, 80_000, List.of(INT_1), FIND_FORM));
            }
        }
        events.add(s.event(requestId, "GET /owners", OWNERS_COUNT_SQL, 700_000, List.of(PREFIX), FIND_FORM));
        return batch(events);
    }

    /** Owner page ({@code GET /owners/{ownerId}}): one join, then 6 visits queries (below the threshold). */
    static EventBatch ownerPage(SpikeBatches s, String requestId) {
        List<StatementEvent> events = new ArrayList<>();
        events.add(s.event(requestId, "GET /owners/{ownerId}", OWNER_BY_ID_SQL, 300_000, List.of(INT_1), SHOW_OWNER));
        for (int i = 0; i < 6; i++) {
            events.add(s.event(requestId, "GET /owners/{ownerId}", Rows.VISITS_SQL, 80_000, List.of(INT_1),
                    SHOW_OWNER));
        }
        return batch(events);
    }

    /** Pets loaded one by one with {@code findById} in a loop, after a statement that does not read their ids. */
    static EventBatch petsById(SpikeBatches s, String requestId, int pets) {
        List<StatementEvent> events = new ArrayList<>();
        events.add(s.event(requestId, "GET /pets", OWNERS_COUNT_SQL, 700_000, List.of(PREFIX), FIND_FORM));
        for (int i = 0; i < pets; i++) {
            events.add(s.event(requestId, "GET /pets", PET_BY_ID_SQL, 80_000, List.of(INT_1), FIND_FORM));
        }
        return batch(events);
    }

    /** Number of visits of every pet, counted one by one after the query for the pets. */
    static EventBatch visitCounts(SpikeBatches s, String requestId, int pets) {
        List<StatementEvent> events = new ArrayList<>();
        events.add(s.event(requestId, "GET /visits/count", Rows.PETS_SQL, 120_000, List.of(INT_1), FIND_FORM));
        for (int i = 0; i < pets; i++) {
            events.add(s.event(requestId, "GET /visits/count", VISIT_COUNT_SQL, 80_000, List.of(INT_1), FIND_FORM));
        }
        return batch(events);
    }

    /** Statements outside a request (e.g. a scheduled job): 12 visits queries after a pets query. */
    static EventBatch outsideRequest(SpikeBatches s) {
        List<StatementEvent> events = new ArrayList<>();
        events.add(s.event(null, null, Rows.PETS_SQL, 120_000, List.of(INT_1), null));
        for (int i = 0; i < 12; i++) {
            events.add(s.event(null, null, Rows.VISITS_SQL, 80_000, List.of(INT_1), null));
        }
        return batch(events);
    }

    /** The same statements sent by background work instead of the request. */
    static EventBatch sentBy(String endpoint, EventBatch batch) {
        return batch(batch.statements().stream().map(e -> new StatementEvent(e.requestId(), endpoint,
                e.startedAtEpochMillis(), e.durationNanos(), e.sql(), e.params(), e.location(), e.batchSize(),
                e.success())).toList());
    }

    /** The same statements, each in a transaction of its own, as with {@code REQUIRES_NEW} in a loop (ADR 0105). */
    static EventBatch inOwnTransactions(EventBatch b) {
        List<StatementEvent> events = new ArrayList<>();
        for (StatementEvent e : b.statements()) {
            events.add(e.withTransaction(events.size() + 1));
        }
        return batch(events);
    }

    /** The same statements sent by another application. */
    static EventBatch ofService(String appName, EventBatch b) {
        return new EventBatch(b.protocolVersion(), appName, b.collectorVersion(), b.sentAtEpochMillis(),
                b.droppedEvents(), b.statements());
    }

    static SpikeBatches start() {
        return new SpikeBatches();
    }

    /** Statements starting at the given time instead of the spike's (for the analysis window, ADR 0036). */
    static SpikeBatches startingAt(long epochMillis) {
        SpikeBatches s = new SpikeBatches();
        s.clock = epochMillis;
        return s;
    }

    private StatementEvent event(String requestId, String endpoint, String sql, long nanos, List<ParamShape> params,
                                 CodeLocation location) {
        return new StatementEvent(requestId, endpoint, clock++, nanos, sql, params, location, 1, true);
    }

    private static EventBatch batch(List<StatementEvent> events) {
        return new EventBatch(Protocol.VERSION, "petclinic", "0.1.0", 1793568000000L, 0, events);
    }
}
