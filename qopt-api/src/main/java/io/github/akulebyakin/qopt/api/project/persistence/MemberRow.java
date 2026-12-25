package io.github.akulebyakin.qopt.api.project.persistence;

import java.time.Instant;

/** A person of a project; name and e-mail are masked except for the viewer's own row. */
public record MemberRow(long userId, String displayName, String email, boolean owner, Instant addedAt) {
}
