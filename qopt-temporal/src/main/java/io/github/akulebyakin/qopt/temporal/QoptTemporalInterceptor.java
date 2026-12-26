package io.github.akulebyakin.qopt.temporal;

import io.github.akulebyakin.qopt.collector.BackgroundRuns;
import io.github.akulebyakin.qopt.collector.WorkKind;
import io.temporal.activity.ActivityExecutionContext;
import io.temporal.activity.ActivityInfo;
import io.temporal.common.interceptors.ActivityInboundCallsInterceptor;
import io.temporal.common.interceptors.ActivityInboundCallsInterceptorBase;
import io.temporal.common.interceptors.WorkerInterceptor;
import io.temporal.common.interceptors.WorkerInterceptorBase;
import io.temporal.worker.WorkerFactoryOptions;
import java.util.Arrays;

/**
 * Makes every attempt of a Temporal activity, local ones included, a run of background work (ADR 0086) with the name
 * {@code <workflow type>/<activity type>}. Workflow code is not touched: it is replayed and must not run SQL. The
 * workflow id is not reported, because it often holds a business number.
 */
public class QoptTemporalInterceptor extends WorkerInterceptorBase {

    private final BackgroundRuns runs;

    public QoptTemporalInterceptor(BackgroundRuns runs) {
        this.runs = runs;
    }

    /**
     * Adds the interceptor to the options of an application that builds its {@code WorkerFactory} itself. The
     * interceptors that are already set stay; {@code setWorkerInterceptors} alone would replace them.
     */
    public WorkerFactoryOptions addTo(WorkerFactoryOptions options) {
        WorkerInterceptor[] existing = options.getWorkerInterceptors();
        WorkerInterceptor[] all = existing == null ? new WorkerInterceptor[1]
                : Arrays.copyOf(existing, existing.length + 1);
        all[all.length - 1] = this;
        return WorkerFactoryOptions.newBuilder(options).setWorkerInterceptors(all).build();
    }

    @Override
    public ActivityInboundCallsInterceptor interceptActivity(ActivityInboundCallsInterceptor next) {
        return new ActivityRuns(next, runs);
    }

    private static final class ActivityRuns extends ActivityInboundCallsInterceptorBase {

        private final BackgroundRuns runs;
        private String name = "unknown";

        ActivityRuns(ActivityInboundCallsInterceptor next, BackgroundRuns runs) {
            super(next);
            this.runs = runs;
        }

        @Override
        public void init(ActivityExecutionContext context) {
            try {
                ActivityInfo info = context.getInfo();
                name = info.getWorkflowType() + "/" + info.getActivityType();
            } catch (RuntimeException e) {
                // the activity runs without a name
            }
            super.init(context);
        }

        @Override
        public ActivityOutput execute(ActivityInput input) {
            try (BackgroundRuns.Run run = runs.start(WorkKind.ACTIVITY, name)) {
                return super.execute(input);
            }
        }
    }
}
