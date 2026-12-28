package io.github.akulebyakin.qopt.replay;

import io.github.akulebyakin.qopt.protocol.LengthBucket;
import io.github.akulebyakin.qopt.protocol.ParamShape;
import io.github.akulebyakin.qopt.replay.measure.MeasurementConfig;
import io.github.akulebyakin.qopt.replay.measure.MeasurementRunner;
import io.github.akulebyakin.qopt.replay.measure.QueryTime;
import io.github.akulebyakin.qopt.replay.measure.RunRecord;
import io.github.akulebyakin.qopt.replay.measure.Variant;
import io.github.akulebyakin.qopt.replay.params.SynthesisConfig;
import io.github.akulebyakin.qopt.replay.snapshot.AnalysisDatabase;
import io.github.akulebyakin.qopt.replay.snapshot.ContainerSettings;
import io.github.akulebyakin.qopt.replay.snapshot.SnapshotDatabase;
import io.github.akulebyakin.qopt.replay.snapshot.SnapshotEvidence;
import io.github.akulebyakin.qopt.replay.workload.JdbcRunExecutor;
import io.github.akulebyakin.qopt.replay.workload.NPlusOneWorkload;
import io.github.akulebyakin.qopt.replay.workload.Workload;
import io.github.akulebyakin.qopt.replay.workload.WorkloadStats;
import io.github.akulebyakin.qopt.verdict.VerdictConfig;
import io.github.akulebyakin.qopt.verdict.VerdictResult;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.testcontainers.DockerClientFactory;
import org.testcontainers.containers.Container;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;
import org.testcontainers.utility.MountableFile;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Duration;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.withinPercentage;

/**
 * End-to-end replay on Docker. A PetClinic-shaped database is generated in a throwaway container and dumped with
 * {@code pg_dump -Fc}; every test then works from that file only, in its own snapshot container.
 */
class ReplayIT {

    // statements as Hibernate 6 emits them for PetClinic (bench/petclinic/README.md), after collector masking
    private static final String OWNER_SEARCH = "select o1_0.id,o1_0.address,o1_0.city,o1_0.first_name,o1_0.last_name,"
            + "o1_0.telephone from owners o1_0 where o1_0.last_name like ? escape ? offset ? rows fetch first ? rows only";
    private static final String OWNER_COUNT = "select count(o1_0.id) from owners o1_0 where o1_0.last_name like ? escape ?";
    private static final String PETS_OF_OWNER = "select p1_0.id,p1_0.birth_date,p1_0.name,p1_0.type_id "
            + "from pets p1_0 where p1_0.owner_id=?";
    private static final String VISITS_OF_PET = "select v1_0.pet_id,v1_0.id,v1_0.visit_date,v1_0.description "
            + "from visits v1_0 where v1_0.pet_id=? order by v1_0.visit_date";
    private static final String PATTERN_INDEX = "create index owners_last_name_pattern on owners (last_name text_pattern_ops)";

    @TempDir
    static Path dir;
    static Path dump;

    @BeforeAll
    static void createSnapshotFile() throws Exception {
        try (PostgreSQLContainer source = new PostgreSQLContainer(
                DockerImageName.parse(ContainerSettings.DEFAULT_IMAGE).asCompatibleSubstituteFor("postgres"))
                .withDatabaseName("petclinic")) {
            source.start();
            source.copyFileToContainer(MountableFile.forClasspathResource("petclinic-shaped.sql"), "/tmp/petclinic.sql");
            exec(source, "psql", "-U", source.getUsername(), "-d", "petclinic", "-v", "ON_ERROR_STOP=1", "-q",
                    "-f", "/tmp/petclinic.sql");
            exec(source, "pg_dump", "-U", source.getUsername(), "-Fc", "-f", "/tmp/petclinic.dump", "petclinic");
            dump = dir.resolve("petclinic.dump");
            source.copyFileFromContainer("/tmp/petclinic.dump", dump.toString());
        }
    }

    /** DEF-36 (#375): a copy of PostgreSQL 17 is replayed on 17, and a configured other version is noted. */
    @Test
    void aCopyIsReplayedOnItsOwnMajorVersion() throws Exception {
        Path dump17 = dir.resolve("seventeen.dump");
        String image17 = ContainerSettings.IMAGES.get(17);
        try (PostgreSQLContainer source = new PostgreSQLContainer(
                DockerImageName.parse(image17).asCompatibleSubstituteFor("postgres"))) {
            source.start();
            exec(source, "psql", "-U", source.getUsername(), "-d", source.getDatabaseName(), "-c",
                    "create table t (id int primary key)");
            exec(source, "pg_dump", "-U", source.getUsername(), "-Fc", "-f", "/tmp/t.dump", source.getDatabaseName());
            source.copyFileFromContainer("/tmp/t.dump", dump17.toString());
        }
        try (SnapshotDatabase snapshot = SnapshotDatabase.start(dump17, ContainerSettings.defaults())) {
            assertThat(snapshot.evidence().imageReference()).isEqualTo(image17);
            assertThat(snapshot.evidence().serverVersion()).startsWith("PostgreSQL 17.");
            assertThat(snapshot.evidence().notes()).noneMatch(n -> n.contains("comes from PostgreSQL"));
        }
        ContainerSettings d = ContainerSettings.defaults();
        try (SnapshotDatabase snapshot = SnapshotDatabase.start(dump17, new ContainerSettings(
                ContainerSettings.DEFAULT_IMAGE, d.cpus(), d.memoryBytes(), d.shmBytes(), d.sharedBuffers(),
                d.restoreTimeout()))) {
            assertThat(snapshot.evidence().notes()).anyMatch(n -> n.contains("comes from PostgreSQL 17.")
                    && n.contains("tested on 18."));
        }
    }

    @Test
    void indexVariantPrefixLikeWithTextPatternOps() throws Exception {
        List<ParamShape> likeShapes = List.of(
                new ParamShape(1, "VARCHAR", false, LengthBucket.UP_TO_8, false, true),
                new ParamShape(2, "INTEGER", false, LengthBucket.NOT_APPLICABLE, false, false),
                new ParamShape(3, "INTEGER", false, LengthBucket.NOT_APPLICABLE, false, false));
        IndexChange change = new IndexChange(PATTERN_INDEX, List.of(
                new FocusedStatement(OWNER_SEARCH, likeShapes, Map.of(2, 0, 3, 5)),
                new FocusedStatement(OWNER_COUNT, likeShapes.subList(0, 1))));

        try (SnapshotDatabase snapshot = SnapshotDatabase.start(dump, ContainerSettings.defaults())) {
            VerificationResult r = new Verifier(snapshot, MeasurementConfig.defaults(), SynthesisConfig.defaults(),
                    VerdictConfig.defaults()).verifyIndex(change);
            print("index", r);

            VerdictResult v = r.verdict();
            assertThat(v.ratio()).isLessThan(1.0);
            assertThat(r.evidence().emptyQueryNanos()).isPositive();
            assertThat(r.measured(Variant.BEFORE)).hasSize(10);
            assertThat(r.measured(Variant.AFTER)).hasSize(10);
            assertThat(r.runs().stream().filter(RunRecord::warmup)).hasSize(6);
            int perExecution = 2 * SynthesisConfig.defaults().parameterSets();
            assertThat(r.statementCounts(Variant.BEFORE)).containsOnly(perExecution * r.evidence().repetitions());
            assertThat(r.statementCounts(Variant.AFTER)).containsOnly(perExecution * r.evidence().repetitions());
            assertThat(r.evidence().beforeWorkload().rows()).isEqualTo(r.evidence().afterWorkload().rows()).isPositive();

            Evidence e = r.evidence();
            SnapshotEvidence s = e.snapshot();
            assertThat(s.snapshotSha256()).hasSize(64);
            assertThat(s.nanoCpusApplied()).isEqualTo(2_000_000_000L);
            assertThat(s.memoryApplied()).isEqualTo(2048L * 1024 * 1024);
            assertThat(s.repoDigests()).anyMatch(d -> d.endsWith("41fc5342eefba6cc2ccda736aaf034bbbb7c3df0fdb81516eba1ba33f360162c"));
            assertThat(s.serverVersion()).startsWith("PostgreSQL 18.0");
            assertThat(s.settings()).containsEntry("jit", "off").containsEntry("autovacuum", "off")
                    .containsEntry("shared_buffers", "65536 (8kB)").containsEntry("fsync", "off")
                    .containsEntry("plan_cache_mode", "auto").containsEntry("datcollate", "en_US.utf8");
            assertThat(s.cgroupCpuMax()).isEqualTo("200000 100000");
            assertThat(s.cgroupMemoryMax()).isEqualTo(Long.toString(2048L * 1024 * 1024));
            assertThat(s.snapshotSha256()).isEqualTo(sha256(dump));
            assertThat(s.dumpedFrom()).startsWith("18.0");
            assertThat(s.dumpedBy()).startsWith("18.0");
            assertThat(s.prepareThreshold()).isEqualTo(5);
            assertThat(s.jdbcDriverVersion()).startsWith("42.7");
            // the evidence records the JVM that ran the replay, whichever it is (the library supports 17 and newer)
            assertThat(s.javaVersion())
                    .isEqualTo(System.getProperty("java.vm.vendor") + " " + System.getProperty("java.runtime.version"))
                    .contains(" " + Runtime.version().feature());
            assertThat(e.statements().get(0).fixedValues()).containsExactlyInAnyOrderEntriesOf(Map.of(2, "0", 3, "5"));
            assertThat(e.beforePlans()).hasSize(2).allSatisfy(p -> assertThat(p.json()).contains("\"Plan\""));
            assertThat(e.beforePlans().get(1).json()).contains("Seq Scan").doesNotContain("owners_last_name_pattern");
            assertThat(e.afterPlans().get(1).json()).contains("owners_last_name_pattern");
            // ADR 0044: recorded after the measured runs with ANALYZE and BUFFERS
            assertThat(e.afterPlans().get(1).json()).contains("\"Actual Total Time\"").contains("\"Shared Hit Blocks\"");
            assertThat(e.order()).isEqualTo(io.github.akulebyakin.qopt.replay.measure.RunOrder.interleaved(10, e.measurement().orderSeed()));
            assertThat(e.statements()).hasSize(2);
            assertThat(e.statements().get(0).notes()).anyMatch(n -> n.contains("ESCAPE"));
            assertThat(e.statements().get(0).bindings()).anyMatch(b -> b.contains("owners.last_name"));

            // the change lives only in the after-variant
            try (Connection before = snapshot.connect(e.beforeDatabase()); Connection after = snapshot.connect(e.afterDatabase())) {
                assertThat(indexExists(before)).isFalse();
                assertThat(indexExists(after)).isTrue();
            }

            AnalysisDatabase analysis = snapshot.analysisDatabase();
            try (Connection c = analysis.dataSource().getConnection(); Statement st = c.createStatement()) {
                try (ResultSet rs = st.executeQuery("explain (format json) select * from owners where last_name like 'Abc%'")) {
                    assertThat(planText(rs)).contains("Seq Scan");
                }
                // read-only mode: even a temporary table is refused (25006 read_only_sql_transaction)
                try (ResultSet rs = st.executeQuery("show default_transaction_read_only")) {
                    rs.next();
                    assertThat(rs.getString(1)).isEqualTo("on");
                }
                assertThatThrownBy(() -> st.execute("create temp table t (id int)"))
                        .isInstanceOfSatisfying(SQLException.class, x -> assertThat(x.getSQLState()).isEqualTo("25006"));
                // read-only by privileges: with read-only mode switched off, writes still fail (42501)
                st.execute("set default_transaction_read_only = off");
                assertThatThrownBy(() -> st.execute("delete from visits"))
                        .isInstanceOfSatisfying(SQLException.class, x -> assertThat(x.getSQLState()).isEqualTo("42501"));
                assertThatThrownBy(() -> st.execute("create table x (id int)"))
                        .isInstanceOfSatisfying(SQLException.class, x -> assertThat(x.getSQLState()).isEqualTo("42501"));
                // the reader reaches neither the template nor the variants, and its open session does not block cloning
                for (String db : List.of(SnapshotDatabase.TEMPLATE, e.beforeDatabase())) {
                    assertThatThrownBy(() -> DriverManager.getConnection(snapshot.jdbcUrl(db), analysis.user(), analysis.password()).close())
                            .isInstanceOf(SQLException.class);
                }
                snapshot.createVariant("while_reader_connected");
            }
        }
    }

    /**
     * Defect E2E-2 of the PetClinic end-to-end test: statements with {@code offset ? rows fetch first ? rows only} and
     * with {@code col = any (?)} are replayed without values from the caller. Pagination takes the configured offset
     * and row limit, the array is sampled from its column (here a text column and a serial key) and bound as a SQL
     * array; the same values run on both variants.
     */
    @Test
    void indexVariantWithPaginationAndAnyArrayNeedsNoValuesFromTheCaller() throws Exception {
        ParamShape array = new ParamShape(1, "ARRAY", false, LengthBucket.NOT_APPLICABLE, false, false);
        IndexChange change = new IndexChange("create index owners_city on owners (city)", List.of(
                new FocusedStatement(OWNER_SEARCH, List.of(
                        new ParamShape(1, "VARCHAR", false, LengthBucket.UP_TO_8, false, true),
                        new ParamShape(2, "INTEGER", false, LengthBucket.NOT_APPLICABLE, false, false),
                        new ParamShape(3, "INTEGER", false, LengthBucket.NOT_APPLICABLE, false, false))),
                new FocusedStatement("select o1_0.id,o1_0.city from owners o1_0 where o1_0.city = any (?)",
                        List.of(array)),
                new FocusedStatement("select o1_0.id,o1_0.city from owners o1_0 where o1_0.id = any (?)"
                        + " fetch first ? rows only", List.of(array,
                        new ParamShape(2, "INTEGER", false, LengthBucket.NOT_APPLICABLE, false, false)))));

        try (SnapshotDatabase snapshot = SnapshotDatabase.start(dump, ContainerSettings.defaults())) {
            VerificationResult r = new Verifier(snapshot, MeasurementConfig.defaults(),
                    SynthesisConfig.defaults().withParameterSets(3), VerdictConfig.defaults()).verifyIndex(change);
            print("index pagination and any", r);

            Evidence e = r.evidence();
            assertThat(e.statements()).hasSize(3).allSatisfy(s -> assertThat(s.fixedValues()).isEmpty());
            assertThat(e.statements().get(0).bindings()).contains(
                    "$2: OFFSET: fixed 0 (rowOffset of the synthesis settings; the collector records no values)",
                    "$3: FETCH FIRST: fixed 20 (rowLimit of the synthesis settings; the collector records no values)");
            assertThat(e.statements().get(1).bindings()).containsExactly(
                    "$1: owners.city ANY: array of 16 sampled values (arrayElements of the synthesis settings)");
            assertThat(e.statements().get(2).bindings()).hasSize(2);
            assertThat(r.measured(Variant.BEFORE)).hasSize(10);
            assertThat(r.measured(Variant.AFTER)).hasSize(10);
            assertThat(e.beforeWorkload().rows()).isEqualTo(e.afterWorkload().rows()).isPositive();
            assertThat(e.afterPlans().get(1).json()).contains("owners_city");
        }
    }

    @Test
    void nPlusOneVariantReadsTheSameIdsWithFewerStatements() throws Exception {
        NPlusOneChange change = NPlusOneChange.batchFetch(
                new FocusedStatement(PETS_OF_OWNER,
                        List.of(new ParamShape(1, "INTEGER", false, LengthBucket.NOT_APPLICABLE, false, false))),
                "id", VISITS_OF_PET);
        MeasurementConfig config = MeasurementConfig.defaults().withLatencyPerStatement(Duration.ofNanos(200_000));
        SynthesisConfig synthesis = SynthesisConfig.defaults().withParameterSets(1);

        try (SnapshotDatabase snapshot = SnapshotDatabase.start(dump, ContainerSettings.defaults())) {
            VerificationResult r = new Verifier(snapshot, config, synthesis, VerdictConfig.defaults()).verifyNPlusOne(change);
            print("n+1", r);

            WorkloadStats before = r.evidence().beforeWorkload();
            WorkloadStats after = r.evidence().afterWorkload();
            assertThat(before.childStatements()).isGreaterThan(1);
            assertThat(after.childStatements()).isEqualTo(1);
            assertThat(before.keysDigest()).isEqualTo(after.keysDigest());
            assertThat(before.rows()).isEqualTo(after.rows());
            int reps = r.evidence().repetitions();
            assertThat(r.statementCounts(Variant.BEFORE)).containsOnly(reps * (1 + before.childStatements()));
            assertThat(r.statementCounts(Variant.AFTER)).containsOnly(reps * 2);
            for (RunRecord run : r.runs()) {
                assertThat(run.sample().injectedLatencyNanos()).isEqualTo(run.sample().statements() * 200_000L);
                assertThat(run.sample().waitedLatencyNanos()).isGreaterThanOrEqualTo(run.sample().injectedLatencyNanos());
                assertThat(run.sample().wallNanos()).isGreaterThan(run.sample().waitedLatencyNanos());
            }
            assertThat(r.evidence().measurement().latencyPerStatementNanos()).isEqualTo(200_000L);
            assertThat(r.evidence().afterPlans()).extracting(Workload.Plan::label).containsExactly("parent", "batch");
            assertThat(r.evidence().afterPlans().get(1).sql()).contains("= any (?)");
            assertThat(r.evidence().beforePlans()).extracting(Workload.Plan::label).containsExactly("parent", "child");
            // ADR 0108: the same statements per query, and times that add up to nearly the whole run
            assertThat(r.evidence().beforeQueries()).extracting(QueryTime::label).containsExactly("parent", "child");
            assertThat(r.evidence().beforeQueries()).extracting(QueryTime::statements)
                    .containsExactly(1L, (long) before.childStatements());
            assertThat(r.evidence().afterQueries()).extracting(QueryTime::label).containsExactly("parent", "batch");
            for (Variant v : Variant.values()) {
                for (RunRecord run : r.measured(v)) {
                    assertThat(run.sample().queries().stream().mapToLong(QueryTime::nanos).sum())
                            .isCloseTo(run.sample().wallNanos(), withinPercentage(5));
                }
            }

            // the IN (...) form reads the same ids with the same statement counts
            VerificationResult in = new Verifier(snapshot, config, synthesis, VerdictConfig.defaults())
                    .verifyNPlusOne(NPlusOneChange.batchFetch(change.parent(), "id", VISITS_OF_PET, NPlusOneWorkload.BatchForm.IN_LIST));
            print("n+1 in-list", in);
            assertThat(in.evidence().afterWorkload().keysDigest()).isEqualTo(after.keysDigest());
            assertThat(in.evidence().afterWorkload().rows()).isEqualTo(after.rows());
            assertThat(in.evidence().afterWorkload().childStatements()).isEqualTo(1);
        }
    }

    @Test
    void nPlusOneParentKeyFromTheForeignKeyWhenLabelsRepeatAndBatchesOfTheGivenSize() throws Exception {
        // the statement PetClinic's Hibernate sends for the pets of an owner: two columns are labelled "id"
        String petsWithTypes = "select p1_0.owner_id,p1_0.id,p1_0.birth_date,p1_0.name,t1_0.id,t1_0.name"
                + " from pets p1_0 left join types t1_0 on t1_0.id=p1_0.type_id where p1_0.owner_id=? order by p1_0.name";
        FocusedStatement parent = new FocusedStatement(petsWithTypes,
                List.of(new ParamShape(1, "INTEGER", false, LengthBucket.NOT_APPLICABLE, false, false)));
        NPlusOneChange change = NPlusOneChange.batchFetch(parent,
                NPlusOneChange.ParentKey.foreignKey("visits", "pet_id", "pets"), VISITS_OF_PET,
                NPlusOneWorkload.BatchForm.ANY_ARRAY, 2);
        MeasurementConfig config = MeasurementConfig.defaults();
        SynthesisConfig synthesis = SynthesisConfig.defaults().withParameterSets(4);

        try (SnapshotDatabase snapshot = SnapshotDatabase.start(dump, ContainerSettings.defaults())) {
            VerificationResult r = new Verifier(snapshot, config, synthesis, VerdictConfig.defaults()).verifyNPlusOne(change);
            print("n+1 foreign key", r);

            WorkloadStats before = r.evidence().beforeWorkload();
            WorkloadStats after = r.evidence().afterWorkload();
            assertThat(r.evidence().notes()).contains(
                    "child id read from parent column pets.id (foreign key visits.pet_id in the copy)");
            // the pet ids, not the type ids: both variants read the same ids and rows, and the visits are found
            assertThat(before.keysDigest()).isEqualTo(after.keysDigest());
            assertThat(before.rows()).isEqualTo(after.rows());
            assertThat(before.childStatements()).isGreaterThan(after.childStatements());
            // at most two ids per batch statement: at least half as many batches as child statements before
            assertThat(after.childStatements() * 2).isGreaterThanOrEqualTo(before.childStatements());
            assertThat(r.evidence().change()).contains("ANY_ARRAY, at most 2 ids per statement");

            // a table without a foreign key or primary key leaves the id column unknown: refused before measuring
            NPlusOneChange unknown = NPlusOneChange.batchFetch(parent,
                    NPlusOneChange.ParentKey.foreignKey("visits", "description", null), VISITS_OF_PET,
                    NPlusOneWorkload.BatchForm.ANY_ARRAY, 0);
            assertThatThrownBy(() -> new Verifier(snapshot, config, synthesis, VerdictConfig.defaults())
                    .verifyNPlusOne(unknown)).isInstanceOf(ReplayRefusedException.class)
                    .hasMessageContaining("no foreign key on visits.description");
        }
    }

    @Test
    void toOneLoadsReadTheIdsFromTheForeignKeyOfTheParentTable() throws Exception {
        // visits -> pets.id: the ids are visits.pet_id, not the primary key of visits (ADR 0071)
        FocusedStatement parent = new FocusedStatement(
                "select v.id, v.pet_id, v.visit_date from visits v order by v.id desc limit 20", List.of());
        String pet = "select p.id, p.name from pets p where p.id = ?";
        NPlusOneChange change = NPlusOneChange.batchFetch(parent,
                NPlusOneChange.ParentKey.foreignKey("pets", "id", "visits"), pet,
                NPlusOneWorkload.BatchForm.ANY_ARRAY, 0);
        try (SnapshotDatabase snapshot = SnapshotDatabase.start(dump, ContainerSettings.defaults())) {
            Verifier verifier = new Verifier(snapshot, MeasurementConfig.defaults(),
                    SynthesisConfig.defaults().withParameterSets(4), VerdictConfig.defaults());
            VerificationResult r = verifier.verifyNPlusOne(change);

            assertThat(r.evidence().notes()).contains("child id read from parent column visits.pet_id"
                    + " (foreign key visits.pet_id to pets.id in the copy)");
            WorkloadStats before = r.evidence().beforeWorkload();
            // every id is the pet of a visit, so every child statement finds its row
            assertThat(before.rows()).isEqualTo(4 * 20L + before.childStatements());

            NPlusOneChange unrelated = NPlusOneChange.batchFetch(new FocusedStatement(
                    "select o.id from owners o order by o.id limit 20", List.of()),
                    NPlusOneChange.ParentKey.foreignKey("pets", "id", "owners"), pet,
                    NPlusOneWorkload.BatchForm.ANY_ARRAY, 0);
            assertThatThrownBy(() -> verifier.verifyNPlusOne(unrelated)).isInstanceOf(ReplayRefusedException.class)
                    .hasMessageContaining("no single foreign key from owners to pets.id");
        }
    }

    @Test
    void repeatedCountsAreComparedWithOneGroupedQuery() throws Exception {
        FocusedStatement parent = new FocusedStatement("select o.id from owners o order by o.id limit 20", List.of());
        NPlusOneChange change = new NPlusOneChange(parent, NPlusOneChange.ParentKey.foreignKey("pets", "owner_id",
                "owners"), "select count(*) from pets p where p.owner_id = ?",
                "select p.owner_id, count(*) from pets p where p.owner_id = any (?) group by p.owner_id",
                NPlusOneWorkload.BatchForm.ANY_ARRAY, 0);
        try (SnapshotDatabase snapshot = SnapshotDatabase.start(dump, ContainerSettings.defaults())) {
            VerificationResult r = new Verifier(snapshot, MeasurementConfig.defaults(),
                    SynthesisConfig.defaults().withParameterSets(4), VerdictConfig.defaults()).verifyNPlusOne(change);

            WorkloadStats before = r.evidence().beforeWorkload();
            WorkloadStats after = r.evidence().afterWorkload();
            assertThat(before.childStatements()).isEqualTo(4 * 20);
            assertThat(after.childStatements()).isEqualTo(4);
            assertThat(before.keysDigest()).isEqualTo(after.keysDigest());
            assertThat(after.rows()).isLessThanOrEqualTo(before.rows());
            assertThat(r.evidence().notes()).anyMatch(n -> n.contains("no group"));
        }
    }

    @Test
    void writesOneByOneAndAsABatchAreRolledBackAndCompared() throws Exception {
        // ADR 0066, method W: 20 copies of existing visits, one statement each vs one batch; the copy keeps its rows
        String insert = "insert into visits (description,pet_id,visit_date) values (?,?,?)";
        MeasurementConfig config = MeasurementConfig.defaults().withLatencyPerStatement(Duration.ofNanos(200_000));
        try (SnapshotDatabase snapshot = SnapshotDatabase.start(dump, ContainerSettings.defaults())) {
            long visits;
            snapshot.createVariant("w_reference");
            try (Connection c = snapshot.connect("w_reference"); Statement st = c.createStatement();
                 ResultSet rs = st.executeQuery("select count(*) from visits")) {
                rs.next();
                visits = rs.getLong(1);
            }
            VerificationResult r = new Verifier(snapshot, config, SynthesisConfig.defaults(), VerdictConfig.defaults())
                    .verifyBatchWrite(new BatchWriteChange(insert, 20));
            print("batch write", r);

            assertThat(r.kind()).isEqualTo(VerificationResult.Kind.BATCH_WRITE);
            assertThat(r.evidence().beforeWorkload().statements()).isEqualTo(20);
            assertThat(r.evidence().afterWorkload().statements()).isEqualTo(1);
            assertThat(r.evidence().beforeWorkload().rows()).isEqualTo(20).isEqualTo(r.evidence().afterWorkload().rows());
            assertThat(r.evidence().change()).contains("one JDBC batch of 20 rows");
            try (Connection c = snapshot.connect(r.evidence().beforeDatabase()); Statement st = c.createStatement();
                 ResultSet rs = st.executeQuery("select count(*) from visits")) {
                rs.next();
                assertThat(rs.getLong(1)).as("every run was rolled back").isEqualTo(visits);
            }

            // an id that the application takes from a sequence is one of the written columns
            VerificationResult withIds = new Verifier(snapshot, config, SynthesisConfig.defaults(),
                    VerdictConfig.defaults()).verifyBatchWrite(new BatchWriteChange(
                            "insert into visits (description,pet_id,visit_date,id) values (?,?,?,?)", 20));
            assertThat(withIds.evidence().afterWorkload().rows()).isEqualTo(20);
            assertThat(withIds.evidence().notes()).contains("new values for the unique column id");

            assertThatThrownBy(() -> new Verifier(snapshot, config, SynthesisConfig.defaults(), VerdictConfig.defaults())
                    .verifyBatchWrite(new BatchWriteChange("update visits set description = ? where id = ?", 5)))
                    .isInstanceOf(ReplayRefusedException.class).hasMessageContaining("not a single-row INSERT");
        }
    }

    @Test
    void runsCannotWriteAndChangesDieWithTheContainer() throws Exception {
        String containerId;
        try (SnapshotDatabase snapshot = SnapshotDatabase.start(dump, ContainerSettings.defaults())) {
            containerId = snapshot.containerId();
            snapshot.createVariant("iso");
            try (Connection check = snapshot.connect("iso"); Connection runner = snapshot.connect("iso")) {
                String checksum = checksum(check);
                Workload writer = (c, meter) -> {
                    try (Statement st = c.createStatement()) {
                        meter.beforeStatement();
                        st.executeUpdate("insert into visits (pet_id, visit_date, description) values (1, current_date, 'x')");
                        meter.beforeStatement();
                        st.executeUpdate("update visits set description = 'changed' where id % 100 = 0");
                        meter.beforeStatement();
                        st.executeUpdate("delete from visits where id = (select min(id) from visits)");
                    }
                    return new WorkloadStats(3, 0, 0, null);
                };
                // every run is a read-only transaction: a writing statement is refused and nothing changes
                JdbcRunExecutor executor = new JdbcRunExecutor(runner, writer, 0);
                assertThatThrownBy(() -> MeasurementRunner.run(executor, executor,
                        MeasurementConfig.defaults().withMinRun(Duration.ZERO)))
                        .hasStackTraceContaining("read-only transaction");
                assertThat(checksum(check)).isEqualTo(checksum);
            }

            // a committed change in one variant does not reach the template or later variants
            snapshot.createVariant("changed");
            try (Connection c = snapshot.connect("changed"); Statement st = c.createStatement()) {
                st.execute(PATTERN_INDEX);
                st.execute("delete from visits where id % 2 = 0");
            }
            snapshot.createVariant("fresh");
            try (Connection fresh = snapshot.connect("fresh"); Connection iso = snapshot.connect("iso")) {
                assertThat(checksum(fresh)).isEqualTo(checksum(iso));
                assertThat(indexExists(fresh)).isFalse();
            }
        }
        assertThat(DockerClientFactory.instance().client().listContainersCmd().withShowAll(true)
                .withIdFilter(List.of(containerId)).exec()).isEmpty();

        try (SnapshotDatabase again = SnapshotDatabase.start(dump, ContainerSettings.defaults())) {
            assertThat(again.containerId()).isNotEqualTo(containerId);
            again.createVariant("restored");
            try (Connection c = again.connect("restored"); Statement st = c.createStatement();
                 ResultSet rs = st.executeQuery("select count(*) from pg_database where datname in ('iso', 'changed', 'fresh')")) {
                rs.next();
                assertThat(rs.getInt(1)).isZero();
                assertThat(indexExists(c)).isFalse();
            }
        }
    }

    private static String sha256(Path file) throws Exception {
        return java.util.HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256")
                .digest(java.nio.file.Files.readAllBytes(file)));
    }

    private static String checksum(Connection c) throws SQLException {
        try (Statement st = c.createStatement(); ResultSet rs = st.executeQuery(
                "select count(*) || ':' || md5(string_agg(id || '|' || pet_id || '|' || visit_date || '|' || description, ',' order by id)) from visits")) {
            rs.next();
            return rs.getString(1);
        }
    }

    private static boolean indexExists(Connection c) throws SQLException {
        try (Statement st = c.createStatement();
             ResultSet rs = st.executeQuery("select 1 from pg_indexes where indexname = 'owners_last_name_pattern'")) {
            return rs.next();
        }
    }

    private static String planText(ResultSet rs) throws SQLException {
        StringBuilder sb = new StringBuilder();
        while (rs.next()) {
            sb.append(rs.getString(1)).append('\n');
        }
        return sb.toString();
    }

    private static void exec(PostgreSQLContainer c, String... command) throws Exception {
        Container.ExecResult r = c.execInContainer(command);
        assertThat(r.getExitCode()).as(r.getStderr()).isZero();
    }

    private static void print(String label, VerificationResult r) {
        VerdictResult v = r.verdict();
        System.out.printf("[%s] verdict=%s ratio=%.4f ci=[%.4f, %.4f] speedup=%.2f baselineCv=%.4f%n", label, v.verdict(),
                v.ratio(), v.ciLower(), v.ciUpper(), v.speedup(), v.baselineCv());
        System.out.printf("[%s] before median=%.3f ms p95=%.3f ms; after median=%.3f ms p95=%.3f ms; repetitions=%d; "
                        + "calibration=%.3f ms%n", label, v.before().median(), v.before().p95(), v.after().median(),
                v.after().p95(), r.evidence().repetitions(), r.evidence().calibrationNanos() / 1e6);
        System.out.printf("[%s] before ms=%s%n[%s] after ms=%s%n", label, Arrays.toString(millis(r, Variant.BEFORE)),
                label, Arrays.toString(millis(r, Variant.AFTER)));
        System.out.printf("[%s] statements before=%s after=%s; workload before=%s after=%s%n", label,
                Arrays.toString(r.statementCounts(Variant.BEFORE)), Arrays.toString(r.statementCounts(Variant.AFTER)),
                r.evidence().beforeWorkload(), r.evidence().afterWorkload());
        System.out.printf("[%s] latency configured=%d ns effective per statement (mean over measured runs)=%.0f ns%n", label,
                r.evidence().measurement().latencyPerStatementNanos(),
                r.measured(Variant.BEFORE).stream().mapToDouble(x -> x.sample().effectiveLatencyPerStatementNanos()).average().orElse(0));
        System.out.printf("[%s] notes=%s%n", label, r.evidence().notes());
        System.out.printf("[%s] snapshot=%s%n", label, r.evidence().snapshot());
    }

    private static String[] millis(VerificationResult r, Variant v) {
        return Arrays.stream(r.wallNanos(v)).mapToObj(n -> String.format("%.2f", n / 1e6)).toArray(String[]::new);
    }
}
