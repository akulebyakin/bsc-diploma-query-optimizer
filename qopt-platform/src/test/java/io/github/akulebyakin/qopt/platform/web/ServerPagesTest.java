package io.github.akulebyakin.qopt.platform.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import org.junit.jupiter.api.Test;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.core.env.PropertySource;
import org.springframework.core.io.ClassPathResource;

/** ADR 0011: the Thymeleaf pages are retired; they are served only when switched on explicitly. */
class ServerPagesTest {

    @ServerPages
    static class Page {
    }

    private final ApplicationContextRunner runner = new ApplicationContextRunner().withBean(Page.class);

    @Test
    void pagesAreNotServedWithoutTheSwitch() {
        runner.run(context -> assertThat(context).doesNotHaveBean(Page.class));
    }

    @Test
    void pagesAreNotServedWhenTheSwitchIsOff() {
        runner.withPropertyValues("qopt.web.server-pages.enabled=false")
            .run(context -> assertThat(context).doesNotHaveBean(Page.class));
    }

    @Test
    void pagesAreServedOnlyWhenSwitchedOn() {
        runner.withPropertyValues("qopt.web.server-pages.enabled=true")
            .run(context -> assertThat(context).hasSingleBean(Page.class));
    }

    @Test
    void theApplicationTurnsThemOffByDefault() throws IOException {
        PropertySource<?> yaml = new YamlPropertySourceLoader()
            .load("main", new ClassPathResource("application.yml")).get(0);
        assertThat(yaml.getProperty("qopt.web.server-pages.enabled")).isEqualTo("${QOPT_WEB_SERVER_PAGES_ENABLED:false}");
    }
}
