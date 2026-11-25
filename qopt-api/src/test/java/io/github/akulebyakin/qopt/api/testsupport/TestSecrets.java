package io.github.akulebyakin.qopt.api.testsupport;

import java.io.IOException;
import java.net.ServerSocket;
import java.security.SecureRandom;
import java.util.HexFormat;

/** Random secrets and a free port per test JVM, like the values from {@code .env} in production. */
public final class TestSecrets {

    /** Port of the service under test; fixed before start because the realm's redirect URIs must name it. */
    public static final int APP_PORT = freePort();

    private TestSecrets() {
    }

    public static String randomHex(int bytes) {
        byte[] value = new byte[bytes];
        new SecureRandom().nextBytes(value);
        return HexFormat.of().formatHex(value);
    }

    /** Base URL of the service under test. */
    public static String appUrl() {
        return "http://localhost:" + APP_PORT;
    }

    private static int freePort() {
        try (ServerSocket socket = new ServerSocket(0)) {
            socket.setReuseAddress(true);
            return socket.getLocalPort();
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }
}
