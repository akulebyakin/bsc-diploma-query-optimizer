package io.github.akulebyakin.qopt.api.project.service;

import java.time.Instant;

/** A person of a project (schema {@code ProjectMember}); masked except for the viewer's own account. */
public record ProjectMemberView(long userId, String displayName, String email, boolean owner, Instant addedAt) {
}
