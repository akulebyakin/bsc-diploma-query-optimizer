package io.github.akulebyakin.qopt.platform.web;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;

/**
 * Marks a controller of the retired Thymeleaf and htmx interface (ADR 0011). The single user interface is the React
 * application {@code qopt-web}; these pages are served only with {@code qopt.web.server-pages.enabled=true}
 * (default false). They stay in the code until the platform implements the JSON API of {@code docs/api/openapi.yaml},
 * because their tests still check analysis and verification behaviour end to end; they are deleted with that work.
 */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@Documented
@ConditionalOnProperty(prefix = "qopt.web.server-pages", name = "enabled", havingValue = "true")
public @interface ServerPages {
}
