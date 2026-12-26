package io.github.akulebyakin.qopt.api.snapshot.persistence;

import java.time.Instant;

import io.github.akulebyakin.qopt.api.project.persistence.ProjectEntity;
import io.github.akulebyakin.qopt.api.user.persistence.UserAccountEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import org.hibernate.annotations.Generated;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.generator.EventType;
import org.hibernate.type.SqlTypes;

/** Table {@code database_snapshot}: a {@code pg_dump -Fc} file registered for analysis and replay (ADR 0005, 0010). */
@Entity
@Table(name = "database_snapshot")
public class SnapshotEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "project_id", nullable = false, updatable = false)
    private ProjectEntity project;

    @Column(name = "file_name", nullable = false, length = 255)
    private String fileName;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "file_sha256", nullable = false, length = 64)
    private String fileSha256;

    @Column(name = "size_bytes", nullable = false)
    private long sizeBytes;

    @Column(name = "server_version", nullable = false, length = 20)
    private String serverVersion;

    @Generated(event = EventType.INSERT)
    @Column(name = "registered_at", nullable = false, insertable = false, updatable = false)
    private Instant registeredAt;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "registered_by_user_id")
    private UserAccountEntity registeredBy;

    /** Name of an uploaded file in the upload folder; null for a file of the server folder (ADR 0078). */
    @Column(name = "stored_name", length = 60, updatable = false)
    private String storedName;

    /** When the copy was deleted; the row stays for the results of its verifications. */
    @Column(name = "file_deleted_at", insertable = false)
    private Instant fileDeletedAt;

    protected SnapshotEntity() {
        // for JPA
    }

    /** New registration; see {@link SnapshotRegistration#register}. */
    SnapshotEntity(ProjectEntity project, String fileName, String fileSha256, long sizeBytes, String serverVersion,
            String storedName, UserAccountEntity registeredBy) {
        this.project = project;
        this.fileName = fileName;
        this.fileSha256 = fileSha256;
        this.sizeBytes = sizeBytes;
        this.serverVersion = serverVersion;
        this.storedName = storedName;
        this.registeredBy = registeredBy;
    }

    public Long getId() {
        return id;
    }

    public ProjectEntity getProject() {
        return project;
    }

    public String getFileName() {
        return fileName;
    }

    public String getFileSha256() {
        return fileSha256;
    }

    public long getSizeBytes() {
        return sizeBytes;
    }

    public String getServerVersion() {
        return serverVersion;
    }

    public Instant getRegisteredAt() {
        return registeredAt;
    }

    public UserAccountEntity getRegisteredBy() {
        return registeredBy;
    }

    public String getStoredName() {
        return storedName;
    }

    public Instant getFileDeletedAt() {
        return fileDeletedAt;
    }
}
