package io.github.akulebyakin.qopt.api.snapshot.persistence;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import io.github.akulebyakin.qopt.commons.reference.VerificationStatus;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * Access to {@code database_snapshot}. Lists read the registering user's masked name from {@code v_user_account_masked}
 * in the same statement (docs/database/security.md section 5).
 */
public interface SnapshotRepository extends JpaRepository<SnapshotEntity, Long>, SnapshotRegistration {

    /** Usable (not deleted) database copies of a project, newest first, in one statement. */
    @Query("select new io.github.akulebyakin.qopt.api.snapshot.persistence.SnapshotRow("
            + "s.id, s.fileName, s.serverVersion, s.sizeBytes, s.registeredAt, v.fullNameMasked, "
            + "s.storedName) "
            + "from SnapshotEntity s left join UserAccountMaskedView v on v.id = s.registeredBy.id "
            + "where s.project.id = :projectId and s.fileDeletedAt is null "
            + "order by s.registeredAt desc, s.id desc")
    List<SnapshotRow> findRows(@Param("projectId") long projectId);

    /** One database copy as the list shows it. */
    @Query("select new io.github.akulebyakin.qopt.api.snapshot.persistence.SnapshotRow("
            + "s.id, s.fileName, s.serverVersion, s.sizeBytes, s.registeredAt, v.fullNameMasked, "
            + "s.storedName) "
            + "from SnapshotEntity s left join UserAccountMaskedView v on v.id = s.registeredBy.id "
            + "where s.id = :id")
    Optional<SnapshotRow> findRow(@Param("id") long id);

    /** True when the project has a usable copy with this SHA-256 (ERR-14). */
    @Query("select count(s) > 0 from SnapshotEntity s where s.project.id = :projectId and s.fileSha256 = :sha256 "
            + "and s.fileDeletedAt is null")
    boolean existsFile(@Param("projectId") long projectId, @Param("sha256") String sha256);

    /**
     * Marks a usable copy as deleted unless a queued or running verification needs its file; returns the number of
     * changed rows (0 or 1).
     */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("update SnapshotEntity s set s.fileDeletedAt = :now where s.id = :id and s.fileDeletedAt is null "
            + "and not exists (select 1 from VerificationRunEntity v where v.snapshot = s and v.status in :active)")
    int markDeleted(@Param("id") long id, @Param("now") Instant now,
            @Param("active") Collection<VerificationStatus> active);

    /** Names of the uploaded files that usable copies refer to; every other file of the upload folder is a leftover. */
    @Query("select s.storedName from SnapshotEntity s where s.storedName is not null and s.fileDeletedAt is null")
    Set<String> findStoredNames();
}
