package io.github.akulebyakin.qopt.compare;

import java.util.List;
import java.util.Map;

/** How a scenario is started (ADR 0093). */
public sealed interface Trigger {

    /** Runs a command on this machine, e.g. an existing integration test. */
    record Command(List<String> command) implements Trigger {
        public Command {
            command = List.copyOf(command);
        }
    }

    /** Sends one HTTP request; its response is part of the result. */
    record Http(String method, String path, Map<String, String> headers, String body) implements Trigger {
        public Http {
            headers = Map.copyOf(headers);
        }
    }

    /** Sends one Kafka message. */
    record Message(String topic, String key, String value) implements Trigger {
    }

    /** Waits for the next run of a scheduled job. */
    record Schedule() implements Trigger {
    }
}
