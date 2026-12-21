package io.github.akulebyakin.qopt.api.user.persistence;

import java.time.Instant;
import java.util.EnumSet;
import java.util.Set;
import java.util.UUID;

import io.github.akulebyakin.qopt.commons.reference.PlatformRole;
import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.Table;

import org.hibernate.annotations.Generated;
import org.hibernate.generator.EventType;

/**
 * Table {@code user_account} with the role codes of {@code user_role} as an element collection (the only collection
 * mapping allowed by ADR 0016). Personal data: {@code email}, {@code full_name}; lists use
 * {@link UserAccountMaskedView}. The password hash is not mapped: the API never handles passwords (ADR 0019).
 * {@code idp_subject} (migration V16) links the account to its Keycloak user. The columns written on insert are the
 * ones the role {@code svc_api} may insert (migrations V14, V16); {@code last_login_at} is only updated.
 */
@Entity
@Table(name = "user_account")
public class UserAccountEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "email", nullable = false, length = 254)
    private String email;

    @Column(name = "full_name", nullable = false, length = 200)
    private String fullName;

    @Column(name = "is_active", nullable = false)
    private boolean active = true;

    @Generated(event = EventType.INSERT)
    @Column(name = "created_at", nullable = false, insertable = false, updatable = false)
    private Instant createdAt;

    @Generated(event = {EventType.INSERT, EventType.UPDATE})
    @Column(name = "updated_at", nullable = false, insertable = false, updatable = false)
    private Instant updatedAt;

    @Column(name = "last_login_at", insertable = false)
    private Instant lastLoginAt;

    @Column(name = "idp_subject", unique = true)
    private UUID idpSubject;

    @ElementCollection(fetch = FetchType.LAZY)
    @CollectionTable(name = "user_role", joinColumns = @JoinColumn(name = "user_id"))
    @Enumerated(EnumType.STRING)
    @Column(name = "role_code", length = 20)
    private Set<PlatformRole> roles = EnumSet.noneOf(PlatformRole.class);

    protected UserAccountEntity() {
        // for JPA
    }

    /** New active account linked to a Keycloak user, with its roles. */
    public UserAccountEntity(String email, String fullName, UUID idpSubject, Set<PlatformRole> roles) {
        this.email = email;
        this.fullName = fullName;
        this.idpSubject = idpSubject;
        this.roles = roles.isEmpty() ? EnumSet.noneOf(PlatformRole.class) : EnumSet.copyOf(roles);
    }

    public Long getId() {
        return id;
    }

    public String getEmail() {
        return email;
    }

    public String getFullName() {
        return fullName;
    }

    public boolean isActive() {
        return active;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public Instant getLastLoginAt() {
        return lastLoginAt;
    }

    /** Subject of the linked Keycloak user, or {@code null} until the first sign-in through Keycloak. */
    public UUID getIdpSubject() {
        return idpSubject;
    }

    /** Links the account to a Keycloak user (once; the caller checks that no subject is linked yet). */
    public void linkIdentity(UUID subject) {
        this.idpSubject = subject;
    }

    /** Deactivates the account (C-05): it can no longer sign in and keeps its history. */
    public void deactivate() {
        this.active = false;
    }

    /** Replaces the roles (ADR 0038); true when the set changed. */
    public boolean replaceRoles(Set<PlatformRole> newRoles) {
        if (newRoles.isEmpty()) {
            throw new IllegalArgumentException("an account needs at least one role");
        }
        if (roles.equals(newRoles)) {
            return false;
        }
        roles.clear();
        roles.addAll(newRoles);
        return true;
    }

    /** Changes the full name (own profile, ADR 0055); true when it changed. */
    public boolean rename(String newFullName) {
        if (fullName.equals(newFullName)) {
            return false;
        }
        this.fullName = newFullName;
        return true;
    }

    /** Records a successful sign-in. */
    public void recordSignIn(Instant at) {
        this.lastLoginAt = at;
    }

    /** Role codes; lazily loaded, so read them inside the transaction or fetch them with the account. */
    public Set<PlatformRole> getRoles() {
        return roles;
    }
}
