package io.github.akulebyakin.qopt.worker.analysis;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.Optional;
import java.util.function.Consumer;

import io.github.akulebyakin.qopt.commons.workload.StatementFingerprint;
import io.github.akulebyakin.qopt.protocol.MappingReport;
import io.github.akulebyakin.qopt.worker.analysis.checks.CheckProperties;
import io.github.akulebyakin.qopt.worker.analysis.AnalysisDatabase.Table;
import io.github.akulebyakin.qopt.worker.analysis.AnalysisRepository.ProblemDraft;
import io.github.akulebyakin.qopt.worker.analysis.JdbcAnalysisDatabase.AnalysisDatabaseException;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/** Failure and skip paths of the analysis with a mocked metadata repository and a stub analysis database. */
class AnalysisServiceTest {

    static final AnalysisProperties CONFIGURED = new AnalysisProperties("jdbc:postgresql://copy/db", "u", "p", 10,
            10_000, Duration.ofSeconds(5), Duration.ofSeconds(60), 1000, Duration.ofHours(24));
    static final String SEQ_SCAN_PLAN = """
            [{"Plan": {"Node Type": "Seq Scan", "Relation Name": "owners", "Schema": "public", "Alias": "o1_0",
                       "Plan Rows": 100, "Filter": "(o1_0.last_name ~~ 'a%'::text)"}}]""";

    AnalysisRepository repository = mock(AnalysisRepository.class);
    ArgumentCaptor<AnalysisRun> run = ArgumentCaptor.forClass(AnalysisRun.class);
    @SuppressWarnings("unchecked")
    ArgumentCaptor<List<ProblemDraft>> drafts = ArgumentCaptor.forClass(List.class);

    @BeforeEach
    @SuppressWarnings("unchecked")
    void spikeData() {
        when(repository.projectExists(1)).thenReturn(true);
        when(repository.counts(eq(1L), any())).thenReturn(new long[] {21, 1});
        when(repository.likeShapes(eq(1L), any(), any())).thenReturn(new IndexAdvisor.LikeShapes(Map.of()));
        when(repository.endpointTotals(eq(1L), any())).thenReturn(Map.of("GET /owners", 2_100_000L));
        List<StatementRow> request = new Rows().ownerPage("r", 3, 3, 3, 3, 2).list();
        when(repository.saveRun(any(), any(), any())).thenAnswer(i -> i.getArgument(0));
        org.mockito.Mockito.doAnswer(i -> {
            ((Consumer<List<StatementRow>>) i.getArgument(2)).accept(request);
            return null;
        }).when(repository).forEachRequest(eq(1L), any(), any());
        when(repository.fingerprintGroups(eq(1L), any())).thenReturn(List.of(new AnalysisRepository.FingerprintGroup(
                StatementFingerprint.of(Rows.OWNERS_SQL), "GET /owners", Rows.OWNERS_SQL, 1, 100_000, Rows.CONTROLLER)));
    }

    /** N+1 and full scan only; the checks of ADR 0050 have their own tests and {@link #checksRunWithoutTheCopy}. */
    AnalysisService service(AnalysisDatabase database, AnalysisProperties properties) {
        return service(database, properties, CheckProperties.disabled());
    }

    AnalysisService service(AnalysisDatabase database, AnalysisProperties properties, CheckProperties checks) {
        return new AnalysisService(repository, database, properties, checks,
                Clock.fixed(Instant.parse("2026-11-01T12:00:00Z"), ZoneOffset.UTC));
    }

    @Test
    void theTraceIsMeasuredAfterTheRunIsStoredAndAFailureKeepsTheRun() {
        // ADR 0065: measures need the stored run's id; they are auxiliary, so a database error is only logged
        AnalysisRun stored = new AnalysisRun(7L, 1, Instant.EPOCH, Instant.EPOCH, 21, 1, 10, 1000, "SKIPPED", null,
                0, 0, 1, 0, 0);
        when(repository.saveRun(any(), any(), any())).thenReturn(stored);
        when(repository.measureTrace(eq(1L), eq(7L), any()))
                .thenThrow(new org.springframework.dao.DataAccessResourceFailureException("down"));
        AnalysisDatabase down = new StubDatabase(null) {
            @Override
            public Session open() {
                throw new AnalysisDatabaseException("cannot connect to the analysis database", null);
            }
        };

        assertThat(service(down, CONFIGURED).analyze(1)).contains(stored);
        verify(repository).measureTrace(eq(1L), eq(7L), any());
    }

    @Test
    void checksRunWithoutTheCopy() {
        // the spike's owner page has 21 statements in one request: the trace checks need no analysis copy
        AnalysisDatabase down = new StubDatabase(null) {
            @Override
            public Session open() {
                throw new AnalysisDatabaseException("cannot connect to the analysis database", null);
            }
        };
        service(down, CONFIGURED, CheckProperties.defaults()).analyze(1);
        verify(repository).saveRun(any(), any(), drafts.capture());
        assertThat(drafts.getValue()).extracting(d -> d.problem().type())
                .containsExactly(Problem.N_PLUS_ONE, "CHATTY_REQUEST");
        assertThat(drafts.getValue().get(1).recommendations()).isEmpty();
    }

    @Test
    void mappingChecksRunWithTheNewestReportAndWithoutTheCopy() {
        // ADR 0064: the owner page reads owners, then their pets: the EAGER association Owner.pets caused that load
        when(repository.fingerprintGroups(eq(1L), any())).thenReturn(List.of(new AnalysisRepository.FingerprintGroup(
                StatementFingerprint.of(Rows.PETS_SQL), "GET /owners", Rows.PETS_SQL, 5, 500_000, Rows.CONTROLLER)));
        MappingReport report = new MappingReport(1, "petclinic", "0.1.0", 0, null, true, Map.of(),
                List.of(new MappingReport.EntityMapping("Owner", "o.Owner", "owners", MappingReport.IdGeneration.IDENTITY,
                        null, 0, 0)),
                List.of(new MappingReport.AssociationMapping("Owner", "pets", MappingReport.AssociationKind.ONE_TO_MANY,
                        MappingReport.Fetch.EAGER, "pets", null, 0)));
        when(repository.latestMappings(1)).thenReturn(Map.of("petclinic", report));
        when(repository.services(1)).thenReturn(Set.of("petclinic"));
        AnalysisDatabase down = new StubDatabase(null) {
            @Override
            public Session open() {
                throw new AnalysisDatabaseException("cannot connect to the analysis database", null);
            }
        };
        service(down, CONFIGURED, CheckProperties.defaults()).analyze(1);
        verify(repository).saveRun(any(), any(), drafts.capture());
        assertThat(drafts.getValue()).extracting(d -> d.problem().type())
                .contains("EAGER_FETCH", "OPEN_SESSION_IN_VIEW");
    }

    @Test
    void unknownProjectIsNotAnalyzed() {
        assertThat(service(new StubDatabase(null), CONFIGURED).analyze(2)).isEmpty();
    }

    @Test
    void unreachableDatabaseSkipsFullScansButKeepsNPlusOne() {
        AnalysisDatabase down = new StubDatabase(null) {
            @Override
            public Session open() {
                throw new AnalysisDatabaseException("cannot connect to the analysis database", null);
            }
        };
        service(down, CONFIGURED).analyze(1);
        verify(repository).saveRun(run.capture(), any(), drafts.capture());
        assertThat(run.getValue().fullScanStatus()).isEqualTo(AnalysisRun.SKIPPED);
        assertThat(run.getValue().fullScanNote()).contains("cannot connect");
        assertThat(drafts.getValue()).singleElement().satisfies(d -> {
            assertThat(d.problem().type()).isEqualTo(Problem.N_PLUS_ONE);
            assertThat(d.recommendations()).singleElement()
                    .satisfies(r -> assertThat(r.kind()).isEqualTo(Recommendation.N_PLUS_ONE_FIX));
        });
    }

    @Test
    void serverWithoutGenericPlansIsSkipped() {
        service(new StubDatabase(null).version(15), CONFIGURED).analyze(1);
        verify(repository).saveRun(run.capture(), any(), any());
        assertThat(run.getValue().fullScanStatus()).isEqualTo(AnalysisRun.SKIPPED);
        assertThat(run.getValue().fullScanNote()).contains("PostgreSQL 15").contains("16 or later");
    }

    @Test
    void failedExplainIsCountedAndAnalysisContinues() {
        service(new StubDatabase(null), CONFIGURED).analyze(1);
        verify(repository).saveRun(run.capture(), any(), drafts.capture());
        assertThat(run.getValue().fullScanStatus()).isEqualTo(AnalysisRun.DONE);
        assertThat(run.getValue().plansExplained()).isZero();
        assertThat(run.getValue().plansFailed()).isEqualTo(1);
        assertThat(drafts.getValue()).extracting(d -> d.problem().type()).containsExactly(Problem.N_PLUS_ONE);
    }

    @Test
    void notConfiguredSaysSo() {
        AnalysisProperties none = new AnalysisProperties("", null, null, 10, 10_000, Duration.ofSeconds(5),
                Duration.ofSeconds(60), 1000, Duration.ofHours(24));
        service(new StubDatabase(null) {
            @Override
            public boolean configured() {
                return false;
            }
        }, none).analyze(1);
        verify(repository).saveRun(run.capture(), any(), any());
        assertThat(run.getValue().fullScanNote()).contains("no analysis database configured");
        verify(repository, org.mockito.Mockito.never()).likeShapes(anyLong(), any(), any());
    }

    @Test
    void fingerprintLimitGivesAPartialRunAndTheMostExpensiveFingerprintIsPlannedFirst() {
        String cheap = "select o.id from owners o where o.city = ?";
        when(repository.fingerprintGroups(eq(1L), any())).thenReturn(List.of(
                new AnalysisRepository.FingerprintGroup(StatementFingerprint.of(cheap), "GET /owners", cheap, 1, 10,
                        Rows.CONTROLLER),
                new AnalysisRepository.FingerprintGroup(StatementFingerprint.of(Rows.OWNERS_SQL), "GET /owners",
                        Rows.OWNERS_SQL, 1, 100_000, Rows.CONTROLLER),
                new AnalysisRepository.FingerprintGroup(StatementFingerprint.of("delete from owners where id = ?"),
                        "GET /owners", "delete from owners where id = ?", 1, 900_000, Rows.CONTROLLER)));
        when(repository.likeShapes(eq(1L), any(), any())).thenReturn(new IndexAdvisor.LikeShapes(Map.of()));
        StubDatabase db = new StubDatabase(SEQ_SCAN_PLAN);
        AnalysisProperties one = new AnalysisProperties("jdbc:postgresql://copy/db", "u", "p", 10, 10_000,
                Duration.ofSeconds(5), Duration.ofSeconds(60), 1, Duration.ofHours(24));
        service(db, one).analyze(1);
        verify(repository).saveRun(run.capture(), any(), any());
        assertThat(run.getValue().fullScanStatus()).isEqualTo(AnalysisRun.PARTIAL);
        // the DELETE is not planned at all; of the two queries only the more expensive one
        assertThat(run.getValue().fullScanNote()).contains("planned 1 of 2 SELECT fingerprints")
                .contains("fingerprint limit 1");
        assertThat(db.explained).containsExactly(Fingerprints.toPositional(Rows.OWNERS_SQL));
    }

    @Test
    void tablesWithoutStatisticsAreReportedNotSkippedSilently() {
        when(repository.likeShapes(eq(1L), any(), any())).thenReturn(new IndexAdvisor.LikeShapes(Map.of()));
        StubDatabase db = new StubDatabase(SEQ_SCAN_PLAN);
        db.table = new Table(7, "public", "owners", -1);
        service(db, CONFIGURED).analyze(1);
        verify(repository).saveRun(run.capture(), any(), drafts.capture());
        assertThat(run.getValue().fullScanStatus()).isEqualTo(AnalysisRun.DONE);
        assertThat(run.getValue().fullScanNote()).contains("reltuples = -1").contains("public.owners");
        assertThat(drafts.getValue()).extracting(d -> d.problem().type()).containsExactly(Problem.N_PLUS_ONE);
    }

    @Test
    void prefixShapedParametersArePlannedWithTheLiteral() {
        when(repository.likeShapes(eq(1L), any(), any())).thenReturn(new IndexAdvisor.LikeShapes(
                Map.of(1, new long[] {2, 3}, 2, new long[] {0, 3})));
        StubDatabase db = new StubDatabase(SEQ_SCAN_PLAN);
        service(db, CONFIGURED).analyze(1);
        assertThat(db.explained).singleElement().satisfies(sql -> assertThat(sql)
                .endsWith("where o1_0.last_name like 'a%' escape E'\\\\'"));
    }

    @Test
    void snapshotOfTheCopyIsRecordedWithTheRunAndNoneByDefault() {
        StubDatabase plain = new StubDatabase(SEQ_SCAN_PLAN);
        assertThat(plain.snapshotId()).isNull();
        service(plain, CONFIGURED).analyze(1);
        verify(repository).saveRun(any(), org.mockito.ArgumentMatchers.isNull(), any());

        StubDatabase restored = new StubDatabase(SEQ_SCAN_PLAN) {
            @Override
            public Long snapshotId() {
                return 7L;
            }
        };
        service(restored, CONFIGURED).analyze(1);
        verify(repository).saveRun(any(), eq(7L), any());
    }

    @Test
    void copyThatCannotBeOpenedRecordsNoSnapshot() {
        StubDatabase failing = new StubDatabase(SEQ_SCAN_PLAN) {
            @Override
            public Long snapshotId() {
                return 7L;
            }

            @Override
            public Session open() {
                throw new AnalysisDatabaseException("cannot restore the snapshot into an analysis copy", null);
            }
        };
        service(failing, CONFIGURED).analyze(1);
        verify(repository).saveRun(run.capture(), org.mockito.ArgumentMatchers.isNull(), any());
        assertThat(run.getValue().fullScanNote()).startsWith("analysis database failed: cannot restore");
    }

    /** Analysis database whose EXPLAIN fails (plan null) or returns {@code plan}, with an optional single table. */
    static class StubDatabase implements AnalysisDatabase {
        private final String plan;
        private int version = 18;
        Table table;
        final List<String> explained = new java.util.ArrayList<>();

        StubDatabase(String plan) {
            this.plan = plan;
        }

        StubDatabase version(int version) {
            this.version = version;
            return this;
        }

        @Override
        public boolean configured() {
            return true;
        }

        @Override
        public Session open() {
            return new Session() {
                @Override
                public int serverMajorVersion() {
                    return version;
                }

                @Override
                public String explainGenericPlan(String positionalSql) {
                    if (plan == null) {
                        throw new AnalysisDatabaseException("EXPLAIN failed (SQLState 42601)", null);
                    }
                    explained.add(positionalSql);
                    return plan;
                }

                @Override
                public Optional<Table> table(String schema, String relationName) {
                    return Optional.ofNullable(table);
                }

                @Override
                public Map<String, Column> columns(long tableOid) {
                    return Map.of();
                }

                @Override
                public List<Index> indexes(long tableOid) {
                    return List.of();
                }

                @Override
                public Optional<String> referencedTable(long tableOid, String column) {
                    return Optional.empty();
                }

                @Override
                public Optional<String> primaryKey(long tableOid) {
                    return Optional.empty();
                }

                @Override
                public boolean references(long tableOid, long referencedOid) {
                    return false;
                }

                @Override
                public List<IndexEntry> indexCatalog() {
                    return List.of();
                }

                @Override
                public List<ForeignKey> foreignKeysWithoutIndex() {
                    return List.of();
                }

                @Override
                public void close() {
                }
            };
        }
    }
}
