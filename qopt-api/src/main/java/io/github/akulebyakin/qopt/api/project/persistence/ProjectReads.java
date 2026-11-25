package io.github.akulebyakin.qopt.api.project.persistence;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

/**
 * Queries of {@link ProjectRepository} that read the workload and analysis tables, which this service does not map as
 * entities (they belong to {@code qopt-ingest} and {@code qopt-worker}): one native statement each.
 */
public interface ProjectReads {

    /** Every project with its list figures, ordered by name without regard to letter case, then id. */
    List<ProjectOverview> overview();

    /** One project with its list figures. */
    Optional<ProjectOverview> overview(long projectId);

    /** Connection figures of one project. */
    Optional<ConnectionFacts> connection(long projectId);

    /**
     * Inserts a project and returns it; {@code createdByUserId} becomes a reference to the account without loading it.
     *
     * @throws org.springframework.dao.DataIntegrityViolationException when the name is taken in any letter case
     */
    ProjectEntity newProject(String name, byte[] tokenSha256, String tokenHint, Instant tokenCreatedAt,
            Long createdByUserId);
}
