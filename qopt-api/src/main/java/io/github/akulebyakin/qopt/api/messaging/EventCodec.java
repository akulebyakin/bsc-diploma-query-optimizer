package io.github.akulebyakin.qopt.api.messaging;

import io.github.akulebyakin.qopt.commons.events.QoptEvent;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

import org.springframework.stereotype.Component;

/**
 * Reads the JSON value of an event record (ADR 0018). The producer sends no type headers, so each listener names the
 * target type. A value that is not such an event, or that has a schema version this code does not know, is refused
 * with an {@link IllegalArgumentException}: the listener's error handler does not retry it and moves it to the
 * dead-letter topic.
 */
@Component
public class EventCodec {

    private final JsonMapper json;

    EventCodec(JsonMapper json) {
        this.json = json;
    }

    public <T extends QoptEvent> T decode(String value, Class<T> type) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("empty record for " + type.getSimpleName());
        }
        T event;
        try {
            event = json.readValue(value, type);
        } catch (JacksonException e) {
            throw new IllegalArgumentException("not a " + type.getSimpleName() + " event: "
                    + e.getClass().getSimpleName(), e);
        }
        if (event == null) {
            throw new IllegalArgumentException("empty record for " + type.getSimpleName());
        }
        if (event.schemaVersion() > QoptEvent.CURRENT_SCHEMA_VERSION) {
            throw new IllegalArgumentException(type.getSimpleName() + " has schema version " + event.schemaVersion()
                    + "; this service reads up to " + QoptEvent.CURRENT_SCHEMA_VERSION);
        }
        return event;
    }
}
