package io.github.akulebyakin.qopt.collector;

import io.github.akulebyakin.qopt.protocol.Protocol;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;

/** Posts batches to {@code {collectorUrl}/api/v1/ingest/batches} with {@code java.net.http} (no retries). */
final class HttpBatchTransport implements BatchTransport {

    private final HttpClient client;
    private final URI endpoint;
    private final String authorization;
    private final Duration requestTimeout;

    HttpBatchTransport(CollectorConfig config) {
        this(config, Protocol.INGEST_PATH);
    }

    /** Posts to another path of the ingest API, e.g. {@link Protocol#MAPPING_PATH}. */
    HttpBatchTransport(CollectorConfig config, String path) {
        this.client = HttpClient.newBuilder()
                .connectTimeout(config.connectTimeout())
                .followRedirects(HttpClient.Redirect.NEVER)
                .build();
        String base = config.collectorUrl().toString();
        this.endpoint = URI.create((base.endsWith("/") ? base.substring(0, base.length() - 1) : base)
                + path);
        this.authorization = Protocol.BEARER_PREFIX + config.token();
        this.requestTimeout = config.requestTimeout();
    }

    @Override
    public void send(String json) throws IOException, InterruptedException {
        HttpRequest request = HttpRequest.newBuilder(endpoint)
                .timeout(requestTimeout)
                .header("Content-Type", "application/json")
                .header(Protocol.AUTHORIZATION_HEADER, authorization)
                .POST(HttpRequest.BodyPublishers.ofString(json, StandardCharsets.UTF_8))
                .build();
        HttpResponse<Void> response = client.send(request, HttpResponse.BodyHandlers.discarding());
        int status = response.statusCode();
        if (status < 200 || status >= 300) {
            throw new IOException("ingest returned HTTP " + status);
        }
    }

    URI endpoint() {
        return endpoint;
    }
}
