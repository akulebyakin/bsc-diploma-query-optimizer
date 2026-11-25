package io.github.akulebyakin.qopt.api.project.service;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Settings of the project feature ({@code qopt.projects.*}).
 *
 * @param collectorUrl public base URL that collectors send batches to ({@code qopt.collector-url} in the settings shown
 *                     with a new key, SCR-03), e.g. {@code https://qopt.example.org}
 */
@ConfigurationProperties("qopt.projects")
public record ProjectProperties(String collectorUrl) {

    /** Shown when no collector URL is configured, so that the settings stay copyable and obviously incomplete. */
    static final String COLLECTOR_URL_PLACEHOLDER = "<platform address>";

    public ProjectProperties {
        collectorUrl = collectorUrl == null || collectorUrl.isBlank() ? COLLECTOR_URL_PLACEHOLDER : collectorUrl.strip();
    }
}
