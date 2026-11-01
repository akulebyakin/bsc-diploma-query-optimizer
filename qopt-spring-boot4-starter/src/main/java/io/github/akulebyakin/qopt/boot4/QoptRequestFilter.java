package io.github.akulebyakin.qopt.boot4;

import io.github.akulebyakin.qopt.collector.RequestContext;
import io.github.akulebyakin.qopt.collector.Sampler;
import jakarta.servlet.Filter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletRequest;
import jakarta.servlet.ServletResponse;
import jakarta.servlet.http.HttpServletRequest;
import java.io.IOException;
import org.springframework.core.Ordered;

/**
 * Opens a {@link RequestContext} for each HTTP request, so that statements are grouped by request. Runs first in the
 * filter chain so that statements of later filters (e.g. security) are included. Exceptions of the application pass
 * through unchanged; only the collector's own calls are guarded (NFR6).
 */
public class QoptRequestFilter implements Filter, Ordered {

    private final Sampler sampler;

    public QoptRequestFilter(Sampler sampler) {
        this.sampler = sampler;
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
        try {
            chain.doFilter(request, response);
        } finally {
            if (opened) {
                RequestContext.end();
            }
        }
    }

    private boolean sample(HttpServletRequest http) {
        try {
            return sampler.sample(http.getMethod(), http.getRequestURI());
        } catch (RuntimeException e) {
            return false;
        }
    }

    @Override
    public int getOrder() {
        return Ordered.HIGHEST_PRECEDENCE;
    }
}
