package io.github.akulebyakin.qopt.temporal;

import static org.assertj.core.api.Assertions.assertThat;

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
import io.temporal.common.interceptors.ActivityInboundCallsInterceptor;
import io.temporal.common.interceptors.ActivityInboundCallsInterceptorBase;
import io.temporal.common.interceptors.WorkerInterceptor;
import io.temporal.common.interceptors.WorkerInterceptorBase;
import io.temporal.testing.TestEnvironmentOptions;
import io.temporal.testing.TestWorkflowEnvironment;
import io.temporal.worker.Worker;
import io.temporal.worker.WorkerFactoryOptions;
import io.temporal.workflow.Workflow;
import io.temporal.workflow.WorkflowInterface;
import io.temporal.workflow.WorkflowMethod;
import java.net.URI;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

/** Runs of Temporal activities on the in-memory test server: names, retries, local activities, own interceptors. */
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

    @Test
    void theSpringBootIntegrationOfTemporalUsesTheBean() {
        new ApplicationContextRunner().withConfiguration(AutoConfigurations.of(QoptAutoConfiguration.class,
                        QoptTemporalAutoConfiguration.class,
                        io.temporal.spring.boot.autoconfigure.ServiceStubsAutoConfiguration.class,
                        io.temporal.spring.boot.autoconfigure.TestServerAutoConfiguration.class,
                        io.temporal.spring.boot.autoconfigure.RootNamespaceAutoConfiguration.class))
                .withBean("ownInterceptor", WorkerInterceptor.class, () -> new Counting(ownInterceptorCalls))
                .withPropertyValues("qopt.enabled=true", "qopt.token=t", "qopt.collector-url=http://127.0.0.1:9",
                        "spring.temporal.test-server.enabled=true", "spring.temporal.start-workers=false",
                        "spring.temporal.workers[0].task-queue=" + QUEUE)
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context.getBean(io.temporal.worker.WorkerFactory.class)).extracting("factoryOptions")
                            .satisfies(o -> assertThat(((WorkerFactoryOptions) o).getWorkerInterceptors())
                                    .hasSize(2).hasAtLeastOneElementOfType(QoptTemporalInterceptor.class));
                });
    }

    private Collector collector() {
        return Collector.start(CollectorConfig.of(URI.create("http://127.0.0.1:9"), "t", "orders",
                List.of("io.github.akulebyakin.qopt.temporal")), batches::add);
    }

    private String run(Supplier<Collector> collector, Orders orders) {
        WorkerFactoryOptions own = WorkerFactoryOptions.newBuilder()
                .setWorkerInterceptors(new Counting(ownInterceptorCalls)).build();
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
