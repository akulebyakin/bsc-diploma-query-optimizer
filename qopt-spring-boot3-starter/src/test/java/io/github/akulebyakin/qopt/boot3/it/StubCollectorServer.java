package io.github.akulebyakin.qopt.boot3.it;

import com.sun.net.httpserver.HttpServer;
import io.github.akulebyakin.qopt.protocol.Protocol;
import java.io.IOException;
import java.io.InputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/** Local stand-in for the platform ingest API: records every batch and answers 202. */
final class StubCollectorServer {

    record Received(long receivedAtNanos, String authorization, String body) {
    }

    private final HttpServer server;
    final List<Received> batches = new CopyOnWriteArrayList<>();

    StubCollectorServer() {
        try {
            server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        server.createContext(Protocol.INGEST_PATH, exchange -> {
            try (InputStream in = exchange.getRequestBody()) {
                String body = new String(in.readAllBytes(), StandardCharsets.UTF_8);
                batches.add(new Received(System.nanoTime(),
                        exchange.getRequestHeaders().getFirst(Protocol.AUTHORIZATION_HEADER), body));
            }
            exchange.sendResponseHeaders(202, -1);
            exchange.close();
        });
        server.start();
    }

    String url() {
        return "http://127.0.0.1:" + server.getAddress().getPort();
    }

    void stop() {
        server.stop(0);
    }
}
