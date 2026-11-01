# qopt-spring-boot3-starter

Auto-configuration of the collector for Spring Boot 3.x (tested with 3.5.16) applications (ADR 0008). Thin layer over `qopt-collector-core`.

## Use
Add the dependency `io.github.akulebyakin.qopt:qopt-spring-boot3-starter` and set the properties below. No source change is needed (US1.1).

## Properties
| Property | Default | Meaning |
|---|---|---|
| `qopt.enabled` | `false` | Turns collection on. |
| `qopt.token` | none | Project token from the platform (US7.1). |
| `qopt.collector-url` | none | Base URL of the platform, e.g. `http://localhost:8080`. |
| `qopt.app-packages` | auto-configuration packages (package of `@SpringBootApplication`) | Packages used for code location (US1.2). |
| `qopt.app-name` | `spring.application.name` | Application name in batches. |
| `qopt.queue-capacity` | `10000` | Events waiting to be sent; more are dropped and counted. |
| `qopt.batch-size` | `500` | Maximum events per batch. |
| `qopt.flush-interval` | `5s` | Maximum wait of an event before its batch is sent. |
| `qopt.connect-timeout` | `2s` | HTTP connect timeout. |
| `qopt.request-timeout` | `5s` | HTTP request timeout. |

## What is registered
- A `BeanPostProcessor` that wraps every `DataSource` bean with the collecting proxy, never twice.
- A `Sampler` bean (`Sampler.ALWAYS`) unless the application defines one.
- Servlet applications only: a filter (highest precedence) that opens the request context, and an MVC `HandlerInterceptor` that records the matched route pattern. Non-web applications start without servlet or MVC classes.
- Registration: `META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports`.

An invalid configuration (missing token or URL, non-HTTP URL) is logged as a warning and leaves the application running without collection (NFR6).

## Limitations
- Servlet stack with Spring MVC only; WebFlux is not supported. Requests without a matched MVC route report `METHOD [unmatched]`.
- The wrapped bean is a `ProxyDataSource`; code that injects the concrete pool class (e.g. `HikariDataSource`) instead of `DataSource` must use `unwrap`.

## Tests
- `QoptAutoConfigurationTest` (no Docker): disabled by default, non-web start with and without servlet classes, web beans, invalid configuration, no double wrapping.
- `QoptStarterIT` (Docker, `postgres:18.0`): a minimal Boot 3 application with a REST controller and `JdbcTemplate` sends batches to a JDK `HttpServer` stub; checks endpoint pattern, request id grouping, class and method, success flag, absence of marker values and arrival within the flush interval.
