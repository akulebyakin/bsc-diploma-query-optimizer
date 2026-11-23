package io.github.akulebyakin.qopt.platform.security;

import io.github.akulebyakin.qopt.platform.web.ErrorPageRenderer;
import io.github.akulebyakin.qopt.platform.web.Labels;
import io.github.akulebyakin.qopt.platform.web.ShellFactory;
import io.github.akulebyakin.qopt.platform.web.WebErrorResolver;
import io.github.akulebyakin.qopt.platform.web.WebErrorViewResolver;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Import;

/**
 * Beans a {@code @WebMvcTest} slice needs besides the controllers: the security configuration, the app shell, the
 * system error pages (SCR-14) and the test users. The slice does not pick up plain components on its own.
 */
@TestConfiguration
@Import({SecurityConfig.class, ShellFactory.class, Labels.class, ErrorPageRenderer.class, WebErrorResolver.class,
        WebErrorViewResolver.class, TestPlatformUsers.class})
public class WebSliceSupport {
}
