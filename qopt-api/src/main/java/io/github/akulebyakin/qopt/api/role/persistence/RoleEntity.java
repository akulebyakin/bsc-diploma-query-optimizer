package io.github.akulebyakin.qopt.api.role.persistence;

import io.github.akulebyakin.qopt.commons.reference.PlatformRole;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import org.hibernate.annotations.Immutable;

/**
 * Reference table {@code role} (US7.2). Changed only by migrations ({@code R__reference_data.sql}), so mapped
 * read-only; {@code ReferenceDataIT} checks that {@link PlatformRole} and the table have the same codes.
 */
@Entity
@Immutable
@Table(name = "role")
public class RoleEntity {

    @Id
    @Enumerated(EnumType.STRING)
    @Column(name = "code", length = 20)
    private PlatformRole code;

    @Column(name = "name", nullable = false, length = 100)
    private String name;

    @Column(name = "description", nullable = false)
    private String description;

    protected RoleEntity() {
        // for JPA
    }

    public PlatformRole getCode() {
        return code;
    }

    public String getName() {
        return name;
    }

    public String getDescription() {
        return description;
    }
}
