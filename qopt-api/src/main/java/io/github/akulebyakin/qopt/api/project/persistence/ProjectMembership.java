package io.github.akulebyakin.qopt.api.project.persistence;

import java.util.List;
import java.util.Optional;

/**
 * Who may open a project (ADR 0073): its owner ({@code project.created_by_user_id}) and the accounts of
 * {@code project_member}. Administrators are not listed here; the service lets them through.
 */
public interface ProjectMembership {

    /**
     * Access of a user to the project of a row, in one statement.
     *
     * @param everyProject true for a caller whom membership does not limit
     * @return empty when the row does not exist or the user may not open its project, so that both look the same;
     *         otherwise true for the owner of the project
     */
    Optional<Boolean> access(ProjectPart part, long id, long userId, boolean everyProject);

    /** The owner first, then the members by the time they were added. */
    List<MemberRow> members(long projectId, long viewerId);

    /** Id of the active account with this e-mail in any letter case. */
    Optional<Long> activeAccount(String email);

    /** Adds a member; the owner and existing members stay as they are. */
    void addMember(long projectId, long userId, Long addedByUserId);

    /** Removes a member; false when the user is not one (the owner never is). */
    boolean removeMember(long projectId, long userId);
}
