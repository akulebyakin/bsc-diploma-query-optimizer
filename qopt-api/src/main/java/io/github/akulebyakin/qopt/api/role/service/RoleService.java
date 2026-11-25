package io.github.akulebyakin.qopt.api.role.service;

import java.util.Comparator;
import java.util.List;

import io.github.akulebyakin.qopt.api.role.persistence.RoleEntity;
import io.github.akulebyakin.qopt.api.role.persistence.RoleRepository;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Roles of the platform (operation {@code listRoles}). Template of a feature service: read-only transaction, one
 * repository call, entities mapped to service records before they leave the class. Caching follows in B8 (ADR 0022).
 */
@Service
public class RoleService {

    private final RoleRepository roles;

    public RoleService(RoleRepository roles) {
        this.roles = roles;
    }

    /** All roles in the order of {@link io.github.akulebyakin.qopt.commons.reference.PlatformRole} (rights grow). */
    @Transactional(readOnly = true)
    public List<RoleDescription> listRoles() {
        return roles.findAll().stream()
                .sorted(Comparator.comparing(RoleEntity::getCode))
                .map(role -> new RoleDescription(role.getCode(), role.getName(), role.getDescription()))
                .toList();
    }
}
