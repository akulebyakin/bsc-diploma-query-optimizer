package io.github.akulebyakin.qopt.api.project.service;

import java.util.List;

/**
 * A project with its new plain access key and the collector settings to paste (schema {@code RegisteredProject}).
 * The key exists only in this object; the database keeps its digest.
 */
public record NewAccessKey(ProjectView project, String accessKey, List<String> settings) {

    public NewAccessKey {
        settings = List.copyOf(settings);
    }

    @Override
    public String toString() {
        return "NewAccessKey[project=" + project.id() + ", accessKey=***]";
    }
}
