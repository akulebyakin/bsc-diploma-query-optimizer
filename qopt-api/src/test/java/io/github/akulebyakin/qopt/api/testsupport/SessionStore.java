package io.github.akulebyakin.qopt.api.testsupport;

import org.testcontainers.containers.GenericContainer;

/** Redis for the HTTP sessions (ADR 0022), with a password as in production. One container per test JVM. */
public final class SessionStore {

    public static final String PASSWORD = TestSecrets.randomHex(16);

    private static final int PORT = 6379;

    @SuppressWarnings("resource")
    private static final GenericContainer<?> REDIS = new GenericContainer<>("redis:8.2.2-alpine")
            .withExposedPorts(PORT)
            .withCommand("redis-server", "--requirepass", PASSWORD, "--save", "", "--appendonly", "no");

    static {
        REDIS.start();
    }

    private SessionStore() {
    }

    public static String host() {
        return REDIS.getHost();
    }

    public static int port() {
        return REDIS.getMappedPort(PORT);
    }
}
