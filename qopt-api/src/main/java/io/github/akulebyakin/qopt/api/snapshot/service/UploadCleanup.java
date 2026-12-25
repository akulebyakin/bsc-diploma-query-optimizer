package io.github.akulebyakin.qopt.api.snapshot.service;

import io.github.akulebyakin.qopt.api.snapshot.persistence.SnapshotRepository;

import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Removes abandoned uploads every hour, so that they do not hold disk space (ADR 0078). */
@Component
@EnableScheduling
class UploadCleanup {

    private final UploadStore uploads;
    private final SnapshotRepository snapshots;

    UploadCleanup(UploadStore uploads, SnapshotRepository snapshots) {
        this.uploads = uploads;
        this.snapshots = snapshots;
    }

    @Scheduled(fixedDelayString = "PT1H", initialDelayString = "PT5M")
    void run() {
        uploads.cleanUp(snapshots.findStoredNames());
    }
}
