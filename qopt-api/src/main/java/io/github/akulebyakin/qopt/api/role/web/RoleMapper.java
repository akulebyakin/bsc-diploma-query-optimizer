package io.github.akulebyakin.qopt.api.role.web;

import java.util.List;

import io.github.akulebyakin.qopt.api.role.service.RoleDescription;
import io.github.akulebyakin.qopt.api.role.web.dto.RoleInfo;

/** Maps service records of the role feature to the contract's DTOs (hand-written, ADR 0021). */
final class RoleMapper {

    private RoleMapper() {
    }

    static RoleInfo toInfo(RoleDescription role) {
        return new RoleInfo(role.code(), role.name(), role.description());
    }

    static List<RoleInfo> toInfos(List<RoleDescription> roles) {
        return roles.stream().map(RoleMapper::toInfo).toList();
    }
}
