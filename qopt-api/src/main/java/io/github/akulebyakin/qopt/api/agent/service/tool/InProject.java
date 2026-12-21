package io.github.akulebyakin.qopt.api.agent.service.tool;

import java.util.Optional;

import io.github.akulebyakin.qopt.api.agent.service.AgentPrincipal;
import tools.jackson.databind.JsonNode;

/**
 * Keeps a tool inside the key's project: an object of another project reads as unknown, exactly like an id that does
 * not exist, so the agent learns nothing about other projects.
 */
final class InProject {

    private InProject() {
    }

    static boolean owns(AgentPrincipal caller, Optional<Long> projectId) {
        return projectId.filter(id -> id == caller.projectId()).isPresent();
    }

    static Optional<Long> id(JsonNode arguments, String name) {
        JsonNode value = arguments.path(name);
        if (value.isIntegralNumber() && value.asLong() > 0) {
            return Optional.of(value.asLong());
        }
        if (value.isString() && value.asString().strip().matches("\\d{1,18}")) {
            long id = Long.parseLong(value.asString().strip());
            return id > 0 ? Optional.of(id) : Optional.empty();
        }
        return Optional.empty();
    }

    static String unknown(String kind, long id) {
        return kind + " " + id + " does not exist in this project";
    }

    static String missing(String argument) {
        return "argument " + argument + " (a positive integer id) is required";
    }
}
