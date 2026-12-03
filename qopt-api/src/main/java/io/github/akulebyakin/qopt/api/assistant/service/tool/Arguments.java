package io.github.akulebyakin.qopt.api.assistant.service.tool;

import java.util.Optional;

import tools.jackson.databind.JsonNode;

/** Reading the model's arguments defensively: wrong types count as absent. */
final class Arguments {

    private Arguments() {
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

    static Optional<String> text(JsonNode arguments, String name) {
        JsonNode value = arguments.path(name);
        return value.isString() && !value.asString().isBlank() ? Optional.of(value.asString().strip())
                : Optional.empty();
    }

    static int limit(JsonNode arguments, int fallback, int max) {
        JsonNode value = arguments.path("limit");
        if (value.isIntegralNumber()) {
            return (int) Math.max(1, Math.min(max, value.asLong()));
        }
        return fallback;
    }
}
