package io.github.akulebyakin.qopt.api.verification.persistence;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/** Stored scenario versions (V23, ADR 0042); insert and read only. */
public interface ScenarioVersionRepository extends Repository<ScenarioVersionEntity, Long> {

    String ROW = """
            select new io.github.akulebyakin.qopt.api.verification.persistence.ScenarioVersionRow(
                s.id, s.recommendationId, s.version, s.name, s.document, s.documentSha256, s.createdAt,
                u.fullNameMasked)
            from ScenarioVersionEntity s
            left join UserAccountMaskedView u on u.id = s.createdByUserId
            """;

    ScenarioVersionEntity saveAndFlush(ScenarioVersionEntity version);

    /** Versions of the suggestion, newest first. */
    @Query(ROW + "where s.recommendationId = :recommendationId order by s.version desc")
    List<ScenarioVersionRow> findBySuggestion(@Param("recommendationId") long recommendationId);

    @Query(ROW + "where s.id = :id")
    Optional<ScenarioVersionRow> findRow(@Param("id") long id);

    /** Highest version number of the suggestion; 0 without one. */
    @Query("select coalesce(max(s.version), 0) from ScenarioVersionEntity s "
            + "where s.recommendationId = :recommendationId")
    int findLastVersion(@Param("recommendationId") long recommendationId);

    /**
     * The scenario the worker stored with the newest finished verification of the suggestion
     * ({@code evidence -> 'scenario'}, ADR 0026), and that verification's id; empty when there is none.
     */
    @Query(value = """
            SELECT v.id AS verification_id, CAST(v.evidence -> 'scenario' AS text) AS document
              FROM verification_run v
             WHERE v.recommendation_id = :recommendationId AND v.status = 'DONE' AND v.evidence -> 'scenario' IS NOT NULL
             ORDER BY v.finished_at DESC, v.id DESC
             LIMIT 1""", nativeQuery = true)
    List<Object[]> findLatestRunScenario(@Param("recommendationId") long recommendationId);
}
