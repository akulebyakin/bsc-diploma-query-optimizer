package io.github.akulebyakin.qopt.platform.ingest;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.util.unit.DataSize;

/**
 * Limits of one ingest request. Larger requests are rejected with 400 and nothing is stored.
 *
 * @param maxBodySize   maximum request body ({@code QOPT_INGEST_MAX_BODY_SIZE})
 * @param maxStatements maximum statements in one batch ({@code QOPT_INGEST_MAX_STATEMENTS})
 */
@ConfigurationProperties("qopt.ingest")
public record IngestProperties(
        @DefaultValue("8MB") DataSize maxBodySize,
        @DefaultValue("5000") int maxStatements) {

    public IngestProperties {
        if (maxBodySize.toBytes() < 1 || maxBodySize.toBytes() >= Integer.MAX_VALUE) {
            throw new IllegalArgumentException("qopt.ingest.max-body-size must be between 1 byte and 2 GB");
        }
        if (maxStatements < 1) {
            throw new IllegalArgumentException("qopt.ingest.max-statements must be at least 1");
        }
    }
}
