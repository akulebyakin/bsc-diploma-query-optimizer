package io.github.akulebyakin.qopt.worker;

import java.time.Clock;

import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.annotation.Bean;

/**
 * {@code qopt-worker} (ADR 0017): analysis of the recorded workload and replay verification on isolated database
 * copies. Jobs arrive as Kafka events (ADR 0018) and are also found by a database sweep; results are stored in the
 * platform database and announced as events. No public web endpoint: the embedded server serves only the management
 * port (health, info, Prometheus).
 */
@SpringBootApplication
public class WorkerApplication {

    /**
     * Name of the configuration file (without extension): {@code qopt-worker.yml}, not {@code qopt-worker.yml},
     * because {@code qopt-platform} has this module's jar on its classpath until step B11.
     */
    public static final String CONFIG_NAME = "qopt-worker";

    public static void main(String[] args) {
        new SpringApplicationBuilder(WorkerApplication.class)
                .properties("spring.config.name=" + CONFIG_NAME)
                .run(args);
    }

    @Bean
    Clock clock() {
        return Clock.systemUTC();
    }
}
