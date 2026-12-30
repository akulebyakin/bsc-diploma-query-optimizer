package io.github.akulebyakin.qopt.collector;

import io.github.akulebyakin.qopt.protocol.MappingReport;
import io.github.akulebyakin.qopt.protocol.Protocol;
import io.github.akulebyakin.qopt.protocol.QueueLag;
import io.github.akulebyakin.qopt.protocol.RequestEvent;
import io.github.akulebyakin.qopt.protocol.StatementEvent;
import java.io.InputStream;
import java.util.List;
import java.util.Properties;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Supplier;
import javax.sql.DataSource;
import net.ttddyy.dsproxy.listener.QueryExecutionListener;
import net.ttddyy.dsproxy.support.ProxyDataSource;
import net.ttddyy.dsproxy.support.ProxyDataSourceBuilder;

/**
 * Entry point used by the starters: owns the queue and the sender thread and wraps {@code DataSource}s.
 *
 * <p>Fail-open (NFR6): {@link #wrap} returns the original data source if wrapping fails, the listener never throws,
 * and sending happens on a daemon thread with bounded memory.
 */
public final class Collector implements AutoCloseable {

    /** Name given to the proxy; used to recognise a data source that is already wrapped. */
    static final String PROXY_NAME = "qopt";

    static final String VERSION = readVersion();

    private final EventQueue queue;
    private final BatchSender sender;
    private final StatementListener listener;
    private final BatchTransport mappingTransport;
    private final double backgroundSampleRate;
    private final double requestSampleRate;
    private final boolean countRows;
    private final boolean runOutcomes;
    private final boolean listenerOutcomes;

    private Collector(CollectorConfig config, BatchTransport transport, BatchTransport mappingTransport,
                      BiConsumer<StatementEvent, RowCounter> sinkOverride) {
        this.mappingTransport = mappingTransport;
        this.backgroundSampleRate = config.backgroundSampleRate();
        this.requestSampleRate = config.requestSampleRate();
        this.countRows = config.countRows();
        this.runOutcomes = config.runOutcomes();
        this.listenerOutcomes = config.runOutcomes() && config.listenerOutcomes();
        this.queue = new EventQueue(config.queueCapacity(), config.batchSize());
        this.sender = new BatchSender(queue, transport, config, VERSION);
        this.listener = new StatementListener(new CodeLocator(config.appPackages()), config.backgroundSampleRate(),
                sinkOverride != null ? sinkOverride : queue::offer);
    }

    /** Creates a collector that posts batches over HTTP and starts its sender thread. */
    public static Collector start(CollectorConfig config) {
        if (config.sendsTokenInClear()) {
            CollectorDiagnostics.warn("qopt collector sends the project token over plain http to a non-local host;"
                    + " use https (NFR5)");
        }
        return start(config, new HttpBatchTransport(config), new HttpBatchTransport(config, Protocol.MAPPING_PATH));
    }

    /** Creates a collector with a custom transport (tests, other delivery paths) and starts its sender thread. */
    public static Collector start(CollectorConfig config, BatchTransport transport) {
        return start(config, transport, json -> { });
    }

    /**
     * Creates a collector with custom transports for batches and for the mapping report (ADR 0064) and starts its
     * sender thread.
     */
    public static Collector start(CollectorConfig config, BatchTransport transport, BatchTransport mappingTransport) {
        Collector collector = new Collector(config, transport, mappingTransport, null);
        collector.sender.start();
        return collector;
    }

    /** Test hook: events go to {@code sink} instead of the queue. */
    static Collector withSink(CollectorConfig config, BatchTransport transport, Consumer<StatementEvent> sink) {
        Collector collector = new Collector(config, transport, json -> { }, (event, rows) -> sink.accept(event));
        collector.sender.start();
        return collector;
    }

    /** Wraps {@code dataSource} with the collecting proxy; returns it unchanged if it is already wrapped or on error. */
    public DataSource wrap(DataSource dataSource) {
        if (dataSource == null || isWrapped(dataSource)) {
            return dataSource;
        }
        try {
            ProxyDataSourceBuilder proxy = ProxyDataSourceBuilder.create(dataSource).name(PROXY_NAME).listener(listener);
            return new CollectedDataSource(dataSource, LightProxyFactory.configure(
                    (countRows ? proxy.proxyResultSet() : proxy).build().getProxyConfig()), listener);
        } catch (VirtualMachineError e) {
            throw e;
        } catch (Throwable t) {
            CollectorDiagnostics.internalError(t);
            return dataSource;
        }
    }

    /** True if {@code dataSource} is a proxy created by {@link #wrap}. */
    public static boolean isWrapped(DataSource dataSource) {
        return dataSource instanceof ProxyDataSource proxy && PROXY_NAME.equals(proxy.getDataSourceName());
    }

    /**
     * Sends the mapping report of the application once (ADR 0064) on a daemon thread, so that a slow or unreachable
     * platform never delays the application. A failure is counted as an internal error and not retried.
     */
    public void reportMapping(MappingReport report) {
        if (report == null) {
            return;
        }
        Thread thread = new Thread(() -> {
            try {
                mappingTransport.send(JsonWriter.write(report));
                CollectorDiagnostics.debug("qopt mapping report sent: entities=" + report.entities().size());
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            } catch (VirtualMachineError e) {
                throw e;
            } catch (Throwable t) {
                CollectorDiagnostics.internalError(t);
            }
        }, "qopt-mapping-report");
        thread.setDaemon(true);
        thread.start();
    }

    /** Queues a finished request (ADR 0076); null, a request that is not reported, is ignored. Never blocks. */
    public void record(RequestEvent request) {
        if (request != null) {
            queue.offer(request);
        }
    }

    /** Whether requests and runs are reported with their outcome (ADR 0113); for listeners see the other method. */
    public boolean reportsOutcomes() {
        return runOutcomes;
    }

    /** Whether runs of this kind are reported with their outcome. */
    boolean reportsOutcomes(WorkKind kind) {
        return switch (kind) {
            case KAFKA, RABBIT, JMS -> listenerOutcomes;
            default -> runOutcomes;
        };
    }

    /**
     * Sets where the unread messages of Kafka topics are read (ADR 0113). The sender thread asks at most every
     * 10 seconds, never the threads of the application. Ignored unless listeners report their outcomes.
     */
    public void watchQueues(Supplier<List<QueueLag>> queues) {
        if (listenerOutcomes) {
            sender.watchQueues(queues);
        }
    }

    /** Decides at random whether the next HTTP request is collected, by the configured share. */
    public boolean samplesRequest() {
        return requestSampleRate >= 1 || ThreadLocalRandom.current().nextDouble() < requestSampleRate;
    }

    /** Share of the background runs that are collected, 0 to 1. */
    double backgroundSampleRate() {
        return backgroundSampleRate;
    }

    /** The listener, for applications that build their own datasource-proxy. */
    public QueryExecutionListener listener() {
        return listener;
    }

    public Stats stats() {
        return new Stats(queue.size(), queue.overflowTotal(), sender.sentBatches(), sender.sentEvents(),
                sender.failedBatches(), sender.failedEvents(), CollectorDiagnostics.internalErrors());
    }

    /** Stops the sender after one final flush, waiting at most two seconds. */
    @Override
    public void close() {
        sender.stop(2_000);
    }

    /**
     * Counters since start.
     *
     * @param queued          events waiting in the queue
     * @param overflowDropped events dropped because the queue was full
     * @param sentBatches     batches accepted by the platform
     * @param sentEvents      events in accepted batches
     * @param failedBatches   batches dropped after a failed send or an internal error
     * @param failedEvents    events in failed batches
     * @param internalErrors  unexpected exceptions caught in collector code (all collectors in this class loader)
     */
    public record Stats(int queued, long overflowDropped, long sentBatches, long sentEvents, long failedBatches,
            long failedEvents, long internalErrors) {
    }

    private static String readVersion() {
        try (InputStream in = Collector.class.getResourceAsStream("collector.properties")) {
            if (in != null) {
                Properties p = new Properties();
                p.load(in);
                String v = p.getProperty("version");
                if (v != null && !v.isBlank() && !v.startsWith("${")) {
                    return v;
                }
            }
        } catch (Exception e) {
            // fall through to the default
        }
        return "unknown";
    }
}
