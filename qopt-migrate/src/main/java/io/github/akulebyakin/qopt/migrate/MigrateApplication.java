package io.github.akulebyakin.qopt.migrate;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;

/**
 * Migration job (ADR 0017): Spring Boot's Flyway integration migrates the platform database as {@code app_admin}
 * while the context starts; the job then exits. Exit code 0 means the schema is current; a failed migration ends the
 * process with a non-zero code, so that the services that depend on the job do not start.
 * <p>
 * The configuration file is {@code qopt-migrate.yml}, not {@code application.yml}, because {@code qopt-platform} has
 * this module on its classpath until step B11 and keeps its own {@code application.yml}.
 */
@SpringBootApplication
public class MigrateApplication {

    /** Name of the configuration file of the job (without extension). */
    static final String CONFIG_NAME = "qopt-migrate";

    public static void main(String[] args) {
        System.exit(run(args));
    }

    /** Runs the migrations and returns the exit code; Flyway errors are thrown. */
    public static int run(String... args) {
        ConfigurableApplicationContext context = new SpringApplicationBuilder(MigrateApplication.class)
                .web(WebApplicationType.NONE)
                .properties("spring.config.name=" + CONFIG_NAME)
                .run(args);
        return SpringApplication.exit(context);
    }
}
