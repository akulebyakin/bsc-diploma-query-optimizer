package io.github.akulebyakin.qopt.platform;

import java.time.Clock;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;

/**
 * The retired monolith (ADR 0007), kept until step B11. Since step B5 the analysis, the verification job and the
 * materialized view refresh live in {@code qopt-worker}; the platform still scans those packages because its pages and
 * JSON API use them. The worker's messaging and metrics packages are not scanned: the platform has no Kafka.
 */
@SpringBootApplication(scanBasePackages = {"io.github.akulebyakin.qopt.platform",
        "io.github.akulebyakin.qopt.worker.analysis", "io.github.akulebyakin.qopt.worker.verification",
        "io.github.akulebyakin.qopt.worker.maintenance", "io.github.akulebyakin.qopt.worker.copy"})
public class PlatformApplication {

    public static void main(String[] args) {
        SpringApplication.run(PlatformApplication.class, args);
    }

    @Bean
    Clock clock() {
        return Clock.systemUTC();
    }
}
