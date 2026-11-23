package io.github.akulebyakin.qopt.platform.maintenance;

import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/** Enables {@code @Scheduled} jobs of the platform (materialized view refresh). */
@Configuration
@EnableScheduling
public class SchedulingConfig {
}
