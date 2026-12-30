package io.github.akulebyakin.qopt.temporal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.akulebyakin.qopt.boot3.QoptAutoConfiguration;
import io.github.akulebyakin.qopt.collector.BackgroundRuns;
import io.github.akulebyakin.qopt.collector.Collector;
import io.github.akulebyakin.qopt.collector.CollectorConfig;
import io.temporal.activity.ActivityInterface;
import io.temporal.activity.ActivityOptions;
import io.temporal.activity.LocalActivityOptions;
import io.temporal.client.WorkflowOptions;
import io.temporal.common.RetryOptions;
import io.temporal.common.interceptors.ActivityInboundCallsInterceptor;
import io.temporal.common.interceptors.ActivityInboundCallsInterceptorBase;
import io.temporal.common.interceptors.WorkerInterceptor;
import io.temporal.common.interceptors.WorkerInterceptorBase;
import io.temporal.common.interceptors.WorkflowInboundCallsInterceptor;
import io.temporal.common.interceptors.WorkflowInboundCallsInterceptorBase;
import io.temporal.failure.ActivityFailure;
import io.temporal.spring.boot.TemporalOptionsCustomizer;
import io.temporal.testing.TestActivityEnvironment;
import io.temporal.testing.TestEnvironmentOptions;
import io.temporal.testing.TestWorkflowEnvironment;
import io.temporal.worker.Worker;
import io.temporal.worker.WorkerFactory;
import io.temporal.worker.WorkerFactoryOptions;
import io.temporal.worker.WorkerOptions;
import io.temporal.workflow.Workflow;
import io.temporal.workflow.WorkflowInterface;
import io.temporal.workflow.WorkflowMethod;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.net.URI;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.test.util.ReflectionTestUtils;

/** Runs of Temporal activities on the in-memory test server: names, retries, local activities, own interceptors. */
@ExtendWith(OutputCaptureExtension.class)
class QoptTemporalInterceptorTest {

    private static final String QUEUE = "orders";

    private final List<String> batches = new CopyOnWriteArrayList<>();
    private final AtomicInteger ownInterceptorCalls = new AtomicInteger();

    @Test
    void namesEveryAttemptOfAnActivity() throws Exception {
        try (Collector collector = collector()) {
            run(() -> collector, new Orders(collector));
        }
        Map<String, List<String>> runs = runsByName();
        assertThat(runs.keySet()).containsExactlyInAnyOrder("ACTIVITY OrderWorkflow/Ship",
                "ACTIVITY OrderWorkflow/Reserve");
        // the first attempt fails, the second one is a run of its own; each sends two statements
        List<String> ship = runs.get("ACTIVITY OrderWorkflow/Ship");
        assertThat(ship).hasSize(4);
        assertThat(ship.stream().distinct()).hasSize(2);
        assertThat(runs.get("ACTIVITY OrderWorkflow/Reserve")).hasSize(1);
        assertThat(String.join("", batches)).doesNotContain("order-4711");
        assertThat(ownInterceptorCalls).hasValue(3);
    }

    @Test
    void reportsAttemptsWaitAndFailures() throws Exception {
        try (Collector collector = Collector.start(CollectorConfig.of(URI.create("http://127.0.0.1:9"), "t", "orders",
                List.of()).withOutcomes(true, false), batches::add)) {
            run(() -> collector, new Orders(collector));
        }
        List<JsonNode> ship = new ArrayList<>();
        for (String batch : batches) {
            new ObjectMapper().readTree(batch).get("requests").forEach(r -> {
                if (r.get("endpoint").asText().endsWith("/Ship")) {
                    ship.add(r.get("outcome"));
                } else {
                    // a local activity waits in no task queue
                    assertThat(r.get("outcome").has("waitedNanos")).isFalse();
                }
            });
        }
        assertThat(ship).hasSize(2).allSatisfy(o -> assertThat(o.get("waitedNanos").asLong()).isNotNegative());
        assertThat(ship).extracting(o -> o.get("attempt").asInt()).containsExactly(1, 2);
        assertThat(ship).extracting(o -> o.get("failed").asBoolean()).containsExactly(true, false);
    }

    @Test
    void aBrokenCollectorDoesNotFailTheActivity() {
        Supplier<Collector> broken = () -> {
            throw new IllegalStateException("no collector");
        };
        try (Collector collector = collector()) {
            assertThat(run(broken, new Orders(collector))).isEqualTo("shipped");
        }
    }

    @Test
    void theInterceptorIsABeanNextToTheCollectorOnly() {
        ApplicationContextRunner runner = new ApplicationContextRunner().withConfiguration(
                AutoConfigurations.of(QoptAutoConfiguration.class, QoptTemporalAutoConfiguration.class));
        runner.withPropertyValues("qopt.enabled=true", "qopt.token=t", "qopt.collector-url=http://127.0.0.1:9")
                .run(context -> assertThat(context).hasSingleBean(WorkerInterceptor.class));
        runner.run(context -> assertThat(context).hasNotFailed().doesNotHaveBean(WorkerInterceptor.class));
    }

    /** The Temporal starter with workers, in the version of the class path (see the pom: a new and an old one). */
    private static ApplicationContextRunner starter() {
        return new ApplicationContextRunner().withConfiguration(AutoConfigurations.of(QoptAutoConfiguration.class,
                        io.temporal.spring.boot.autoconfigure.ServiceStubsAutoConfiguration.class,
                        io.temporal.spring.boot.autoconfigure.TestServerAutoConfiguration.class,
                        io.temporal.spring.boot.autoconfigure.RootNamespaceAutoConfiguration.class))
                .withPropertyValues("qopt.enabled=true", "qopt.token=t", "qopt.collector-url=http://127.0.0.1:9",
                        "spring.temporal.test-server.enabled=true", "spring.temporal.start-workers=false",
                        "spring.temporal.workers[0].task-queue=" + QUEUE);
    }

    private static WorkerInterceptor[] interceptors(ApplicationContext context) {
        return ((WorkerFactoryOptions) ReflectionTestUtils.getField(context.getBean(WorkerFactory.class),
                "factoryOptions")).getWorkerInterceptors();
    }

    @Test
    void theTemporalStarterGetsTheInterceptorOnce() {
        ApplicationContextRunner runner = starter().withConfiguration(
                AutoConfigurations.of(QoptTemporalAutoConfiguration.class));
        runner.run(context -> {
            assertThat(context).hasNotFailed();
            assertThat(interceptors(context)).hasSize(1).hasOnlyElementsOfType(QoptTemporalInterceptor.class);
        });
        // a customizer of the application replaces the list; its interceptor stays
        runner.withUserConfiguration(OwnCustomizer.class).run(context -> {
            assertThat(context).hasNotFailed();
            assertThat(interceptors(context)).hasExactlyElementsOfTypes(Counting.class,
                    QoptTemporalInterceptor.class);
        });
        runner.withUserConfiguration(OwnCustomizerClass.class, OtherCustomizer.class).run(context -> {
            assertThat(context).hasNotFailed();
            assertThat(context.getBean(WorkerFactoryCustomizer.class)).isNotNull();
            assertThat(interceptors(context)).hasSize(1).hasOnlyElementsOfType(QoptTemporalInterceptor.class);
        });
    }

    @Test
    void workersWithoutTheInterceptorGiveAWarning(CapturedOutput output) {
        starter().run(context -> assertThat(output).contains("add the dependency qopt-temporal"));
        new ApplicationContextRunner().withConfiguration(AutoConfigurations.of(QoptAutoConfiguration.class,
                        QoptTemporalAutoConfiguration.class))
                .withPropertyValues("qopt.enabled=true", "qopt.token=t", "qopt.collector-url=http://127.0.0.1:9")
                .withUserConfiguration(OwnFactory.class)
                .run(context -> assertThat(output).contains("WorkerFactory 'forgotten'")
                        .doesNotContain("WorkerFactory 'known'"));
    }

    /** Temporal cuts a stored stack trace, so a frame of qopt would push out one of the application (ADR 0105). */
    @Test
    void anErrorOfAnActivityIsStoredAsWithoutQopt() {
        try (Collector collector = collector()) {
            WorkerInterceptor qopt = new QoptTemporalInterceptor(new BackgroundRuns(() -> collector));
            storedError(qopt, collector); // the JVM changes how it calls a method after some calls
            assertThat(storedError(qopt, collector)).contains("Orders.fail", "Caused by")
                    .isEqualTo(storedError(new WorkerInterceptorBase(), null));
        }
    }

    /** What Temporal stores of an activity that fails, and of the SQL error behind it. */
    private static String storedError(WorkerInterceptor interceptor, Collector collector) {
        DataSource database = new DriverManagerDataSource("jdbc:h2:mem:errors;DB_CLOSE_DELAY=-1");
        FailingOrders orders = new FailingOrders(
                new JdbcTemplate(collector == null ? database : collector.wrap(database)));
        TestActivityEnvironment environment = TestActivityEnvironment.newInstance(
                TestEnvironmentOptions.newBuilder().setWorkerFactoryOptions(WorkerFactoryOptions.newBuilder()
                        .setWorkerInterceptors(interceptor).build()).build());
        try {
            environment.registerActivitiesImplementations(orders);
            FailingActivities stub = environment.newActivityStub(FailingActivities.class, ActivityOptions.newBuilder()
                    .setStartToCloseTimeout(Duration.ofSeconds(10))
                    .setRetryOptions(RetryOptions.newBuilder().setMaximumAttempts(1).build()).build());
            for (int i = 0; i < 40; i++) {
                assertThatThrownBy(stub::fail).isInstanceOf(ActivityFailure.class);
            }
        } finally {
            environment.close();
        }
        StringWriter text = new StringWriter();
        orders.last.printStackTrace(new PrintWriter(text));
        return text.toString();
    }

    @ActivityInterface
    public interface FailingActivities {

        void fail();
    }

    public static class FailingOrders implements FailingActivities {

        private final JdbcTemplate jdbc;
        private volatile Throwable last;

        FailingOrders(JdbcTemplate jdbc) {
            this.jdbc = jdbc;
        }

        @Override
        public void fail() {
            try {
                jdbc.queryForObject("select missing from orders where id = ?", Integer.class, 1);
            } catch (RuntimeException e) {
                last = e;
                throw e;
            }
        }
    }

    /** SQL that an interceptor of the application runs on the workflow thread. */
    @Test
    void namesSqlOnTheWorkflowThreadAfterTheWorkflow() throws Exception {
        try (Collector collector = collector()) {
            JdbcTemplate jdbc = new Orders(collector).jdbc;
            run(() -> collector, new Orders(collector), new WorkerInterceptorBase() {
                @Override
                public WorkflowInboundCallsInterceptor interceptWorkflow(WorkflowInboundCallsInterceptor next) {
                    return new WorkflowInboundCallsInterceptorBase(next) {
                        @Override
                        public WorkflowOutput execute(WorkflowInput input) {
                            jdbc.queryForObject("select 3", Integer.class);
                            return super.execute(input);
                        }
                    };
                }
            });
        }
        assertThat(runsByName()).containsKey("OTHER Workflow OrderWorkflow")
                .containsKey("ACTIVITY OrderWorkflow/Ship");
    }

    @Configuration(proxyBeanMethods = false)
    static class OwnCustomizer {

        @Bean
        TemporalOptionsCustomizer<WorkerFactoryOptions.Builder> customizer() {
            return options -> options.setWorkerInterceptors(new Counting(new AtomicInteger()));
        }
    }

    static class WorkerFactoryCustomizer implements TemporalOptionsCustomizer<WorkerFactoryOptions.Builder> {

        @Override
        public WorkerFactoryOptions.Builder customize(WorkerFactoryOptions.Builder options) {
            return options.setWorkflowCacheSize(100);
        }
    }

    @Configuration(proxyBeanMethods = false)
    static class OwnCustomizerClass {

        @Bean
        WorkerFactoryCustomizer customizer() {
            return new WorkerFactoryCustomizer();
        }
    }

    @Configuration(proxyBeanMethods = false)
    static class OtherCustomizer {

        @Bean
        TemporalOptionsCustomizer<WorkerOptions.Builder> workerCustomizer() {
            return options -> options.setMaxConcurrentActivityExecutionSize(5);
        }
    }

    @Configuration(proxyBeanMethods = false)
    static class OwnFactory {

        @Bean(destroyMethod = "close")
        TestWorkflowEnvironment temporalServer() {
            return TestWorkflowEnvironment.newInstance();
        }

        @Bean
        WorkerFactory forgotten(TestWorkflowEnvironment temporalServer) {
            return WorkerFactory.newInstance(temporalServer.getWorkflowClient());
        }

        @Bean
        WorkerFactory known(TestWorkflowEnvironment temporalServer, QoptTemporalInterceptor interceptor) {
            return WorkerFactory.newInstance(temporalServer.getWorkflowClient(),
                    interceptor.addTo(interceptor.addTo(WorkerFactoryOptions.getDefaultInstance())));
        }
    }

    private Collector collector() {
        return Collector.start(CollectorConfig.of(URI.create("http://127.0.0.1:9"), "t", "orders",
                List.of("io.github.akulebyakin.qopt.temporal")), batches::add);
    }

    private String run(Supplier<Collector> collector, Orders orders) {
        return run(collector, orders, new Counting(ownInterceptorCalls));
    }

    private static String run(Supplier<Collector> collector, Orders orders, WorkerInterceptor interceptor) {
        WorkerFactoryOptions own = WorkerFactoryOptions.newBuilder().setWorkerInterceptors(interceptor).build();
        try (TestWorkflowEnvironment environment = TestWorkflowEnvironment.newInstance(
                TestEnvironmentOptions.newBuilder().setWorkerFactoryOptions(
                        new QoptTemporalInterceptor(new BackgroundRuns(collector)).addTo(own)).build())) {
            Worker worker = environment.newWorker(QUEUE);
            worker.registerWorkflowImplementationTypes(OrderWorkflowImpl.class);
            worker.registerActivitiesImplementations(orders);
            environment.start();
            return environment.getWorkflowClient().newWorkflowStub(OrderWorkflow.class, WorkflowOptions.newBuilder()
                    .setTaskQueue(QUEUE).setWorkflowId("order-4711").build()).process();
        }
    }

    private Map<String, List<String>> runsByName() throws Exception {
        List<JsonNode> statements = new ArrayList<>();
        for (String batch : batches) {
            new ObjectMapper().readTree(batch).get("statements").forEach(statements::add);
        }
        return statements.stream().collect(Collectors.groupingBy(s -> s.get("endpoint").asText(),
                Collectors.mapping(s -> s.get("requestId").asText(), Collectors.toList())));
    }

    @WorkflowInterface
    public interface OrderWorkflow {

        @WorkflowMethod
        String process();
    }

    public static class OrderWorkflowImpl implements OrderWorkflow {

        private final OrderActivities remote = Workflow.newActivityStub(OrderActivities.class,
                ActivityOptions.newBuilder().setStartToCloseTimeout(Duration.ofSeconds(10)).build());
        private final OrderActivities local = Workflow.newLocalActivityStub(OrderActivities.class,
                LocalActivityOptions.newBuilder().setStartToCloseTimeout(Duration.ofSeconds(10)).build());

        @Override
        public String process() {
            local.reserve();
            return remote.ship();
        }
    }

    @ActivityInterface
    public interface OrderActivities {

        void reserve();

        String ship();
    }

    public static class Orders implements OrderActivities {

        private final JdbcTemplate jdbc;
        private final AtomicInteger attempts = new AtomicInteger();

        Orders(Collector collector) {
            this.jdbc = new JdbcTemplate(
                    collector.wrap(new DriverManagerDataSource("jdbc:h2:mem:orders;DB_CLOSE_DELAY=-1")));
        }

        @Override
        public void reserve() {
            jdbc.queryForObject("select 1", Integer.class);
        }

        @Override
        public String ship() {
            jdbc.queryForObject("select 1", Integer.class);
            jdbc.queryForObject("select 2", Integer.class);
            if (attempts.incrementAndGet() == 1) {
                throw new IllegalStateException("first attempt fails");
            }
            return "shipped";
        }
    }

    /** An interceptor of the application; it has to keep working. */
    private static final class Counting extends WorkerInterceptorBase {

        private final AtomicInteger calls;

        Counting(AtomicInteger calls) {
            this.calls = calls;
        }

        @Override
        public ActivityInboundCallsInterceptor interceptActivity(ActivityInboundCallsInterceptor next) {
            return new ActivityInboundCallsInterceptorBase(next) {
                @Override
                public ActivityOutput execute(ActivityInput input) {
                    calls.incrementAndGet();
                    return super.execute(input);
                }
            };
        }
    }
}
