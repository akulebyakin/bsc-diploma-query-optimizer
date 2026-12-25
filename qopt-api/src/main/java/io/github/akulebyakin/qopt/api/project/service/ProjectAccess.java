package io.github.akulebyakin.qopt.api.project.service;

import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import io.github.akulebyakin.qopt.api.error.ApiException;
import io.github.akulebyakin.qopt.api.project.persistence.ProjectPart;
import io.github.akulebyakin.qopt.api.project.persistence.ProjectRepository;
import io.github.akulebyakin.qopt.api.security.CurrentUser;
import io.github.akulebyakin.qopt.commons.error.ErrorCode;

import org.springframework.stereotype.Service;

/**
 * Who may open a project (ADR 0073): its owner, its members, administrators and the experiment script client. A project
 * the caller may not open answers {@code NOT_FOUND}, exactly like an unknown id.
 */
@Service
public class ProjectAccess {

    /** Path variables of the API that name a project or a row of one. */
    private static final Map<String, ProjectPart> VARIABLES = Map.of(
            "projectId", ProjectPart.PROJECT,
            "problemId", ProjectPart.PROBLEM,
            "suggestionId", ProjectPart.SUGGESTION,
            "verificationId", ProjectPart.VERIFICATION);

    /** No account has this id; stands for a caller without one. */
    private static final long NOBODY = -1;

    private final ProjectRepository projects;
    private final CurrentUser currentUser;

    public ProjectAccess(ProjectRepository projects, CurrentUser currentUser) {
        this.projects = projects;
        this.currentUser = currentUser;
    }

    /** Names of the path variables that {@link #require(String, long)} understands. */
    public static Set<String> variables() {
        return VARIABLES.keySet();
    }

    /**
     * Lets the caller through to the project of a path variable.
     *
     * @throws ApiException {@code NOT_FOUND} for an unknown id and for a project the caller may not open
     */
    public void require(String variable, long id) {
        ProjectPart part = VARIABLES.get(variable);
        if (find(part, id).isEmpty()) {
            throw notFound(part.name().toLowerCase(Locale.ROOT) + " " + id);
        }
    }

    /** True when the caller may open the project. */
    public boolean mayOpen(long projectId) {
        return find(ProjectPart.PROJECT, projectId).isPresent();
    }

    /** True when the account may open the project, for a request that is not made in a session (agent keys). */
    public boolean mayOpen(long projectId, long userId, boolean administrator) {
        return projects.access(ProjectPart.PROJECT, projectId, userId, administrator).isPresent();
    }

    /**
     * Lets the owner of the project and administrators through.
     *
     * @throws ApiException {@code NOT_FOUND} as {@link #require}, {@code FORBIDDEN} for a member
     */
    public void requireManager(long projectId) {
        boolean owner = find(ProjectPart.PROJECT, projectId).orElseThrow(() -> notFound("project " + projectId));
        if (!owner && !currentUser.isAdministrator()) {
            throw new ApiException(ErrorCode.FORBIDDEN, "only the owner of the project or an administrator");
        }
    }

    /** Id of the caller for the statements that compare it with the owner and the members. */
    long userId() {
        return currentUser.id().orElse(NOBODY);
    }

    private Optional<Boolean> find(ProjectPart part, long id) {
        return projects.access(part, id, userId(), currentUser.opensEveryProject());
    }

    private static ApiException notFound(String what) {
        return new ApiException(ErrorCode.NOT_FOUND, "no " + what);
    }
}
