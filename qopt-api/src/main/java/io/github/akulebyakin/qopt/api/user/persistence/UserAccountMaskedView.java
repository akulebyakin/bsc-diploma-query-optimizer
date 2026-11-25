package io.github.akulebyakin.qopt.api.user.persistence;

import java.time.Instant;
import java.util.List;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import org.hibernate.annotations.Immutable;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * View {@code v_user_account_masked}: users with masked e-mail and name and their role codes, masked by the database
 * (docs/database/security.md). The user list reads it in one query per page.
 */
@Entity
@Immutable
@Table(name = "v_user_account_masked")
public class UserAccountMaskedView {

    @Id
    @Column(name = "id")
    private Long id;

    @Column(name = "email_masked")
    private String emailMasked;

    @Column(name = "full_name_masked")
    private String fullNameMasked;

    @Column(name = "is_active")
    private boolean active;

    @Column(name = "created_at")
    private Instant createdAt;

    @Column(name = "last_login_at")
    private Instant lastLoginAt;

    @JdbcTypeCode(SqlTypes.ARRAY)
    @Column(name = "roles")
    private List<String> roles;

    protected UserAccountMaskedView() {
        // for JPA
    }

    public Long getId() {
        return id;
    }

    public String getEmailMasked() {
        return emailMasked;
    }

    public String getFullNameMasked() {
        return fullNameMasked;
    }

    public boolean isActive() {
        return active;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getLastLoginAt() {
        return lastLoginAt;
    }

    public List<String> getRoles() {
        return roles == null ? List.of() : List.copyOf(roles);
    }
}
