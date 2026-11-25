package io.github.akulebyakin.qopt.api.snapshot.persistence;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * Access to {@code database_snapshot}. Lists read the registering user's masked name from {@code v_user_account_masked}
 * in the same statement (docs/database/security.md section 5).
 */
public interface SnapshotRepository extends JpaRepository<SnapshotEntity, Long>, SnapshotRegistration {

    /** Database copies of a project, newest first, in one statement. */
    @Query("select new io.github.akulebyakin.qopt.api.snapshot.persistence.SnapshotRow("
            + "s.id, s.fileName, s.serverVersion, s.sizeBytes, s.registeredAt, v.fullNameMasked) "
            + "from SnapshotEntity s left join UserAccountMaskedView v on v.id = s.registeredBy.id "
            + "where s.project.id = :projectId order by s.registeredAt desc, s.id desc")
    List<SnapshotRow> findRows(@Param("projectId") long projectId);

    /** One database copy as the list shows it. */
    @Query("select new io.github.akulebyakin.qopt.api.snapshot.persistence.SnapshotRow("
            + "s.id, s.fileName, s.serverVersion, s.sizeBytes, s.registeredAt, v.fullNameMasked) "
            + "from SnapshotEntity s left join UserAccountMaskedView v on v.id = s.registeredBy.id "
            + "where s.id = :id")
    Optional<SnapshotRow> findRow(@Param("id") long id);

    /** True when the project has a registered file with this SHA-256 (ERR-14). */
    @Query("select count(s) > 0 from SnapshotEntity s where s.project.id = :projectId and s.fileSha256 = :sha256")
    boolean existsFile(@Param("projectId") long projectId, @Param("sha256") String sha256);
}
