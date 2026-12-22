package io.github.akulebyakin.qopt.api.error;

import java.net.URI;
import java.util.List;

import org.springframework.context.annotation.Configuration;
import org.springframework.http.ProblemDetail;
import org.springframework.web.ErrorResponse;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Sets the contract's member {@code instance} (the request path) on every problem a controller or
 * {@link ApiExceptionHandler} returns. Spring MVC did this itself until Spring Framework 7.1.
 */
@Configuration(proxyBeanMethods = false)
public class ProblemInstanceConfig implements WebMvcConfigurer {

    @Override
    public void addErrorResponseInterceptors(List<ErrorResponse.Interceptor> interceptors) {
        interceptors.add((problem, response) -> setInstance(problem));
    }

    private static void setInstance(ProblemDetail problem) {
        if (problem.getInstance() == null
                && RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attributes) {
            problem.setInstance(URI.create(attributes.getRequest().getRequestURI()));
        }
    }
}
