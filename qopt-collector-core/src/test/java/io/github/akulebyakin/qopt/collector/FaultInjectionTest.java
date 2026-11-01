package io.github.akulebyakin.qopt.collector;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

import com.sun.net.httpserver.HttpServer;
import io.github.akulebyakin.qopt.protocol.Protocol;
import io.github.akulebyakin.qopt.sample.SampleDao;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.time.Duration;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/**
 * NFR6: in every fault the application's JDBC calls succeed, no exception reaches application code and the
 * application thread is not delayed by the collector.
 */
class FaultInjectionTest {

    private static final Duration FLUSH = Duration.ofMillis(100);
    private static final Duration TIMEOUT = Duration.ofMillis(300);

    private HttpServer server;
    private final CountDownLatch hang = new CountDownLatch(1);

    @AfterEach
    void stopServer() {
        hang.countDown();
        if (server != null) {
            server.stop(0);
        }
    }

    @Test
    void collectorUrlUnreachable() throws Exception {
        int closedPort;
        try (ServerSocket socket = new ServerSocket(0, 1, InetAddress.getLoopbackAddress())) {
            closedPort = socket.getLocalPort();
        }
        assertApplicationUnaffected(Collector.start(
                TestConfigs.config("http://127.0.0.1:" + closedPort, 100, 5, FLUSH, TIMEOUT)));
    }

    @Test
    void collectorReturnsHttp500() throws Exception {
        AtomicInteger requests = new AtomicInteger();
        String url = startServer(exchange -> {
            requests.incrementAndGet();
            exchange.sendResponseHeaders(500, -1);
            exchange.close();
        });
        Collector collector = Collector.start(TestConfigs.config(url, 100, 5, FLUSH, TIMEOUT));
        assertApplicationUnaffected(collector);
        assertThat(requests.get()).isPositive();
    }

    @Test
    void collectorNeverAnswers() throws Exception {
        String url = startServer(exchange -> {
            try {
                hang.await(30, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            exchange.close();
        });
        assertApplicationUnaffected(Collector.start(TestConfigs.config(url, 100, 5, FLUSH, TIMEOUT)));
    }

    @Test
    void transportThrowsInternalException() throws Exception {
        assertApplicationUnaffected(Collector.start(TestConfigs.config(100, 5, FLUSH), json -> {
            throw new IllegalStateException("injected sender fault");
        }));
    }

    @Test
    void senderRecoversAfterAFailedBatch() throws Exception {
        AtomicInteger calls = new AtomicInteger();
        try (Collector collector = Collector.start(TestConfigs.config(100, 1, FLUSH), json -> {
            if (calls.incrementAndGet() == 1) {
                throw new IllegalStateException("first send fails");
            }
        })) {
            SampleDao dao = new SampleDao(collector.wrap(StubJdbc.dataSource()));
            dao.findPerson();
            waitUntil(() -> collector.stats().failedBatches() == 1);
            dao.findPerson();
            waitUntil(() -> collector.stats().sentBatches() == 1);
            assertThat(collector.stats().sentBatches()).isEqualTo(1);
        }
    }

    @Test
    void listenerThrowsInternalException() throws Exception {
        long errorsBefore = CollectorDiagnostics.internalErrors();
        try (Collector collector = Collector.withSink(TestConfigs.config(100, 5, FLUSH), json -> { }, event -> {
            throw new IllegalStateException("injected listener fault");
        })) {
            SampleDao dao = new SampleDao(collector.wrap(StubJdbc.dataSource()));
            assertThatCode(() -> {
                dao.findPerson();
                dao.findPersonInline();
                dao.insertBatch();
            }).doesNotThrowAnyException();
        }
        assertThat(CollectorDiagnostics.internalErrors() - errorsBefore).isEqualTo(3);
    }

    @Test
    void requestContextWithoutBeginIsHarmless() {
        assertThatCode(() -> {
            RequestContext.setRoutePattern("/x");
            RequestContext.setRoutePattern(null);
            RequestContext.end();
        }).doesNotThrowAnyException();
    }

    private void assertApplicationUnaffected(Collector collector) throws Exception {
        try (collector) {
            SampleDao dao = new SampleDao(collector.wrap(StubJdbc.dataSource()));
            long start = System.nanoTime();
            assertThatCode(() -> {
                for (int i = 0; i < 20; i++) {
                    dao.findPerson();
                    dao.findPersonInline();
                    dao.insertBatch();
                }
            }).doesNotThrowAnyException();
            // 60 statements on a stub: well below one request timeout, so no call waited for the network
            assertThat(Duration.ofNanos(System.nanoTime() - start)).isLessThan(TIMEOUT);
            waitUntil(() -> collector.stats().failedBatches() > 0);
            assertThat(collector.stats().failedBatches()).isPositive();
            assertThat(collector.stats().sentBatches()).isZero();
        }
    }

    private String startServer(com.sun.net.httpserver.HttpHandler handler) throws Exception {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext(Protocol.INGEST_PATH, handler);
        server.setExecutor(java.util.concurrent.Executors.newCachedThreadPool(r -> {
            Thread t = new Thread(r, "stub-collector");
            t.setDaemon(true);
            return t;
        }));
        server.start();
        return "http://127.0.0.1:" + server.getAddress().getPort();
    }

    private static void waitUntil(BooleanSupplier condition) throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        while (!condition.getAsBoolean() && System.nanoTime() < deadline) {
            Thread.sleep(20);
        }
    }
}
