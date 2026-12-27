package bench;

import io.temporal.activity.ActivityInterface;
import io.temporal.activity.ActivityMethod;
import io.temporal.activity.ActivityOptions;
import io.temporal.client.WorkflowClient;
import io.temporal.client.WorkflowOptions;
import io.temporal.common.interceptors.WorkerInterceptor;
import io.temporal.serviceclient.WorkflowServiceStubs;
import io.temporal.serviceclient.WorkflowServiceStubsOptions;
import io.temporal.worker.Worker;
import io.temporal.worker.WorkerFactory;
import io.temporal.worker.WorkerFactoryOptions;
import io.temporal.workflow.Workflow;
import io.temporal.workflow.WorkflowInterface;
import io.temporal.workflow.WorkflowMethod;
import java.lang.management.ManagementFactory;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.config.KafkaListenerEndpointRegistry;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Async;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Runs the same small transaction as each kind of background work and prints the time and the process CPU time per
 * run: {@code RESULT <kind> <wall us> <cpu us>}. Contains no collector code; the Maven profile adds the dependency.
 */
@SpringBootApplication
@EnableAsync
@EnableScheduling
public class BackgroundApp {

    static volatile CountDownLatch done = new CountDownLatch(0);

    public static void main(String[] args) {
        System.exit(SpringApplication.exit(SpringApplication.run(BackgroundApp.class, args)));
    }

    /** One run of background work: five short statements in one transaction. */
    @Service
    static class Work {

        private final JdbcTemplate jdbc;

        Work(JdbcTemplate jdbc) {
            this.jdbc = jdbc;
        }

        @Transactional
        public void run(int n) {
            for (int i = 0; i < 4; i++) {
                jdbc.queryForObject("select name from item where id = ?", String.class, 1 + (n * 7 + i) % 10_000);
            }
            jdbc.update("update item set hits = hits + 1 where id = ?", 1 + n % 10_000);
        }
    }

    @Component
    static class AsyncWork {

        private final Work work;

        AsyncWork(Work work) {
            this.work = work;
        }

        @Async
        public CompletableFuture<Void> run(int n) {
            work.run(n);
            done.countDown();
            return CompletableFuture.completedFuture(null);
        }
    }

    /** Runs without a pause while the scheduled kind is measured, otherwise returns at once. */
    @Component
    static class Job {

        static volatile boolean active;
        private final Work work;
        private int n;

        Job(Work work) {
            this.work = work;
        }

        @Scheduled(fixedDelay = 50, timeUnit = TimeUnit.MICROSECONDS)
        public void run() throws InterruptedException {
            if (active && done.getCount() > 0) {
                work.run(n++);
                done.countDown();
            } else {
                Thread.sleep(5);
            }
        }
    }

    @Component
    static class Listener {

        private final Work work;

        Listener(Work work) {
            this.work = work;
        }

        @KafkaListener(id = "bench", topics = "bench", autoStartup = "false")
        public void run(String message) {
            work.run(Integer.parseInt(message));
            done.countDown();
        }
    }

    @ActivityInterface
    public interface WorkActivity {
        @ActivityMethod
        void run(int n);
    }

    @WorkflowInterface
    public interface WorkWorkflow {
        @WorkflowMethod
        void run(int n);
    }

    public static class WorkWorkflowImpl implements WorkWorkflow {

        private final WorkActivity activity = Workflow.newActivityStub(WorkActivity.class,
                ActivityOptions.newBuilder().setStartToCloseTimeout(Duration.ofSeconds(30)).build());

        @Override
        public void run(int n) {
            activity.run(n);
        }
    }

    @Bean
    CommandLineRunner bench(Work work, AsyncWork async, KafkaTemplate<String, String> kafka,
                            KafkaListenerEndpointRegistry listeners, ObjectProvider<WorkerInterceptor> interceptors,
                            @Value("${bench.temporal}") String temporal, @Value("${bench.runs:3000}") int runs,
                            @Value("${bench.warm-up:2}") int warmUp, @Value("${bench.kinds}") List<String> kinds) {
        return args -> {
            WorkflowClient client = WorkflowClient.newInstance(WorkflowServiceStubs.newServiceStubs(
                    WorkflowServiceStubsOptions.newBuilder().setTarget(temporal).build()));
            WorkerFactory factory = WorkerFactory.newInstance(client, WorkerFactoryOptions.newBuilder()
                    .setWorkerInterceptors(interceptors.stream().toArray(WorkerInterceptor[]::new)).build());
            Worker worker = factory.newWorker("bench");
            worker.registerWorkflowImplementationTypes(WorkWorkflowImpl.class);
            worker.registerActivitiesImplementations((WorkActivity) n -> {
                work.run(n);
                done.countDown();
            });
            factory.start();
            listeners.getListenerContainer("bench").start();
            ExecutorService pool = Executors.newFixedThreadPool(4);
            for (String kind : kinds) {
                // the test server of Temporal is slow, so its runs are fewer
                int n = kind.equals("temporal") ? runs / 8 : runs;
                for (int round = 0; round <= warmUp; round++) {
                    done = new CountDownLatch(n);
                    long cpu = cpuNanos();
                    long start = System.nanoTime();
                    switch (kind) {
                        case "async" -> {
                            for (int i = 0; i < n; i++) {
                                async.run(i);
                            }
                        }
                        case "scheduled" -> Job.active = true;
                        case "kafka" -> {
                            for (int i = 0; i < n; i++) {
                                kafka.send("bench", String.valueOf(i));
                            }
                            kafka.flush();
                        }
                        case "temporal" -> {
                            for (int i = 0; i < n; i++) {
                                WorkflowClient.start(client.newWorkflowStub(WorkWorkflow.class,
                                        WorkflowOptions.newBuilder().setTaskQueue("bench").build())::run, i);
                            }
                        }
                        case "unnamed" -> {
                            for (int i = 0; i < n; i++) {
                                int id = i;
                                pool.execute(() -> {
                                    work.run(id);
                                    done.countDown();
                                });
                            }
                        }
                        default -> throw new IllegalArgumentException(kind);
                    }
                    if (!done.await(120, TimeUnit.SECONDS)) {
                        throw new IllegalStateException(kind + " did not finish: " + done.getCount() + " left");
                    }
                    long wall = System.nanoTime() - start;
                    cpu = cpuNanos() - cpu;
                    Job.active = false;
                    if (round == warmUp) {
                        System.out.printf("RESULT %s %.2f %.2f%n", kind, wall / 1e3 / n, cpu / 1e3 / n);
                    }
                }
            }
            pool.shutdown();
            factory.shutdownNow();
        };
    }

    private static long cpuNanos() {
        return ((com.sun.management.OperatingSystemMXBean) ManagementFactory.getOperatingSystemMXBean())
                .getProcessCpuTime();
    }
}
