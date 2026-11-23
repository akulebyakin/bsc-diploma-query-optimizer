package io.github.akulebyakin.qopt.platform.testsupport;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;

import io.github.akulebyakin.qopt.platform.ingest.TestBatches;
import io.github.akulebyakin.qopt.protocol.CodeLocation;
import io.github.akulebyakin.qopt.protocol.LengthBucket;
import io.github.akulebyakin.qopt.protocol.ParamShape;
import io.github.akulebyakin.qopt.protocol.StatementEvent;

import org.junit.jupiter.api.Test;

/**
 * NFR4 at platform level: the scanner finds a marker that is present (positive control) and finds none after a
 * normal ingest.
 * <p>
 * Limitation: the negative check cannot fail as long as the platform stores what it receives, because the batch
 * built here carries only parameter shapes; it guards against the platform itself adding values (e.g. the plain
 * token). The real NFR4 test is the end-to-end one, where a target application binds the marker values through the
 * starter and the metadata database is scanned afterwards.
 * <p>
 * The scanner connects as the owner {@code app_admin}, which sees every table; the application account cannot read
 * all of them (for example Flyway's history).
 */
class MetadataDbScannerIT extends AbstractPostgresIT {

    /** Bind values a target application would have used for the statements in the batch. */
    private static final List<String> RAW_VALUES = List.of("Franklin-qopt-7c1e", "qopt-marker-4711", "6085551023");

    @Test
    void scansTextVarcharAndJsonbColumnsOfAllTables() {
        List<MetadataDbScanner.Column> columns = new MetadataDbScanner(adminJdbc).scannedColumns();
        assertThat(columns).extracting(c -> c.table() + "." + c.column()).contains(
                "project.name", "ingest_batch.app_name", "statement_event.normalized_sql",
                "statement_event.params", "statement_event.endpoint", "statement_event.location_class",
                "flyway_schema_history.script");
        assertThat(columns).extracting(MetadataDbScanner.Column::dataType)
                .contains("text", "character varying", "jsonb");
    }

    @Test
    void positiveControlMarkerInsertedDirectlyIsFound() throws Exception {
        String token = registerProject("petclinic");
        ingest(token, TestBatches.twoStatements()).andExpect(status().isAccepted());
        long projectId = jdbc.queryForObject("SELECT id FROM project", Long.class);
        long batchId = jdbc.queryForObject("SELECT id FROM ingest_batch", Long.class);

        // as if a broken collector had sent a raw value inline and inside the parameter list
        jdbc.update("""
                INSERT INTO statement_event (project_id, batch_id, started_at, duration_ns, normalized_sql, params,
                                             batch_size, success)
                VALUES (?, ?, now(), 1, ?, ?::jsonb, 1, true)""",
                projectId, batchId, "select * from owners where last_name = 'Franklin-qopt-7c1e'",
                "[{\"index\": 1, \"value\": \"qopt-marker-4711\"}]");
        jdbc.update("""
                INSERT INTO statement_event (project_id, batch_id, endpoint, started_at, duration_ns, normalized_sql,
                                             params, batch_size, success)
                VALUES (?, ?, ?, now(), 1, 'select 1', '[]'::jsonb, 1, true)""",
                projectId, batchId, "GET /owners/6085551023");

        List<MetadataDbScanner.Hit> hits = new MetadataDbScanner(adminJdbc).scan(RAW_VALUES);
        assertThat(hits).extracting(h -> h.column().table() + "." + h.column().column() + "=" + h.marker())
                .containsExactlyInAnyOrder(
                        "statement_event.normalized_sql=Franklin-qopt-7c1e",
                        "statement_event.params=qopt-marker-4711",
                        "statement_event.endpoint=6085551023");
    }

    @Test
    void positiveControlJsonAndTextArrayColumnsAreScanned() {
        adminJdbc.execute("CREATE TABLE it_scan_probe (j json, a text[], v varchar(20)[])");
        try {
            jdbc.update("INSERT INTO it_scan_probe VALUES (?::json, ?::text[], ?::varchar[])",
                    "{\"v\": \"Franklin-qopt-7c1e\"}", "{a,qopt-marker-4711}", "{6085551023}");
            List<MetadataDbScanner.Hit> hits = new MetadataDbScanner(adminJdbc).scan(RAW_VALUES);
            assertThat(hits).extracting(h -> h.column().table() + "." + h.column().column() + "=" + h.marker())
                    .containsExactlyInAnyOrder(
                            "it_scan_probe.j=Franklin-qopt-7c1e",
                            "it_scan_probe.a=qopt-marker-4711",
                            "it_scan_probe.v=6085551023");
        } finally {
            adminJdbc.execute("DROP TABLE it_scan_probe");
        }
    }

    @Test
    void normalIngestLeavesNoRawValueAndNoPlainToken() throws Exception {
        String token = registerProject("petclinic");
        // statements for findOwners(lastName = "Franklin-qopt-7c1e"), a visit with id 4711 and a phone lookup;
        // the collector sends only shapes of these values
        StatementEvent byPhone = new StatementEvent("req-2", "GET /owners/{ownerId}", 1793567999200L, 51_000L,
                "select o1_0.id from owners o1_0 where o1_0.telephone=?",
                List.of(new ParamShape(1, "VARCHAR", false, LengthBucket.UP_TO_32, false, false)),
                new CodeLocation("org.springframework.samples.petclinic.owner.OwnerController", "showOwner", 160),
                1, true);
        ingest(token, TestBatches.batch(List.of(
                TestBatches.ownersStatement("req-1"), TestBatches.visitsStatement("req-1"), byPhone)))
                .andExpect(status().isAccepted());
        ingest(token, TestBatches.README_EXAMPLE).andExpect(status().isAccepted());
        assertThat(count("statement_event")).isEqualTo(4);

        List<String> markers = new java.util.ArrayList<>(RAW_VALUES);
        markers.add(token);
        assertThat(new MetadataDbScanner(adminJdbc).scan(markers)).isEmpty();
    }
}
