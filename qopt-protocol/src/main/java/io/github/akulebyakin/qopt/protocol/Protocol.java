package io.github.akulebyakin.qopt.protocol;

/** Constants of the collector-to-platform contract. The JSON format is described in this module's README. */
public final class Protocol {

    /** Version of the event format; the platform rejects batches with an unknown version. */
    public static final int VERSION = 1;

    /** Ingest endpoint on the platform; the collector POSTs one {@link EventBatch} as JSON per request. */
    public static final String INGEST_PATH = "/api/v1/ingest/batches";

    /** Mapping endpoint; the collector POSTs one {@link MappingReport} as JSON after the application started. */
    public static final String MAPPING_PATH = "/api/v1/ingest/mappings";

    /** Endpoint for test results; {@code qopt-compare} POSTs one {@link VersionTestReport} as JSON per scenario. */
    public static final String VERSION_TEST_PATH = "/api/v1/ingest/version-tests";

    /** Project token is sent as {@code Authorization: Bearer <token>} (US7.1). */
    public static final String AUTHORIZATION_HEADER = "Authorization";

    public static final String BEARER_PREFIX = "Bearer ";

    private Protocol() {
    }
}
