package io.github.akulebyakin.qopt.commons.observability;

import java.io.IOException;

import io.micrometer.tracing.Tracer;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Writes the trace ID of the request into the {@value TraceReferences#TRACE_ID_HEADER} response header (ADR 0023), so
 * that a client, a load test or a user's error report leads to the log lines of the same request. Registered after
 * Spring Boot's server observation filter, which opens the span, and before Spring Security, so that refused requests
 * carry the header too. The header is set before the chain runs because a committed response takes no more headers.
 */
public class TraceIdResponseHeaderFilter extends OncePerRequestFilter {

    private final ObjectProvider<Tracer> tracer;

    public TraceIdResponseHeaderFilter(ObjectProvider<Tracer> tracer) {
        this.tracer = tracer;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        TraceReferences.currentTraceId(tracer.getIfAvailable())
                .ifPresent(traceId -> response.setHeader(TraceReferences.TRACE_ID_HEADER, traceId));
        chain.doFilter(request, response);
    }
}
