package io.github.akulebyakin.qopt.api.testsupport;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import org.springframework.test.web.servlet.MvcResult;

/**
 * GitHub for the tests of ADR 0092 and ADR 0102: answers what a test has set, 404 for the rest, and keeps the requests. The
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

    /** Answers of the App manifest flow and of a sign-in; nothing is installed yet. */
    public static void registerApp(KeyPair keys) {
        byte[] key = keys.getPrivate().getEncoded();
        // GitHub gives the key as PKCS #1, which is what follows the 26 bytes of the PKCS #8 header of a 2048-bit key
        String marker = "RSA PRIVATE KEY-----\n";
        String pem = "-----BEGIN " + marker + Base64.getMimeEncoder().encodeToString(
                Arrays.copyOfRange(key, 26, key.length)) + "\n-----END " + marker;
        answer("POST /app-manifests/code1/conversions", 201, "{\"id\":77,\"slug\":\"query-optimizer-test\","
                + "\"client_id\":\"Iv1.test\",\"client_secret\":\"app-secret\",\"webhook_secret\":null,\"pem\":\""
                + pem.replace("\r", "").replace("\n", "\\n") + "\"}");
        answer("POST /login/oauth/access_token", 200,
                "{\"access_token\":\"ghu_person\",\"expires_in\":28800,\"token_type\":\"bearer\"}");
        answer("GET /user/installations", 200, "{\"total_count\":0,\"installations\":[]}");
    }

    /** The App was installed for this repository; the person may also read another one, but not write to it. */
    public static void installed(String repository) {
        answer("GET /user/installations", 200, "{\"total_count\":1,\"installations\":[{\"id\":9}]}");
        answer("GET /user/installations/9/repositories", 200, "{\"total_count\":2,\"repositories\":["
                + "{\"full_name\":\"" + repository + "\",\"private\":true,\"permissions\":{\"push\":true}},"
                + "{\"full_name\":\"other/readable\",\"private\":false,\"permissions\":{\"push\":false}}]}");
        answer("GET /repos/" + repository + "/installation", 200, "{\"id\":9}");
        answer("POST /app/installations/9/access_tokens", 201,
                "{\"token\":\"ghs_app\",\"expires_at\":\"" + Instant.now().plusSeconds(3600) + "\"}");
    }

    /** Answers to the pull request that adds the workflow. */
    public static void workflowPull(String repository, int number) {
        String pull = "{\"number\":" + number + ",\"html_url\":\"https://github.com/" + repository + "/pull/" + number
                + "\",\"state\":\"open\",\"merged_at\":null,\"head\":{\"sha\":\"c0ffee\"}}";
        answer("GET /repos/" + repository + "/git/ref/heads/main", 200, "{\"object\":{\"sha\":\"ba5e\"}}");
        answer("POST /repos/" + repository + "/git/refs", 201, "{}");
        answer("PUT /repos/" + repository + "/contents/.github/workflows/qopt-fix.yml", 201, "{}");
        answer("POST /repos/" + repository + "/pulls", 201, pull);
        answer("GET /repos/" + repository + "/pulls/" + number, 200, pull);
    }

    /** The only Java file of the default branch, at commit {@code ba5e}. */
    public static void source(String repository, String path, String text) {
        answer("GET /repos/" + repository + "/git/ref/heads/main", 200, "{\"object\":{\"sha\":\"ba5e\"}}");
        answer("GET /repos/" + repository + "/git/trees/ba5e", 200, "{\"truncated\":false,\"tree\":["
                + "{\"path\":\"src\",\"type\":\"tree\"},{\"path\":\"" + path + "\",\"type\":\"blob\"}]}");
        answer("GET /repos/" + repository + "/contents/" + path, 200, "{\"sha\":\"f11e\",\"content\":\""
                + Base64.getEncoder().encodeToString(text.getBytes(StandardCharsets.UTF_8)) + "\"}");
    }

    public static KeyPair newKeys() {
        try {
            KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
            generator.initialize(2048);
            return generator.generateKeyPair();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    /** The state in the address that an operation gave for GitHub. */
    public static String state(MvcResult result) throws Exception {
        return state(result.getResponse().getContentAsString());
    }

    public static String state(String address) {
        return address.replaceFirst("(?s).*[?&]state=([0-9a-f-]+).*", "$1");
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
