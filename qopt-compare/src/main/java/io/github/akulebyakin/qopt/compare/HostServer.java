package io.github.akulebyakin.qopt.compare;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import io.github.akulebyakin.qopt.protocol.EventBatch;
import io.github.akulebyakin.qopt.protocol.Protocol;
import io.github.akulebyakin.qopt.protocol.RequestEvent;
import io.github.akulebyakin.qopt.protocol.StatementEvent;

import java.io.IOException;
import java.io.InputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeoutException;
import java.util.function.ToLongFunction;
import java.util.stream.Collectors;
import java.util.zip.GZIPInputStream;

/**
 * The only address outside its network that a version under test can reach: takes the batches of its collector and
 * answers for the fake external services, each with its fixed delay. Every version has an own token and an own path, so
 * their data cannot mix.
 */
final class HostServer implements AutoCloseable {

    /** No further event of a run for this long means that the collector has sent everything. */
    static final Duration QUIET = Duration.ofMillis(400);
    private static final int MAX_BODY = 32 * 1024 * 1024;
    private static final ObjectMapper JSON = new ObjectMapper()
            .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);

    private final HttpServer server;
    private final ExecutorService executor = Executors.newCachedThreadPool(r -> {
        Thread t = new Thread(r, "qopt-compare-host");
        t.setDaemon(true);
        return t;
    });
    private final List<Comparison.FakeService> services;
    /** Token to the version it belongs to. */
    private final Map<String, String> tokens;
    private final Map<String, Received> received = new HashMap<>();
    /** Version of the application as its collector sent it. */
    private final Map<String, String> appVersions = new HashMap<>();

    /** Data of one version since the last {@link #reset}. */
    private static final class Received {
        final List<RequestEvent> requests = new ArrayList<>();
        final List<StatementEvent> statements = new ArrayList<>();
        final List<Call> calls = new ArrayList<>();
        long lastEventNanos = System.nanoTime();
    }

    /** A call to a fake service: its address as {@code POST /mail}, and its body. */
    record Call(String address, String body) {
    }

    HostServer(Map<String, String> tokens, List<Comparison.FakeService> services) throws IOException {
        this.tokens = Map.copyOf(tokens);
        this.services = List.copyOf(services);
        this.tokens.values().forEach(v -> received.put(v, new Received()));
        // containers reach it through the host's gateway address, so the loopback interface is not enough
        server = HttpServer.create(new InetSocketAddress(0), 0);
        server.setExecutor(executor);
        server.createContext("/", this::handle);
        server.start();
    }

    int port() {
        return server.getAddress().getPort();
    }

    /** Forgets what a version has sent so far. */
    synchronized void reset(String version) {
        received.put(version, new Received());
    }

    /**
     * Waits until the measured work has run and its events are complete.
     *
     * @param starts    how often the scenario was started; the work runs at least once for each
     * @param notBefore epoch milliseconds; earlier runs do not belong to this start of the scenario
     */
    synchronized RunFigures awaitRun(String version, String measure, int starts, long notBefore, Duration timeout)
            throws InterruptedException, TimeoutException {
        long deadline = System.nanoTime() + timeout.toNanos();
        while (true) {
            Received r = received.get(version);
            List<RequestEvent> runs = r.requests.stream()
                    .filter(e -> e.endpoint().equals(measure) && e.startedAtEpochMillis() >= notBefore).toList();
            long now = System.nanoTime();
            long quietIn = r.lastEventNanos + QUIET.toNanos() - now;
            if (runs.size() >= starts && quietIn <= 0) {
                RunFigures figures = figures(starts, runs, r.statements);
                if (figures.sql().size() >= figures.statements()) {
                    return figures;
                }
                quietIn = QUIET.toNanos();
                if (now >= deadline) {
                    throw new IllegalStateException("the collector of " + version + " sent only " + figures.sql().size()
                            + " of " + figures.statements() + " statements");
                }
            }
            if (now >= deadline) {
                String seen = r.requests.stream().map(RequestEvent::endpoint).distinct().sorted()
                        .collect(Collectors.joining(", "));
                throw new TimeoutException("\"" + measure + "\" ran " + runs.size() + " times instead of " + starts + " in "
                        + version + " within " + timeout.toSeconds() + " s; runs seen: " + (seen.isEmpty() ? "none" : seen));
            }
            long wait = Math.min(runs.size() < starts ? QUIET.toNanos() : quietIn, deadline - now);
            wait(Math.max(1, wait / 1_000_000));
        }
    }

    /** Whether the measured work also ran before the scenario was started. */
    synchronized boolean ranBefore(String version, String measure, long epochMillis) {
        return received.get(version).requests.stream()
                .anyMatch(e -> e.endpoint().equals(measure) && e.startedAtEpochMillis() < epochMillis);
    }

    private static RunFigures figures(int starts, List<RequestEvent> runs, List<StatementEvent> all) {
        List<String> ids = runs.stream().map(RequestEvent::requestId).toList();
        List<StatementEvent> statements = all.stream().filter(s -> ids.contains(s.requestId())).toList();
        boolean counted = statements.stream().anyMatch(s -> s.rowsRead() != null);
        List<RequestEvent> typical = runs.size() == starts ? typical(runs) : runs;
        return new RunFigures(starts, runs.size(), total(typical, RequestEvent::durationNanos, runs.size()),
                total(typical, RequestEvent::databaseNanos, runs.size()),
                runs.stream().mapToInt(RequestEvent::statements).sum(),
                counted ? statements.stream().filter(s -> s.rowsRead() != null).mapToLong(StatementEvent::rowsRead).sum()
                        : null,
                statements.stream().map(StatementEvent::sql).toList());
    }

    /**
     * Without the fastest and the slowest tenth: a collection of garbage or another process on the machine hits a few of
     * a hundred short starts and would decide the time of the whole run. Fewer than ten starts all count.
     */
    private static List<RequestEvent> typical(List<RequestEvent> runs) {
        int cut = runs.size() / 10;
        return runs.stream().sorted(Comparator.comparingLong(RequestEvent::durationNanos)).toList()
                .subList(cut, runs.size() - cut);
    }

    /** The mean of the counted runs times the number of all runs. */
    private static long total(List<RequestEvent> counted, ToLongFunction<RequestEvent> time, int all) {
        return Math.round(counted.stream().mapToLong(time).average().orElse(0) * all);
    }

    /** Version of the application, or null when its collector does not send one. */
    synchronized String appVersion(String version) {
        return appVersions.get(version);
    }

    synchronized List<Call> calls(String version) {
        return List.copyOf(received.get(version).calls);
    }

    @Override
    public void close() {
        server.stop(0);
        executor.shutdownNow();
    }

    private void handle(HttpExchange exchange) throws IOException {
        try (exchange) {
            String path = exchange.getRequestURI().getPath();
            byte[] body = body(exchange);
            if (path.equals(Protocol.INGEST_PATH)) {
                respond(exchange, take(exchange, body), null);
            } else if (path.equals(Protocol.MAPPING_PATH)) {
                respond(exchange, 202, null);
            } else {
                serve(exchange, path, body);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private int take(HttpExchange exchange, byte[] body) {
        String header = exchange.getRequestHeaders().getFirst(Protocol.AUTHORIZATION_HEADER);
        String version = header == null || !header.startsWith(Protocol.BEARER_PREFIX) ? null
                : tokens.get(header.substring(Protocol.BEARER_PREFIX.length()));
        if (version == null) {
            return 401;
        }
        EventBatch batch;
        try {
            batch = JSON.readValue(body, EventBatch.class);
        } catch (IOException e) {
            return 400;
        }
        synchronized (this) {
            Received r = received.get(version);
            r.statements.addAll(batch.statements());
            r.requests.addAll(batch.requests() == null ? List.of() : batch.requests());
            if (batch.appVersion() != null) {
                appVersions.put(version, batch.appVersion());
            }
            if (batch.hasData()) {
                r.lastEventNanos = System.nanoTime();
            }
            notifyAll();
        }
        return 202;
    }

    /** Path of a fake service: {@code /<version>/<path of the service>}. */
    private void serve(HttpExchange exchange, String path, byte[] body) throws IOException, InterruptedException {
        int slash = path.indexOf('/', 1);
        String version = path.substring(1, slash < 0 ? path.length() : slash);
        String servicePath = slash < 0 ? "/" : path.substring(slash);
        String method = exchange.getRequestMethod();
        synchronized (this) {
            Received r = received.get(version);
            if (r == null) {
                respond(exchange, 404, null);
                return;
            }
            r.calls.add(new Call(method + " " + servicePath, new String(body, StandardCharsets.UTF_8)));
        }
        Optional<Comparison.FakeService> service = services.stream()
                .filter(s -> s.answers(method, servicePath)).findFirst();
        if (service.isEmpty()) {
            respond(exchange, 404, null);
            return;
        }
        Thread.sleep(service.get().delay().toMillis());
        respond(exchange, service.get().status(), service.get().body());
    }

    private static byte[] body(HttpExchange exchange) throws IOException {
        boolean gzip = "gzip".equalsIgnoreCase(exchange.getRequestHeaders().getFirst("Content-Encoding"));
        try (InputStream raw = exchange.getRequestBody(); InputStream in = gzip ? new GZIPInputStream(raw) : raw) {
            byte[] body = in.readNBytes(MAX_BODY + 1);
            if (body.length > MAX_BODY) {
                throw new IOException("request body too large");
            }
            return body;
        }
    }

    private static void respond(HttpExchange exchange, int status, String json) throws IOException {
        if (json == null) {
            exchange.sendResponseHeaders(status, -1);
            return;
        }
        byte[] bytes = json.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json");
        exchange.sendResponseHeaders(status, bytes.length == 0 ? -1 : bytes.length);
        exchange.getResponseBody().write(bytes);
    }
}
