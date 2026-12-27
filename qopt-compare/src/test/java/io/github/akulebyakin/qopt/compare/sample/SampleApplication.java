package io.github.akulebyakin.qopt.compare.sample;

import io.github.akulebyakin.qopt.temporal.QoptTemporalInterceptor;
import io.temporal.activity.ActivityInterface;
import io.temporal.activity.ActivityOptions;
import io.temporal.client.WorkflowOptions;
import io.temporal.testing.TestEnvironmentOptions;
import io.temporal.testing.TestWorkflowEnvironment;
import io.temporal.worker.Worker;
import io.temporal.worker.WorkerFactoryOptions;
import io.temporal.workflow.Workflow;
import io.temporal.workflow.WorkflowInterface;
import io.temporal.workflow.WorkflowMethod;

import java.time.Duration;
import java.util.List;
import java.util.Map;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.client.RestClient;

/**
 * A small shop whose "versions" are one image with another {@code SAMPLE_VARIANT}: {@code JOIN} reads the orders with
 * one query, {@code N_PLUS_ONE} with one more per order and stores a report when it starts, {@code LOST_ORDERS} with one
 * query that leaves out orders without items, and {@code OTHER_MAIL} sends another text to the mail service.
 */
@SpringBootApplication
@EnableScheduling
public class SampleApplication {

    enum Variant { JOIN, N_PLUS_ONE, LOST_ORDERS, OTHER_MAIL }

    public static void main(String[] args) {
        SpringApplication.run(SampleApplication.class, args);
    }

    /** The queries; every kind of work below uses them. */
    @Component
    static class Orders {

        private final JdbcTemplate jdbc;
        private final Variant variant;

        Orders(JdbcTemplate jdbc, @Value("${sample.variant}") Variant variant) {
            this.jdbc = jdbc;
            this.variant = variant;
        }

        List<Map<String, Object>> totals() {
            if (variant == Variant.N_PLUS_ONE) {
                List<Map<String, Object>> orders = jdbc.queryForList("select id, customer from orders order by id");
                orders.forEach(o -> o.put("total", jdbc.queryForObject(
                        "select coalesce(sum(price), 0) from order_item where order_id = ?", Long.class, o.get("id"))));
                return orders;
            }
            return jdbc.queryForList("select o.id, o.customer, coalesce(sum(i.price), 0) as total from orders o "
                    + (variant == Variant.LOST_ORDERS ? "" : "left ")
                    + "join order_item i on i.order_id = o.id group by o.id, o.customer order by o.id");
        }

        @Transactional
        public void storeTotals(String origin) {
            long sum = totals().stream().mapToLong(o -> ((Number) o.get("total")).longValue()).sum();
            jdbc.update("insert into report (origin, total, created_at) values (?, ?, now())", origin, sum);
        }

        @Transactional
        public String ship(long id) {
            jdbc.update("update orders set status = 'SHIPPED', shipped_at = now() where id = ?", id);
            return jdbc.queryForObject("select customer from orders where id = ?", String.class, id);
        }

        String mail(String customer) {
            return "{\"to\":\"" + customer + "\",\"text\":\"" + (variant == Variant.OTHER_MAIL ? "Sent" : "Shipped") + "\"}";
        }
    }

    /**
     * Writes once more than the other versions before the first run, as a job does in a version that starts slowly.
     * Done before the web server starts, so that {@code /ready} does not answer in the middle of it.
     */
    @Component
    @ConditionalOnProperty(name = "sample.variant", havingValue = "N_PLUS_ONE")
    static class StartReport implements InitializingBean {

        private final Orders orders;

        StartReport(Orders orders) {
            this.orders = orders;
        }

        @Override
        public void afterPropertiesSet() {
            orders.storeTotals("start");
        }
    }

    @RestController
    static class OrdersController {

        private final Orders orders;
        private final JdbcTemplate jdbc;
        private final RestClient mail;

        OrdersController(Orders orders, JdbcTemplate jdbc, @Value("${sample.mail-url}") String mailUrl) {
            this.orders = orders;
            this.jdbc = jdbc;
            this.mail = RestClient.create(mailUrl);
        }

        @GetMapping("/ready")
        Integer ready() {
            return jdbc.queryForObject("select 1", Integer.class);
        }

        @PostMapping("/stop")
        void stop() {
            Runtime.getRuntime().halt(1);
        }

        @GetMapping("/orders")
        List<Map<String, Object>> list() {
            return orders.totals();
        }

        @PostMapping("/orders/{id}/ship")
        Map<String, Object> ship(@PathVariable long id) {
            String customer = orders.ship(id);
            mail.post().uri("/mail").header("Content-Type", "application/json").body(orders.mail(customer))
                    .retrieve().toBodilessEntity();
            return Map.of("id", id, "customer", customer);
        }
    }

    /** No {@code @Configuration}: the collector cannot name jobs of such a class. */
    @Component
    @ConditionalOnProperty("sample.job-delay")
    static class Jobs {

        private final Orders orders;

        Jobs(Orders orders) {
            this.orders = orders;
        }

        @Scheduled(fixedDelayString = "${sample.job-delay}")
        public void nightlyReport() {
            orders.storeTotals("job");
        }
    }

    @Component
    @ConditionalOnProperty("spring.kafka.bootstrap-servers")
    static class Listener {

        private final Orders orders;
        private final KafkaTemplate<String, String> kafka;

        Listener(Orders orders, KafkaTemplate<String, String> kafka) {
            this.orders = orders;
            this.kafka = kafka;
        }

        @KafkaListener(topics = "report-requested", groupId = "shop")
        public void reportRequested(String text) {
            orders.storeTotals("message");
            kafka.send("report-stored", text);
        }
    }

    @WorkflowInterface
    public interface ReportWorkflow {
        @WorkflowMethod
        void run();
    }

    @ActivityInterface
    public interface ReportActivities {
        void storeReport();
    }

    /** Starts the activity; nothing else, because a workflow must not run SQL. */
    public static class ReportWorkflowImpl implements ReportWorkflow {

        @Override
        public void run() {
            Workflow.newActivityStub(ReportActivities.class,
                    ActivityOptions.newBuilder().setStartToCloseTimeout(Duration.ofMinutes(1)).build()).storeReport();
        }
    }

    /** Temporal with its in-memory server, so that the test needs no further container. */
    @Configuration
    @ConditionalOnProperty("sample.temporal")
    static class Temporal {

        @Bean(destroyMethod = "close")
        TestWorkflowEnvironment temporalEnvironment(QoptTemporalInterceptor interceptor, Orders orders) {
            TestWorkflowEnvironment environment = TestWorkflowEnvironment.newInstance(TestEnvironmentOptions.newBuilder()
                    .setWorkerFactoryOptions(interceptor.addTo(WorkerFactoryOptions.getDefaultInstance())).build());
            Worker worker = environment.newWorker("reports");
            worker.registerWorkflowImplementationTypes(ReportWorkflowImpl.class);
            worker.registerActivitiesImplementations((ReportActivities) () -> orders.storeTotals("activity"));
            environment.start();
            return environment;
        }

        @RestController
        @ConditionalOnProperty("sample.temporal")
        static class Reports {

            private final TestWorkflowEnvironment environment;

            Reports(TestWorkflowEnvironment environment) {
                this.environment = environment;
            }

            @PostMapping("/reports")
            void start() {
                environment.getWorkflowClient().newWorkflowStub(ReportWorkflow.class,
                        WorkflowOptions.newBuilder().setTaskQueue("reports").build()).run();
            }
        }
    }
}
