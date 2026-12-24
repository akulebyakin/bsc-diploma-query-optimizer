package io.github.akulebyakin.qopt.api.project.service;

import java.util.List;
import java.util.Map;

import io.github.akulebyakin.qopt.api.error.ApiException;
import io.github.akulebyakin.qopt.api.error.FieldErrorCode;
import io.github.akulebyakin.qopt.api.error.ProblemFactory;
import io.github.akulebyakin.qopt.api.project.persistence.MemberRow;
import io.github.akulebyakin.qopt.api.project.persistence.ProjectRepository;
import io.github.akulebyakin.qopt.api.security.CurrentUser;
import io.github.akulebyakin.qopt.commons.error.ErrorCode;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Members of a project (ADR 0073): everybody who may open the project sees them; its owner and administrators add and
 * remove them. The access to the project itself is checked before the controller. Log lines carry ids only.
 */
@Service
public class ProjectMemberService {

    private static final Logger log = LoggerFactory.getLogger(ProjectMemberService.class);

    private final ProjectRepository projects;
    private final ProjectAccess access;
    private final CurrentUser currentUser;

    public ProjectMemberService(ProjectRepository projects, ProjectAccess access, CurrentUser currentUser) {
        this.projects = projects;
        this.access = access;
        this.currentUser = currentUser;
    }

    /** The owner first, then the members (operation {@code listMembers}). */
    @Transactional(readOnly = true)
    public List<ProjectMemberView> list(long projectId) {
        return projects.members(projectId, access.userId()).stream().map(ProjectMemberService::view).toList();
    }

    /**
     * Adds the active account with this e-mail (operation {@code addMember}); adding a person of the project again
     * changes nothing.
     *
     * @throws ApiException {@code FORBIDDEN} for a member, {@code VALIDATION_FAILED} on {@code email} when no active
     *                      account has it
     */
    @Transactional
    public ProjectMemberView add(long projectId, String email) {
        access.requireManager(projectId);
        long userId = projects.activeAccount(email.strip()).orElseThrow(() -> new ApiException(
                ErrorCode.VALIDATION_FAILED, null, Map.of(ProblemFactory.FIELD_ERRORS,
                List.of(new ProblemFactory.FieldErrorItem("email", FieldErrorCode.OUT_OF_RANGE)))));
        projects.addMember(projectId, userId, currentUser.id().orElse(null));
        log.info("User {} is a member of project {}", userId, projectId);
        return projects.members(projectId, access.userId()).stream().filter(row -> row.userId() == userId)
                .findFirst().map(ProjectMemberService::view)
                .orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND, "no project " + projectId));
    }

    /**
     * Removes a member (operation {@code removeMember}); the person loses the project at once.
     *
     * @throws ApiException {@code FORBIDDEN} for a member, {@code NOT_FOUND} when the user is not a member (the owner
     *                      is not one)
     */
    @Transactional
    public void remove(long projectId, long userId) {
        access.requireManager(projectId);
        if (!projects.removeMember(projectId, userId)) {
            throw new ApiException(ErrorCode.NOT_FOUND, "no member " + userId + " in project " + projectId);
        }
        log.info("User {} removed from project {}", userId, projectId);
    }

    private static ProjectMemberView view(MemberRow row) {
        return new ProjectMemberView(row.userId(), row.displayName(), row.email(), row.owner(), row.addedAt());
    }
}
