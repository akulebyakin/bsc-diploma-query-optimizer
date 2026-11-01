package io.github.akulebyakin.qopt.collector;

/** Delivers one JSON-encoded batch to the platform. Any exception means the batch is dropped and counted. */
@FunctionalInterface
public interface BatchTransport {

    void send(String json) throws Exception;
}
