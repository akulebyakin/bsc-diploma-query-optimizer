package io.github.akulebyakin.qopt.boot4;

import io.github.akulebyakin.qopt.collector.RequestContext;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.HandlerMapping;
import org.springframework.web.servlet.resource.ResourceHttpRequestHandler;

/** Copies the matched MVC route pattern (e.g. {@code /owners/{ownerId}}) into the {@link RequestContext}. */
public class QoptRouteInterceptor implements HandlerInterceptor {

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        try {
            if (handler instanceof ResourceHttpRequestHandler) {
                RequestContext.markStaticResource();
            }
            Object pattern = request.getAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE);
            if (pattern != null) {
                RequestContext.setRoutePattern(pattern.toString());
            }
        } catch (RuntimeException e) {
            // endpoint stays "[unmatched]"
        }
        return true;
    }
}
