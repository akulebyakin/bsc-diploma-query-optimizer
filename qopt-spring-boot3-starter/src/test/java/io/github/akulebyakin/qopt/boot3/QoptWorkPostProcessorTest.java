package io.github.akulebyakin.qopt.boot3;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.akulebyakin.qopt.collector.BackgroundRuns;
import io.github.akulebyakin.qopt.collector.WorkKind;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;
import javax.sql.DataSource;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.rabbit.annotation.RabbitHandler;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.aop.support.AopUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.core.task.SimpleAsyncTaskExecutor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jms.annotation.JmsListener;
import org.springframework.kafka.annotation.KafkaHandler;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.scheduling.annotation.Async;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.EnableTransactionManagement;
import org.springframework.transaction.annotation.Transactional;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * Names of background work in a Spring application (ADR 0086): jobs, listeners and asynchronous methods, with
 * transactions around them, and classes that must not get a proxy. H2 instead of PostgreSQL; the listener methods are
 * called directly, without a broker.
 */
class QoptWorkPostProcessorTest {

    private final List<String> batches = new CopyOnWriteArrayList<>();
    private HttpServer platform;
    private ApplicationContextRunner runner;

    @BeforeEach
    void startPlatform() throws Exception {
        platform = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        platform.createContext("/", exchange -> {
            batches.add(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            exchange.sendResponseHeaders(202, -1);
            exchange.close();
        });
        platform.start();
        runner = new ApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(QoptAutoConfiguration.class))
                .withUserConfiguration(App.class)
                .withPropertyValues("qopt.enabled=true", "qopt.token=t", "qopt.flush-interval=20ms",
                        "qopt.collector-url=http://127.0.0.1:" + platform.getAddress().getPort(),
                        "qopt.app-packages=io.github.akulebyakin.qopt.boot3");
    }

    @AfterEach
    void stopPlatform() {
        platform.stop(0);
    }

    /** Endpoint to its request ids, from the statements received; waits until {@code endpoint} is there. */
    private Map<String, List<String>> runsByName(String endpoint) throws Exception {
        long deadline = System.nanoTime() + Duration.ofSeconds(20).toNanos();
        while (true) {
            List<JsonNode> statements = new ArrayList<>();
            for (String batch : batches) {
                JsonNode found = new ObjectMapper().readTree(batch).get("statements");
                if (found != null) {
                    found.forEach(statements::add);
                }
            }
            Map<String, List<String>> runs = statements.stream()
                    .filter(s -> !s.get("endpoint").isNull())
                    .collect(Collectors.groupingBy(s -> s.get("endpoint").asText(),
                            Collectors.mapping(s -> s.get("requestId").asText(), Collectors.toList())));
            if (runs.containsKey(endpoint) || System.nanoTime() > deadline) {
                return runs;
            }
            Thread.sleep(20);
        }
    }

    @Test
    void namesJobsListenersAndAsynchronousMethods() {
        runner.run(context -> {
            assertThat(context).hasNotFailed();
            assertThat(context.getBean(Jobs.class).awaitRun()).isTrue();
            Listeners listeners = context.getBean(Listeners.class);
            listeners.onKafka("m");
            listeners.onRabbit("m");
            listeners.onJms("m");
            context.getBean(KafkaClassListener.class).onOrder("m");
            context.getBean(RabbitClassListener.class).onOrder("m");
            context.getBean(Mails.class).send().get(20, TimeUnit.SECONDS);
            context.getBean(Work.class).query();

            Map<String, List<String>> runs = runsByName("OTHER Work.query");
            assertThat(runs).containsKeys("JOB Jobs.sendPending", "KAFKA Listeners.onKafka",
                    "RABBIT Listeners.onRabbit", "JMS Listeners.onJms", "KAFKA KafkaClassListener.onOrder",
                    "RABBIT RabbitClassListener.onOrder", "ASYNC Mails.send");
            // both statements of the transactional job belong to one run
            assertThat(runs.get("JOB Jobs.sendPending")).hasSize(2).containsOnly(
                    runs.get("JOB Jobs.sendPending").get(0));
        });
    }

    @Test
    void reportsAFailedListenerAndPassesTheExceptionOn() {
        runner.withPropertyValues("qopt.listener-outcomes=true").run(context -> {
            Listeners listeners = context.getBean(Listeners.class);
            assertThatThrownBy(() -> listeners.onKafka("bad")).isInstanceOf(IllegalArgumentException.class)
                    .hasMessage("bad message");
            context.getBean(Work.class).query();
            runsByName("OTHER Work.query");
            context.close();
            assertThat(String.join("", batches)).containsPattern(
                    "\"endpoint\":\"KAFKA Listeners.onKafka\"[^{}]*\"outcome\":\\{\"failed\":true}");
        });
    }

    /** ADR 0098: two jobs share one pool, and the application has a decorator of its own. */
    @Test
    void tasksOfAPoolAreShownUnderTheirJob() {
        runner.withUserConfiguration(Pools.class).run(context -> {
            BackgroundRuns runs = context.getBean(BackgroundRuns.class);
            Work work = context.getBean(Work.class);
            List<Future<?>> tasks = new ArrayList<>();
            for (String job : List.of("First.run", "Second.run")) {
                try (BackgroundRuns.Run run = runs.start(WorkKind.JOB, job)) {
                    for (int i = 0; i < 3; i++) {
                        tasks.add(context.getBean(ThreadPoolTaskExecutor.class).submit(work::query));
                    }
                }
            }
            CompletableFuture<Void> single = new CompletableFuture<>();
            try (BackgroundRuns.Run run = runs.start(WorkKind.JOB, "Third.run")) {
                context.getBean(SimpleAsyncTaskExecutor.class).execute(() -> {
                    work.query();
                    single.complete(null);
                });
            }
            for (Future<?> task : tasks) {
                task.get(20, TimeUnit.SECONDS);
            }
            single.get(20, TimeUnit.SECONDS);
            assertThat(context.getBean(Pools.class).decorated).hasValue(6);
            context.getBean(ThreadPoolTaskExecutor.class).submit(work::query).get(20, TimeUnit.SECONDS);

            Map<String, List<String>> names = runsByName("OTHER Work.query");
            assertThat(names.get("JOB First.run [pool]")).hasSize(3).doesNotHaveDuplicates();
            assertThat(names.get("JOB Second.run [pool]")).hasSize(3).doesNotHaveDuplicates();
            assertThat(names).containsKey("JOB Third.run [pool]");
            assertThat(names.get("OTHER Work.query")).hasSize(1);
        });
    }

    @Test
    void anApplicationCanNameItsOwnWork() {
        runner.run(context -> {
            try (BackgroundRuns.Run run = context.getBean(BackgroundRuns.class)
                    .start(WorkKind.JOB, "nightly import")) {
                context.getBean(Work.class).query();
            }
            assertThat(runsByName("JOB nightly import")).containsKey("JOB nightly import");
        });
    }

    @Test
    void leavesClassesAloneThatAProxyCouldBreak() {
        runner.withUserConfiguration(Delicate.class).run(context -> {
            assertThat(context).hasNotFailed();
            assertThat(AopUtils.isAopProxy(context.getBean(Jobs.class))).isTrue();
            assertThat(context.getBean("finalJob")).isExactlyInstanceOf(FinalJob.class);
            assertThat(context.getBean(FinalMethodJob.class).name()).isEqualTo("set");
            assertThat(AopUtils.isAopProxy(context.getBean(PrivateJob.class))).isFalse();
            assertThat(context.getBean(PrivateJob.class).ran.await(20, TimeUnit.SECONDS)).isTrue();
            assertThat(AopUtils.isAopProxy(context.getBean(Work.class))).isFalse();
            assertThat(QoptWorkPostProcessor.obstacle(PublicField.class)).contains("public");

            assertThat(runsByName("OTHER PrivateJob.run")).containsKey("OTHER PrivateJob.run");
        });
    }

    @Test
    void circularReferencesStillStart() {
        runner.withAllowCircularReferences(true).withUserConfiguration(Circle.class).run(context -> {
            assertThat(context).hasNotFailed();
            context.getBean(CircleA.class).other.onMessage("m");
            assertThat(runsByName("KAFKA CircleB.onMessage")).containsKey("KAFKA CircleB.onMessage");
        });
    }

    @Test
    void canBeSwitchedOff() {
        runner.withPropertyValues("qopt.background-runs=false").run(context -> {
            assertThat(context).hasNotFailed().doesNotHaveBean(QoptWorkPostProcessor.class);
            assertThat(AopUtils.isAopProxy(context.getBean(Listeners.class))).isFalse();
        });
    }

    @Configuration(proxyBeanMethods = false)
    @EnableScheduling
    @EnableAsync
    @EnableTransactionManagement
    @Import({Work.class, Jobs.class, Listeners.class, KafkaClassListener.class, RabbitClassListener.class,
            Mails.class})
    static class App {

        @Bean
        DataSource dataSource() {
            return new DriverManagerDataSource("jdbc:h2:mem:work;DB_CLOSE_DELAY=-1");
        }

        @Bean
        PlatformTransactionManager transactionManager(DataSource dataSource) {
            return new DataSourceTransactionManager(dataSource);
        }
    }

    @Configuration
    static class Pools {

        final AtomicInteger decorated = new AtomicInteger();

        @Bean
        ThreadPoolTaskExecutor pool() {
            ThreadPoolTaskExecutor pool = new ThreadPoolTaskExecutor();
            pool.setCorePoolSize(2);
            pool.setTaskDecorator(task -> {
                decorated.incrementAndGet();
                return task;
            });
            return pool;
        }

        @Bean
        SimpleAsyncTaskExecutor threads() {
            return new SimpleAsyncTaskExecutor();
        }
    }

    static class Work {

        private final JdbcTemplate jdbc;

        Work(DataSource dataSource) {
            this.jdbc = new JdbcTemplate(dataSource);
        }

        void query() {
            jdbc.queryForObject("select 1", Integer.class);
        }
    }

    static class Jobs {

        private final CountDownLatch ran = new CountDownLatch(1);
        private final Work work;

        Jobs(Work work) {
            this.work = work;
        }

        public boolean awaitRun() throws InterruptedException {
            return ran.await(20, TimeUnit.SECONDS);
        }

        @Scheduled(initialDelay = 0, fixedDelay = 3_600_000)
        @Transactional
        public void sendPending() {
            work.query();
            work.query();
            ran.countDown();
        }
    }

    static class Listeners {

        private final Work work;

        Listeners(Work work) {
            this.work = work;
        }

        @KafkaListener(topics = "t")
        public void onKafka(String message) {
            work.query();
            if (message.equals("bad")) {
                throw new IllegalArgumentException("bad message");
            }
        }

        @RabbitListener(queues = "q")
        public void onRabbit(String message) {
            work.query();
        }

        @JmsListener(destination = "d")
        public void onJms(String message) {
            work.query();
        }
    }

    @KafkaListener(topics = "t")
    static class KafkaClassListener {

        @Autowired
        private Work work;

        @KafkaHandler
        public void onOrder(String message) {
            work.query();
        }
    }

    @RabbitListener(queues = "q")
    static class RabbitClassListener {

        @Autowired
        private Work work;

        @RabbitHandler
        public void onOrder(String message) {
            work.query();
        }
    }

    static class Mails {

        private final Work work;

        Mails(Work work) {
            this.work = work;
        }

        @Async
        public CompletableFuture<Void> send() {
            work.query();
            return CompletableFuture.completedFuture(null);
        }
    }

    @Configuration(proxyBeanMethods = false)
    @Import({FinalMethodJob.class, PrivateJob.class})
    static class Delicate {

        @Bean
        FinalJob finalJob() {
            return new FinalJob();
        }
    }

    static final class FinalJob {

        @Scheduled(initialDelay = 3_600_000, fixedDelay = 3_600_000)
        public void run() {
            // never called
        }
    }

    static class FinalMethodJob {

        private final String name = String.valueOf("set");

        @Scheduled(initialDelay = 3_600_000, fixedDelay = 3_600_000)
        public void run() {
            // never called
        }

        public final String name() {
            return name;
        }
    }

    static class PrivateJob {

        final CountDownLatch ran = new CountDownLatch(1);
        private final Work work;

        PrivateJob(Work work) {
            this.work = work;
        }

        @Scheduled(initialDelay = 0, fixedDelay = 3_600_000)
        private void run() {
            work.query();
            ran.countDown();
        }
    }

    static class PublicField {

        public int value;
    }

    @Configuration(proxyBeanMethods = false)
    @Import({CircleA.class, CircleB.class})
    static class Circle {
    }

    static class CircleA {

        @Autowired
        CircleB other;
    }

    static class CircleB {

        @Autowired
        private CircleA other;
        @Autowired
        private Work work;

        @KafkaListener(topics = "t")
        public void onMessage(String message) {
            work.query();
        }
    }
}
