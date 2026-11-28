package io.github.akulebyakin.qopt.migrate;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.akulebyakin.qopt.migrate.testsupport.AbstractMigratedDatabaseIT;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * V19 (defect E2E-1, ADR 0033) on a database at V18 that holds N+1 recommendations written by the worker before the
 * fix, with {@code orm_changes} elements {@code {kind, text}}: they become {@code {type, target, snippet}} rebuilt
 * from the row's columns; rows already in the documented format stay as they are. Needs Docker.
 */
class OrmChangesDataMigrationIT extends AbstractMigratedDatabaseIT {

    private static final String OLD_FORMAT = """
            [{"kind": "BATCH_SIZE", "text": "Annotate the collection of visits rows mapped by foreign key
              visits.pet_id on the entity of table pets with @BatchSize(size = 32)"},
             {"kind": "DEFAULT_BATCH_FETCH_SIZE", "text": "Or set
              spring.jpa.properties.hibernate.default_batch_fetch_size=32 to batch all lazy and eager collection loads"},
             {"kind": "JOIN_FETCH", "text": "Or load the association with JOIN FETCH (or an entity graph) in the query
              run at OwnerController.processFindForm():112, so that visits rows are read with their parent rows"}]
            """.replace("\n", " ");

    @Test
    void elementsWrittenByTheOldWorkerGetTypeTargetAndSnippet() {
        String url = createPlatformDatabase("qopt_v19_from_v18");
        Flyway.configure().dataSource(url, DB_ADMIN_USER, DB_ADMIN_PASSWORD).locations("classpath:db/migration")
                .target("18").load().migrate();
        JdbcTemplate db = adminJdbcFor(url);
        db.update("INSERT INTO project (name, token_sha256, token_hint) VALUES ('petclinic', decode(repeat('ab', 32),"
                + " 'hex'), 'abab')");
        long project = db.queryForObject("SELECT id FROM project", Long.class);
        long fingerprint = db.queryForObject("""
                INSERT INTO query_fingerprint (project_id, fingerprint, fingerprint_sql)
                VALUES (?, repeat('f', 64), 'select * from visits v1_0 where v1_0.pet_id = ?') RETURNING id""",
                Long.class, project);
        long oldFix = nPlusOneFix(db, project, fingerprint, 'a', "pets", 32, OLD_FORMAT);
        long unknownParent = nPlusOneFix(db, project, fingerprint, 'b', null, 16,
                "[{\"kind\": \"JOIN_FETCH\", \"text\": \"Or load ...\"}, {\"kind\": \"OTHER\", \"text\": \"x\"}]");
        String documented = "[{\"type\": \"BATCH_SIZE\", \"target\": \"Pet.visits\", \"snippet\": \"@BatchSize(size = 20)\"}]";
        long current = nPlusOneFix(db, project, fingerprint, 'c', "pets", 20, documented);
        long empty = nPlusOneFix(db, project, fingerprint, 'd', "pets", 20, "[]");

        Flyway.configure().dataSource(url, DB_ADMIN_USER, DB_ADMIN_PASSWORD).locations("classpath:db/migration")
                .load().migrate();

        assertThat(ormChanges(db, oldFix)).isEqualTo("""
                [{"type": "BATCH_SIZE", "target": "pets -> visits.pet_id", "snippet": "@BatchSize(size = 32)"}, \
                {"type": "DEFAULT_BATCH_FETCH_SIZE", "target": "pets -> visits.pet_id", \
                "snippet": "spring.jpa.properties.hibernate.default_batch_fetch_size=32"}, \
                {"type": "JOIN_FETCH", "target": "pets -> visits.pet_id", "snippet": "left join fetch pets.visits"}]""");
        assertThat(ormChanges(db, unknownParent)).isEqualTo("""
                [{"type": "JOIN_FETCH", "target": "? -> visits.pet_id", "snippet": "left join fetch parent.visits"}, \
                {"type": "OTHER", "target": "? -> visits.pet_id", "snippet": null}]""");
        assertThat(ormChanges(db, current)).isEqualTo(documented);
        assertThat(ormChanges(db, empty)).isEqualTo("[]");
        assertThat(db.queryForObject("""
                SELECT count(*) FROM orm_fix_recommendation, jsonb_array_elements(orm_changes) e
                WHERE e ? 'kind' OR e ? 'text'""", Integer.class)).isZero();
    }

    /** A full N+1 problem with its recommendation; association named by table and foreign key like the worker does. */
    private static long nPlusOneFix(JdbcTemplate db, long project, long fingerprint, char key, String parentTable,
                                    int batchSize, String ormChanges) {
        long problem = db.queryForObject("""
                INSERT INTO problem (project_id, problem_key, type, fingerprint_id)
                VALUES (?, repeat(?, 64), 'N_PLUS_ONE', ?) RETURNING id""", Long.class, project, String.valueOf(key),
                fingerprint);
        long recommendation = db.queryForObject("""
                INSERT INTO recommendation (project_id, problem_id, recommendation_key, kind, summary, before_sql)
                VALUES (?, ?, repeat(?, 64), 'N_PLUS_ONE_FIX', 'N+1 on visits',
                        'select * from visits v1_0 where v1_0.pet_id = ?') RETURNING id""",
                Long.class, project, problem, String.valueOf(key));
        db.update("""
                INSERT INTO orm_fix_recommendation (recommendation_id, association, parent_table, child_table,
                    fk_column, batch_size, after_sql_note, orm_changes)
                VALUES (?, ?, ?, 'visits', 'pet_id', ?, 'test', ?::jsonb)""",
                recommendation, (parentTable == null ? "?" : parentTable) + " -> visits.pet_id", parentTable,
                batchSize, ormChanges);
        return recommendation;
    }

    private static String ormChanges(JdbcTemplate db, long recommendation) {
        return db.queryForObject("SELECT orm_changes::text FROM orm_fix_recommendation WHERE recommendation_id = ?",
                String.class, recommendation);
    }
}
