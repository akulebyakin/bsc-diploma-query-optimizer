package io.github.akulebyakin.qopt.compare;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.akulebyakin.qopt.protocol.Protocol;
import io.github.akulebyakin.qopt.protocol.VersionTestReport;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;

/** Sends a result to the platform, where the page Versions shows it. */
final class ReportUpload {

    private static final Duration TIMEOUT = Duration.ofSeconds(30);

    private final URI address;
    private final String token;

    /**
     * @param platform address of the platform, as {@code qopt.collector-url} of an application
     * @param token    access key of the project
     */
    ReportUpload(String platform, String token) {
        this.address = URI.create(platform.replaceAll("/+$", "") + Protocol.VERSION_TEST_PATH);
        if (!("https".equals(address.getScheme()) || "http".equals(address.getScheme())) || address.getHost() == null) {
            throw new IllegalArgumentException("not an http(s) address");
        }
        this.token = token;
    }

    /** @throws IOException if the platform cannot be reached or does not take the result; without the key */
    void send(VersionTestReport report) throws IOException, InterruptedException {
        HttpRequest request = HttpRequest.newBuilder(address).timeout(TIMEOUT)
                .header(Protocol.AUTHORIZATION_HEADER, Protocol.BEARER_PREFIX + token)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofByteArray(new ObjectMapper().writeValueAsBytes(report))).build();
        HttpResponse<String> response = HttpClient.newBuilder().connectTimeout(TIMEOUT).build()
                .send(request, HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() != 202) {
            throw new IOException("the platform answered " + response.statusCode() + " " + response.body()
                    .substring(0, Math.min(response.body().length(), 300)));
        }
    }
}
