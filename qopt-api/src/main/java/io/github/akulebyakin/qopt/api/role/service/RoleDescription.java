package io.github.akulebyakin.qopt.api.role.service;

import io.github.akulebyakin.qopt.commons.reference.PlatformRole;

/** A platform role as the service layer hands it out: code, display name and description from the table. */
public record RoleDescription(PlatformRole code, String name, String description) {
}
