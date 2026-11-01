package io.github.akulebyakin.qopt.platform.project;

import java.time.Instant;

/** A registered project. The token digest is not part of this view. */
public record Project(long id, String name, Instant createdAt) {
}
