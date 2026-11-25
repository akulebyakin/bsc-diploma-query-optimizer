package io.github.akulebyakin.qopt.api;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * {@code qopt-api}: the JSON API of the single page application and of the experiment scripts (ADR 0017). Reads and
 * writes the platform database through JPA (ADR 0016) as its own database role; the schema belongs to the
 * {@code qopt-migrate} job, Hibernate only validates it at start-up.
 */
@SpringBootApplication
public class ApiApplication {

    public static void main(String[] args) {
        SpringApplication.run(ApiApplication.class, args);
    }
}
