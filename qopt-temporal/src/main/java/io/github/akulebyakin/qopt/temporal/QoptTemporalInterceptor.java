package io.github.akulebyakin.qopt.temporal;

import io.github.akulebyakin.qopt.collector.BackgroundRuns;
import io.github.akulebyakin.qopt.collector.WorkKind;
import io.temporal.activity.ActivityExecutionContext;
import io.temporal.activity.ActivityInfo;
import io.temporal.common.interceptors.ActivityInboundCallsInterceptor;
import io.temporal.common.interceptors.ActivityInboundCallsInterceptorBase;
import io.temporal.common.interceptors.WorkerInterceptor;
import io.temporal.common.interceptors.WorkerInterceptorBase;
import io.temporal.common.interceptors.WorkflowInboundCallsInterceptor;
import io.temporal.common.interceptors.WorkflowInboundCallsInterceptorBase;
import io.temporal.common.interceptors.WorkflowOutboundCallsInterceptor;
import io.temporal.worker.WorkerFactoryOptions;
import io.temporal.workflow.Workflow;
import java.util.Arrays;
import java.util.concurrent.TimeUnit;

/**
 * Makes every attempt of a Temporal activity, local ones included, a run of background work (ADR 0086) with the name
 * {@code <workflow type>/<activity type>}. Workflow code is replayed and must not run SQL, so it gets no run; SQL that
 * another interceptor runs on its thread is named {@code OTHER Workflow <workflow type>} (ADR 0098). The workflow id is
 * not reported, because it often holds a business number.
 */
public class QoptTemporalInterceptor extends WorkerInterceptorBase {

    private final BackgroundRuns runs;

    public QoptTemporalInterceptor(BackgroundRuns runs) {
        this.runs = runs;
    }

    /**
     * Adds the interceptor to the options of an application that builds its {@code WorkerFactory} itself. The
     * interceptors that are already set stay, and this one is never added twice; {@code setWorkerInterceptors} alone would replace them.
     */
    public WorkerFactoryOptions addTo(WorkerFactoryOptions options) {
        return addTo(WorkerFactoryOptions.newBuilder(options)).build();
    }

    WorkerFactoryOptions.Builder addTo(WorkerFactoryOptions.Builder options) {
        WorkerInterceptor[] existing = options.build().getWorkerInterceptors();
        if (isIn(existing)) {
            return options;
        }
        WorkerInterceptor[] all = existing == null ? new WorkerInterceptor[1]
                : Arrays.copyOf(existing, existing.length + 1);
        all[all.length - 1] = this;
        return options.setWorkerInterceptors(all);
    }

    static boolean isIn(WorkerInterceptor[] interceptors) {
        return interceptors != null
                && Arrays.stream(interceptors).anyMatch(QoptTemporalInterceptor.class::isInstance);
    }

    @Override
    public ActivityInboundCallsInterceptor interceptActivity(ActivityInboundCallsInterceptor next) {
        return new ActivityRuns(next, runs);
    }

    @Override
    public WorkflowInboundCallsInterceptor interceptWorkflow(WorkflowInboundCallsInterceptor next) {
        return new WorkflowThread(next);
    }

    /** Names the thread for the calls in which other interceptors run code. */
    private static final class WorkflowThread extends WorkflowInboundCallsInterceptorBase {

        private String name = "Workflow";

        WorkflowThread(WorkflowInboundCallsInterceptor next) {
            super(next);
        }

        @Override
        public void init(WorkflowOutboundCallsInterceptor outboundCalls) {
            try {
                name = "Workflow " + Workflow.getInfo().getWorkflowType();
            } catch (RuntimeException e) {
                // the SQL is named without the type
            }
            super.init(outboundCalls);
        }

        @Override
        public WorkflowOutput execute(WorkflowInput input) {
            try (BackgroundRuns.Run named = BackgroundRuns.named(name)) {
                return super.execute(input);
            }
        }

        @Override
        public void handleSignal(SignalInput input) {
            try (BackgroundRuns.Run named = BackgroundRuns.named(name)) {
                super.handleSignal(input);
            }
        }

        @Override
        public QueryOutput handleQuery(QueryInput input) {
            try (BackgroundRuns.Run named = BackgroundRuns.named(name)) {
                return super.handleQuery(input);
            }
        }

        @Override
        public UpdateOutput executeUpdate(UpdateInput input) {
            try (BackgroundRuns.Run named = BackgroundRuns.named(name)) {
                return super.executeUpdate(input);
            }
        }
    }

    private static final class ActivityRuns extends ActivityInboundCallsInterceptorBase {

        private final ActivityInboundCallsInterceptor next;
        private final BackgroundRuns runs;
        private String name = "unknown";
        private Integer attempt;
        private Long waitedNanos;

        ActivityRuns(ActivityInboundCallsInterceptor next, BackgroundRuns runs) {
            super(next);
            this.next = next;
            this.runs = runs;
        }

        @Override
        public void init(ActivityExecutionContext context) {
            try {
                ActivityInfo info = context.getInfo();
                name = info.getWorkflowType() + "/" + info.getActivityType();
                attempt = info.getAttempt() < 1 ? null : info.getAttempt();
                // both times are of the Temporal server; a local activity waits in no task queue
                waitedNanos = info.isLocal() ? null : TimeUnit.MILLISECONDS.toNanos(
                        Math.max(0, info.getStartedTimestamp() - info.getCurrentAttemptScheduledTimestamp()));
            } catch (RuntimeException e) {
                // the activity runs without a name
            }
            super.init(context);
        }

        @Override
        public ActivityOutput execute(ActivityInput input) {
            try (BackgroundRuns.Run run = runs.start(WorkKind.ACTIVITY, name, attempt, waitedNanos)) {
                try {
                    return next.execute(input);
                } catch (Throwable e) {
                    run.failed();
                    throw e;
                }
            } catch (Throwable e) {
                StackTraces.withoutOwnFrames(e);
                throw e;
            }
        }
    }
}
