package io.github.akulebyakin.qopt.api.project.web;

import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/** Puts {@link ProjectAccessInterceptor} in front of every controller. */
@Configuration(proxyBeanMethods = false)
public class ProjectAccessConfig implements WebMvcConfigurer {

    private final ProjectAccessInterceptor interceptor;

    public ProjectAccessConfig(ProjectAccessInterceptor interceptor) {
        this.interceptor = interceptor;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(interceptor);
    }
}
