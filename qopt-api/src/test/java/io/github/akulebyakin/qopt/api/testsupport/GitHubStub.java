package io.github.akulebyakin.qopt.api.testsupport;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

/**
 * GitHub for the tests of ADR 0092: answers what a test has set, 404 for the rest, and keeps the requests. The
 * answers have the fields that the real API returned for {@code akulebyakin/qopt-fix-plan-demo} on 2026-12-26.
 */
public final class GitHubStub {

    /** One request; {@code token} is what followed "Bearer". */
    public record Request(String method, String path, String token, String body) {
    }

    private record Answer(int status, String body) {
    }

    private static final Map<String, Answer> ANSWERS = new ConcurrentHashMap<>();
    private static final List<Request> REQUESTS = new CopyOnWriteArrayList<>();
    private static final HttpServer SERVER = start();

    private GitHubStub() {
    }

    public static String url() {
        return "http://127.0.0.1:" + SERVER.getAddress().getPort();
    }

    public static void reset() {
        ANSWERS.clear();
        REQUESTS.clear();
    }

    /** @param request for example {@code GET /repos/o/r}, without the query */
    public static void answer(String request, int status, String body) {
        ANSWERS.put(request, new Answer(status, body));
    }

    public static List<Request> requests() {
        return List.copyOf(REQUESTS);
    }

    private static HttpServer start() {
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
            server.createContext("/", GitHubStub::handle);
            server.start();
            return server;
        } catch (IOException e) {
            throw new IllegalStateException("no port for the GitHub stub", e);
        }
    }

    private static void handle(HttpExchange exchange) throws IOException {
        String path = exchange.getRequestURI().getPath();
        String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
        String authorization = exchange.getRequestHeaders().getFirst("Authorization");
        REQUESTS.add(new Request(exchange.getRequestMethod(), path,
                authorization == null ? null : authorization.replaceFirst("^Bearer ", ""), body));
        Answer answer = ANSWERS.getOrDefault(exchange.getRequestMethod() + " " + path,
                new Answer(404, "{\"message\":\"Not Found\"}"));
        byte[] bytes = answer.body().getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().add("Content-Type", "application/json; charset=utf-8");
        exchange.sendResponseHeaders(answer.status(), bytes.length);
        exchange.getResponseBody().write(bytes);
        exchange.close();
    }
}
