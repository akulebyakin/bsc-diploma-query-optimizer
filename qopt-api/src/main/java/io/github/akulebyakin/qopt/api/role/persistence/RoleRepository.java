package io.github.akulebyakin.qopt.api.role.persistence;

import io.github.akulebyakin.qopt.commons.reference.PlatformRole;

import org.springframework.data.jpa.repository.JpaRepository;

/** Read access to the reference table {@code role}. */
public interface RoleRepository extends JpaRepository<RoleEntity, PlatformRole> {
}
