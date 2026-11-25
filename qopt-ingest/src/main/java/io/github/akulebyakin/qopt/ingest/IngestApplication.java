package io.github.akulebyakin.qopt.ingest;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

/**
 * Ingest service (ADR 0017): accepts collector batches on {@code POST /api/v1/ingest}, checks the project key,
 * stores the batch with JDBC batch inserts and publishes {@code IngestBatchReceived} after the commit (ADR 0018).
 */
@SpringBootApplication
@ConfigurationPropertiesScan
public class IngestApplication {

    public static void main(String[] args) {
        SpringApplication.run(IngestApplication.class, args);
    }
}
