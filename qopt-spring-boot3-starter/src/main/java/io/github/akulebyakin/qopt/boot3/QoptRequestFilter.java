package io.github.akulebyakin.qopt.boot3;

import io.github.akulebyakin.qopt.collector.Collector;
import io.github.akulebyakin.qopt.collector.RequestContext;
import io.github.akulebyakin.qopt.collector.Sampler;
import io.github.akulebyakin.qopt.protocol.RequestEvent;
import io.github.akulebyakin.qopt.protocol.RunOutcome;
import jakarta.servlet.AsyncEvent;
import jakarta.servlet.AsyncListener;
import jakarta.servlet.Filter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletRequest;
import jakarta.servlet.ServletResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;
import java.util.function.Supplier;
import org.springframework.core.Ordered;

/**
 * Opens a {@link RequestContext} for each HTTP request, so that statements are grouped by request, and reports the
 * time of the finished request (ADR 0076). An asynchronous request is finished when its response is complete; an
 * event stream is not reported, because its time is the time the client stayed connected. Runs first in the
 * filter chain so that statements of later filters (e.g. security) are included. Exceptions of the application pass
 * through unchanged; only the collector's own calls are guarded (NFR6).
 */
public class QoptRequestFilter implements Filter, Ordered {

    private final Sampler sampler;
    private final Supplier<Collector> collector;

    /** @param collector the collector, or null from the supplier while collection is off */
    public QoptRequestFilter(Sampler sampler, Supplier<Collector> collector) {
        this.sampler = sampler;
        this.collector = collector;
    }

    @Override
    public void doFilter(ServletRequest request, ServletResponse response, FilterChain chain)
            throws IOException, ServletException {
        boolean opened = false;
        try {
            if (request instanceof HttpServletRequest http && !RequestContext.isActive()) {
                RequestContext.begin(http.getMethod(), sample(http));
                opened = true;
            }
        } catch (RuntimeException e) {
            // collection for this request is skipped
        }
        boolean returned = false;
        try {
            chain.doFilter(request, response);
            returned = true;
        } finally {
            if (opened) {
                finish(request, response, !returned);
            }
        }
    }

    private void finish(ServletRequest request, ServletResponse response, boolean threw) {
        Supplier<RequestEvent> measurement = RequestContext.detach();
        try {
            if (request.isAsyncStarted()) {
                request.getAsyncContext().addListener(new Completion(error -> report(measurement, response, error)));
            } else {
                report(measurement, response, threw);
            }
        } catch (RuntimeException e) {
            // the request is not reported, e.g. because its asynchronous part has completed meanwhile
        }
    }

    private void report(Supplier<RequestEvent> measurement, ServletResponse response, boolean threw) {
        String contentType = response.getContentType();
        if (contentType != null && contentType.toLowerCase(Locale.ROOT).startsWith("text/event-stream")) {
            return;
        }
        Collector target = collector.get();
        if (target != null) {
            RequestEvent event = measurement.get();
            target.record(event != null && target.reportsOutcomes() && response instanceof HttpServletResponse http
                    ? event.withOutcome(outcome(http.getStatus(), threw)) : event);
        }
    }

    /** The container answers an exception that leaves the filters with 500, but only after this filter (ADR 0113). */
    private static RunOutcome outcome(int status, boolean threw) {
        int sent = threw && status < 400 ? HttpServletResponse.SC_INTERNAL_SERVER_ERROR : status;
        return new RunOutcome(sent >= 500, sent, null, null);
    }

    /** Runs the action once when the asynchronous request completes, also after a timeout or an error. */
    private static final class Completion implements AsyncListener {

        private final Consumer<Boolean> action;
        private final AtomicBoolean done = new AtomicBoolean();
        private volatile boolean error;

        Completion(Consumer<Boolean> action) {
            this.action = action;
        }

        @Override
        public void onComplete(AsyncEvent event) {
            if (done.compareAndSet(false, true)) {
                try {
                    action.accept(error);
                } catch (RuntimeException e) {
                    // the request is not reported
                }
            }
        }

        @Override
        public void onTimeout(AsyncEvent event) {
            // onComplete follows
        }

        @Override
        public void onError(AsyncEvent event) {
            error = true; // onComplete follows
        }

        @Override
        public void onStartAsync(AsyncEvent event) {
            // a new asynchronous cycle drops the listeners of the previous one
            event.getAsyncContext().addListener(this);
        }
    }

    private boolean sample(HttpServletRequest http) {
        try {
            Collector target = collector.get();
            return (target == null || target.samplesRequest()) && sampler.sample(http.getMethod(), http.getRequestURI());
        } catch (RuntimeException e) {
            return false;
        }
    }

    @Override
    public int getOrder() {
        return Ordered.HIGHEST_PRECEDENCE;
    }
}
