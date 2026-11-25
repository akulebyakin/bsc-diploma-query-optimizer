package io.github.akulebyakin.qopt.worker.maintenance;

import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/** Enables the {@code @Scheduled} jobs: the verification sweep and the materialized view refresh. */
@Configuration
@EnableScheduling
public class SchedulingConfig {
}
