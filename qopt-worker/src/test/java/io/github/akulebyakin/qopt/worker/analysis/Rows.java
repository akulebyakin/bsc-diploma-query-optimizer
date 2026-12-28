package io.github.akulebyakin.qopt.worker.analysis;

import java.util.ArrayList;
import java.util.List;

import io.github.akulebyakin.qopt.commons.workload.StatementFingerprint;

/** Synthetic statement events shaped like the PetClinic spike (bench/petclinic/README.md). */
final class Rows {

    static final String OWNERS_SQL = "select o1_0.id,o1_0.address,o1_0.city,o1_0.first_name,o1_0.last_name,"
            + "o1_0.telephone from owners o1_0 where o1_0.last_name like ? escape ?";
    static final String PETS_SQL = "select p1_0.owner_id,p1_0.id,p1_0.birth_date,p1_0.name,t1_0.id,t1_0.name"
            + " from pets p1_0 left join types t1_0 on t1_0.id=p1_0.type_id where p1_0.owner_id=? order by p1_0.name";
    static final String VISITS_SQL = "select v1_0.pet_id,v1_0.id,v1_0.visit_date,v1_0.description from visits v1_0"
            + " where v1_0.pet_id=? order by v1_0.visit_date";
    static final StatementRow.Location CONTROLLER = new StatementRow.Location(
            "org.springframework.samples.petclinic.owner.OwnerController", "processFindForm", 112);

    private long nextId = 1;
    private final List<StatementRow> rows = new ArrayList<>();

    Rows add(String requestId, String endpoint, String sql, long durationNanos) {
        rows.add(new StatementRow(nextId++, requestId, endpoint, durationNanos, sql, StatementFingerprint.of(sql), CONTROLLER,
                1, 0, null, null, "petclinic", null));
        return this;
    }

    Rows add(String requestId, String sql) {
        return add(requestId, "GET /owners", sql, 100_000);
    }

    /** Owner list page: owners query, then per owner one pets query followed by its visits queries. */
    Rows ownerPage(String requestId, int... visitsPerOwner) {
        add(requestId, OWNERS_SQL);
        for (int visits : visitsPerOwner) {
            add(requestId, PETS_SQL);
            for (int i = 0; i < visits; i++) {
                add(requestId, VISITS_SQL);
            }
        }
        return this;
    }

    List<StatementRow> list() {
        return rows;
    }
}
