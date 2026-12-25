package io.github.akulebyakin.qopt.replay.snapshot;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** DEF-36 (#375): the replay runs on the PostgreSQL version of the database copy. */
class ContainerSettingsTest {

    @ParameterizedTest
    @CsvSource({"16, 15, 16", "17, 16, 17", "18, 16, 18",
            // not pinned: the next version; pg_dump 17 or later wrote it: PostgreSQL 16 cannot read the archive
            "14, 14, 16", "16, 16, 17",
            // newer than every pinned version: the default image, which then refuses the copy
            "19, 16, 18"})
    void theImageFollowsTheVersionOfTheCopy(int serverMajor, int archiveMinor, int expected) {
        ContainerSettings chosen = ContainerSettings.defaults()
                .forCopy(new DumpHeader.Info(1, archiveMinor, serverMajor + ".1", serverMajor));

        assertThat(chosen.image()).isEqualTo(ContainerSettings.IMAGES.get(expected)).startsWith("postgres:" + expected);
        assertThat(chosen.digest()).startsWith("sha256:");
    }

    @Test
    void aConfiguredImageIsKept() {
        ContainerSettings configured = ContainerSettings.defaults().withImage(ContainerSettings.DEFAULT_IMAGE);

        assertThat(configured.forCopy(new DumpHeader.Info(1, 16, "17.6", 17))).isEqualTo(configured);
    }

    @Test
    void anUnreadableHeaderUsesTheDefaultImage() {
        assertThat(ContainerSettings.defaults().forCopy(null).image()).isEqualTo(ContainerSettings.DEFAULT_IMAGE);
    }
}
