package io.github.akulebyakin.qopt.api.project.persistence;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

/**
 * Queries of {@link ProjectRepository} that read the workload and analysis tables, which this service does not map as
 * entities (they belong to {@code qopt-ingest} and {@code qopt-worker}): one native statement each.
 */
public interface ProjectReads {

    /**
     * The projects the user may open (every project if {@code everyProject}) with their list figures, ordered by name
     * without regard to letter case, then id.
     */
    List<ProjectOverview> overview(long userId, boolean everyProject);

    /** One project with its list figures, as the user sees it; does not check the access. */
    Optional<ProjectOverview> overviewOf(long projectId, long userId);

    /** Connection figures of one project. */
    Optional<ConnectionFacts> connection(long projectId);

    /**
     * Keeps the digest and hint of a key that is being replaced, so that ingest can count requests that still carry
     * it (ADR 0060). Clears an earlier count.
     */
    void rememberReplacedKey(long projectId, byte[] tokenSha256, String tokenHint);

    /**
     * Inserts a project and returns it; {@code createdByUserId} becomes a reference to the account without loading it.
     *
     * @throws org.springframework.dao.DataIntegrityViolationException when the name is taken in any letter case
     */
    ProjectEntity newProject(String name, byte[] tokenSha256, String tokenHint, Instant tokenCreatedAt,
            Long createdByUserId);
}
