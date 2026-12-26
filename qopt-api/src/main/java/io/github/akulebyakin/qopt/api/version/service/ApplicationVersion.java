package io.github.akulebyakin.qopt.api.version.service;

import java.time.Instant;

import io.github.akulebyakin.qopt.api.version.persistence.VersionReads.VersionRuns;

/** Runs of one version of an application, normal ones or those of its tests (operation {@code listVersions}). */
public record ApplicationVersion(String version, String source, long runs, Instant firstRunAt, Instant lastRunAt) {

    static ApplicationVersion of(VersionRuns r) {
        return new ApplicationVersion(r.version(), r.source(), r.runs(), r.firstRunAt(), r.lastRunAt());
    }
}
