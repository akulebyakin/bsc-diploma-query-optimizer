package io.github.akulebyakin.qopt.compare;

import com.github.dockerjava.api.DockerClient;
import com.github.dockerjava.api.exception.DockerException;
import com.github.dockerjava.api.model.ContainerNetwork;
import com.github.dockerjava.api.model.HostConfig;
import io.github.akulebyakin.qopt.replay.snapshot.ContainerSettings;
import io.github.akulebyakin.qopt.replay.snapshot.SnapshotDatabase;
import org.testcontainers.DockerClientFactory;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.Network;
import org.testcontainers.utility.DockerImageName;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;

/**
 * Both versions of the application with everything they need (ADR 0093): one database container, a second process of
 * the old version, and a network without a way out. Only the relay container reaches it: it leads this process to the
 * versions, and the versions to {@link HostServer}. A version that does not run is paused, so neither its scheduled
 * jobs nor its other threads take time from the one that does.
 */
final class TestBed implements AutoCloseable {

    private static final DockerImageName RELAY_IMAGE = DockerImageName.parse(
            // 1.8.0.3
            "alpine/socat@sha256:beb4a68d9e4fe6b0f21ea774a0fde6c31f580dde6368939ed70100c5385b015e");
    private static final int HOST_PORT = 9000;
    private static final int FIRST_VERSION_PORT = 8001;
    /** Enough requests to replace every connection of the pool that the reset of the database has ended. */
    private static final int READY_CALLS = 5;

    /** A login takes milliseconds; only that of a paused version takes longer. */
    private static final Duration LOGIN = Duration.ofSeconds(3);

    private final Comparison comparison;
    private final DockerClient docker = DockerClientFactory.instance().client();
    private final HttpClient http = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1)
            .connectTimeout(Duration.ofSeconds(5)).build();
    private final Deque<AutoCloseable> started = new ArrayDeque<>();
    private final Map<Version, GenericContainer<?>> applications = new EnumMap<>(Version.class);
    private final Map<Version, Broker> brokers = new EnumMap<>(Version.class);
    private final Set<Version> paused = EnumSet.noneOf(Version.class);
    private final Map<Version, String> tokens = new EnumMap<>(Version.class);
    private Network network;
    private HostServer host;
    private SnapshotDatabase database;
    private GenericContainer<?> relay;

    private TestBed(Comparison comparison) {
        this.comparison = comparison;
    }

    static TestBed start(Comparison comparison, Path snapshot) throws Exception {
        TestBed bed = new TestBed(comparison);
        try {
            bed.startAll(snapshot);
            return bed;
        } catch (Throwable e) {
            try {
                bed.close();
            } catch (RuntimeException close) {
                e.addSuppressed(close);
            }
            throw e;
        }
    }

    private void startAll(Path snapshot) throws Exception {
        Map<String, String> owners = new HashMap<>();
        for (Version v : Version.values()) {
            tokens.put(v, UUID.randomUUID().toString());
            owners.put(tokens.get(v), v.id());
        }
        host = keep(new HostServer(owners, comparison.services()));
        network = keep(Network.builder().createNetworkCmdModifier(cmd -> cmd.withInternal(true)).build());
        database = keep(SnapshotDatabase.start(snapshot, ContainerSettings.defaults()));
        database.limitLogins(LOGIN);
        join(database.containerId(), "database");
        startRelay();
        for (Version v : Version.values()) {
            startSupport(v);
            database.createVariant(v.id());
            startApplication(v);
            // a pause in the middle of sending would lose the events of a later run
            Thread.sleep(HostServer.QUIET.toMillis());
            pause(v);
        }
        alignSequences();
        for (Version v : Version.values()) {
            // the copy as this version has migrated it is what every run starts from
            database.freezeVariant(v.id(), template(v));
            database.recreateVariant(v.id(), template(v));
        }
    }

    private void alignSequences() throws SQLException {
        try (Connection before = connect(Version.BEFORE); Connection control = connect(Version.CONTROL);
                Connection after = connect(Version.AFTER)) {
            Sequences.align(List.of(before, control, after));
        }
    }

    private <T extends AutoCloseable> T keep(T resource) {
        started.push(resource);
        return resource;
    }

    /** Connects a container that also has published ports to the closed network. */
    private void join(String containerId, String alias) {
        docker.connectToNetworkCmd().withContainerId(containerId).withNetworkId(network.getId())
                .withContainerNetwork(new ContainerNetwork().withAliases(alias)).exec();
    }

    private void startRelay() {
        List<String> commands = new ArrayList<>();
        commands.add(relay(HOST_PORT, "host.docker.internal", host.port()));
        for (Version v : Version.values()) {
            commands.add(relay(port(v), v.id(), comparison.application().port()));
        }
        relay = new GenericContainer<>(RELAY_IMAGE)
                .withCreateContainerCmdModifier(cmd -> cmd.withEntrypoint("sh", "-c"))
                // an array, because one string would be split at its spaces
                .withCommand(new String[] {String.join(" & ", commands) + " & wait"})
                .withExtraHost("host.docker.internal", "host-gateway")
                .withExposedPorts(port(Version.BEFORE), port(Version.CONTROL), port(Version.AFTER));
        keep(relay).start();
        join(relay.getContainerId(), "relay");
    }

    private static String relay(int port, String target, int targetPort) {
        return "socat TCP-LISTEN:" + port + ",fork,reuseaddr,nodelay TCP:" + target + ":" + targetPort + ",nodelay";
    }

    private static int port(Version v) {
        return FIRST_VERSION_PORT + v.ordinal();
    }

    private static String template(Version v) {
        return v.id() + "_start";
    }

    private void startSupport(Version v) throws Exception {
        if (comparison.kafka() != null) {
            Broker broker = keep(new Broker("kafka-" + v.id()));
            Set<String> topics = new TreeSet<>(comparison.kafka().outgoingTopics());
            if (comparison.trigger() instanceof Trigger.Message m) {
                topics.add(m.topic());
            }
            broker.start(topics);
            join(broker.containerId(), "kafka-" + v.id());
            brokers.put(v, broker);
        }
        for (Comparison.Support s : comparison.containers()) {
            GenericContainer<?> c = new GenericContainer<>(DockerImageName.parse(s.image())).withNetwork(network)
                    .withNetworkAliases(s.name() + "-" + v.id()).withEnv(s.environment());
            if (!s.command().isEmpty()) {
                c.withCommand(s.command().toArray(String[]::new));
            }
            keep(c).start();
        }
    }

    private void startApplication(Version v) throws Exception {
        Comparison.Application settings = comparison.application();
        GenericContainer<?> c = new GenericContainer<>(DockerImageName.parse(image(v))).withNetwork(network)
                .withNetworkAliases(v.id()).withEnv(environment(v))
                .withCreateContainerCmdModifier(cmd -> cmd.withHostConfig(
                        Objects.requireNonNullElseGet(cmd.getHostConfig(), HostConfig::new)
                                .withNanoCPUs((long) (settings.cpus() * 1e9))
                                .withMemory(settings.memoryBytes()).withMemorySwap(settings.memoryBytes())));
        applications.put(v, keep(c));
        c.start();
        long deadline = System.nanoTime() + settings.startup().toNanos();
        while (!answers(v)) {
            if (!c.isRunning() || System.nanoTime() > deadline) {
                throw new IllegalStateException(image(v) + " did not become ready at " + settings.readyPath()
                        + "; end of its log:\n" + tail(c.getLogs()));
            }
            Thread.sleep(500);
        }
    }

    String image(Version v) {
        return v == Version.AFTER ? comparison.afterImage() : comparison.beforeImage();
    }

    String imageId(Version v) {
        return applications.get(v).getContainerInfo().getImageId();
    }

    private Map<String, String> environment(Version v) {
        Map<String, String> places = new LinkedHashMap<>();
        places.put("database.host", "database");
        places.put("database.name", v.id());
        places.put("database.url", "jdbc:postgresql://database:5432/" + v.id());
        places.put("database.user", database.username());
        places.put("database.password", database.password());
        places.put("services.url", "http://relay:" + HOST_PORT + "/" + v.id());
        places.put("kafka.servers", "kafka-" + v.id() + ":" + Broker.PORT);
        comparison.containers().forEach(s -> places.put("container." + s.name(), s.name() + "-" + v.id()));

        Map<String, String> env = new LinkedHashMap<>();
        env.put("SPRING_DATASOURCE_URL", "${database.url}");
        env.put("SPRING_DATASOURCE_USERNAME", "${database.user}");
        env.put("SPRING_DATASOURCE_PASSWORD", "${database.password}");
        if (comparison.kafka() != null) {
            env.put("SPRING_KAFKA_BOOTSTRAP_SERVERS", "${kafka.servers}");
        }
        env.putAll(comparison.application().environment());
        env.put("QOPT_ENABLED", "true");
        env.put("QOPT_SOURCE", "TESTS");
        env.put("QOPT_TOKEN", tokens.get(v));
        env.put("QOPT_COLLECTORURL", "http://relay:" + HOST_PORT);
        env.put("QOPT_FLUSHINTERVAL", "100ms");
        env.put("QOPT_MAPPINGREPORT", "false");
        env.replaceAll((name, value) -> {
            String filled = value;
            for (Map.Entry<String, String> p : places.entrySet()) {
                filled = filled.replace("${" + p.getKey() + "}", p.getValue());
            }
            return filled;
        });
        return env;
    }

    void pause(Version v) {
        if (paused.add(v)) {
            try {
                docker.pauseContainerCmd(applications.get(v).getContainerId()).exec();
            } catch (DockerException e) {
                // 409 for a container that has stopped, 500 for one that is just stopping
                if (applications.get(v).isRunning()) {
                    throw e;
                }
                throw new IllegalStateException(v.id() + " stopped by itself; end of its log:\n"
                        + tail(applications.get(v).getLogs()), e);
            }
        }
    }

    void resume(Version v) {
        if (paused.remove(v)) {
            docker.unpauseContainerCmd(applications.get(v).getContainerId()).exec();
        }
    }

    /** Puts the database of a paused version back to its state before the first run. */
    void resetDatabase(Version v) throws SQLException {
        database.recreateVariant(v.id(), template(v));
    }

    /** Waits until the version answers and its connections are open again; that time belongs to no run. */
    void awaitReady(Version v) throws InterruptedException {
        long deadline = System.nanoTime() + comparison.timeout().toNanos();
        for (int answered = 0; answered < READY_CALLS;) {
            if (answers(v)) {
                answered++;
            } else if (System.nanoTime() > deadline) {
                throw new IllegalStateException(v.id() + " does not answer after its database was reset; end of its log:\n"
                        + tail(applications.get(v).getLogs()));
            } else {
                Thread.sleep(50);
            }
        }
    }

    private boolean answers(Version v) throws InterruptedException {
        try {
            int status = http.send(HttpRequest.newBuilder(URI.create(baseUrl(v) + comparison.application().readyPath()))
                    .timeout(Duration.ofSeconds(10)).build(), HttpResponse.BodyHandlers.discarding()).statusCode();
            return status >= 200 && status < 300;
        } catch (IOException e) {
            return false;
        }
    }

    String baseUrl(Version v) {
        return "http://" + relay.getHost() + ":" + relay.getMappedPort(port(v));
    }

    Connection connect(Version v) throws SQLException {
        return database.connect(v.id());
    }

    HttpClient http() {
        return http;
    }

    HostServer host() {
        return host;
    }

    Broker broker(Version v) {
        return brokers.get(v);
    }

    SnapshotDatabase database() {
        return database;
    }

    private static String tail(String log) {
        return log.substring(Math.max(0, log.length() - 3000));
    }

    @Override
    public void close() {
        // a paused container cannot be stopped in order
        for (Version v : EnumSet.copyOf(paused.isEmpty() ? EnumSet.noneOf(Version.class) : paused)) {
            try {
                resume(v);
            } catch (RuntimeException e) {
                // it is removed below
                paused.remove(v);
            }
        }
        RuntimeException failure = null;
        while (!started.isEmpty()) {
            try {
                started.pop().close();
            } catch (Exception e) {
                if (failure == null) {
                    failure = new IllegalStateException("the test containers could not all be removed", e);
                } else {
                    failure.addSuppressed(e);
                }
            }
        }
        if (failure != null) {
            throw failure;
        }
    }
}
