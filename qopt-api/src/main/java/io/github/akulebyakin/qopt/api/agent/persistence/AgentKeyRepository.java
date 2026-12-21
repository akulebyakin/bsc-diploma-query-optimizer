package io.github.akulebyakin.qopt.api.agent.persistence;

import java.util.List;
import java.util.Optional;

import io.github.akulebyakin.qopt.commons.reference.PlatformRole;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Access to {@code agent_key}, with the project names and owner roles the keys need. */
public interface AgentKeyRepository extends JpaRepository<AgentKeyEntity, Long> {

    Optional<AgentKeyEntity> findByKeySha256(byte[] keySha256);

    Optional<AgentKeyEntity> findByIdAndUserId(long id, long userId);

    /** The user's keys with the name of their project, newest first: {@code [AgentKeyEntity, String]}. */
    @Query("select k, p.name from AgentKeyEntity k, ProjectEntity p where p.id = k.projectId and k.userId = :userId "
            + "order by k.createdAt desc, k.id desc")
    List<Object[]> findWithProjectNames(@Param("userId") long userId);

    @Query("select p.name from ProjectEntity p where p.id = :projectId")
    Optional<String> projectName(@Param("projectId") long projectId);

    /** Project of a suggestion (recommendation); empty for an unknown id. */
    @Query(nativeQuery = true, value = "SELECT project_id FROM recommendation WHERE id = :id")
    Optional<Long> projectOfSuggestion(@Param("id") long id);

    /** Project of a verification; empty for an unknown id. */
    @Query(nativeQuery = true, value = "SELECT project_id FROM verification_run WHERE id = :id")
    Optional<Long> projectOfVerification(@Param("id") long id);

    /** Roles of an active account; none for a deactivated or unknown one. */
    @Query("select r from UserAccountEntity u join u.roles r where u.id = :userId and u.active = true")
    List<PlatformRole> activeRoles(@Param("userId") long userId);
}
