package io.github.akulebyakin.qopt.worker.messaging;

import io.github.akulebyakin.qopt.commons.events.QoptEvent;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

import org.springframework.stereotype.Component;

/**
 * JSON form of the events (ADR 0018): the record value is the event record as JSON, the key is the project ID. Each
 * listener names the target type itself; producers send no type headers.
 */
@Component
public class EventCodec {

    private final JsonMapper json;

    EventCodec(JsonMapper json) {
        this.json = json;
    }

    public String encode(QoptEvent event) {
        return json.writeValueAsString(event);
    }

    /**
     * Reads an event of the given type.
     *
     * @throws UnreadableEventException if the value is not such an event or has a schema version this code does not
     *                                  know
     */
    public <T extends QoptEvent> T decode(String value, Class<T> type) {
        if (value == null) {
            throw new UnreadableEventException("empty record for " + type.getSimpleName(), null);
        }
        T event;
        try {
            event = json.readValue(value, type);
        } catch (JacksonException | IllegalArgumentException | NullPointerException e) {
            throw new UnreadableEventException("not a " + type.getSimpleName() + " event: "
                    + e.getClass().getSimpleName(), e);
        }
        if (event == null) {
            throw new UnreadableEventException("empty record for " + type.getSimpleName(), null);
        }
        if (event.schemaVersion() > QoptEvent.CURRENT_SCHEMA_VERSION) {
            throw new UnreadableEventException(type.getSimpleName() + " has schema version " + event.schemaVersion()
                    + "; this worker reads up to " + QoptEvent.CURRENT_SCHEMA_VERSION, null);
        }
        return event;
    }
}
