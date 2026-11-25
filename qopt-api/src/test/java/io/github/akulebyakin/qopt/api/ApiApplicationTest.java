package io.github.akulebyakin.qopt.api;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class ApiApplicationTest {

    /** Without a database password the service refuses to start before it opens a connection. */
    @Test
    void mainStopsWithoutDatabasePassword() {
        assertThatThrownBy(() -> ApiApplication.main(new String[] {"--spring.datasource.password=",
                "--server.port=0", "--management.server.port=0", "--spring.main.banner-mode=off"}))
                .hasStackTraceContaining("QOPT_DB_API_PASSWORD");
    }
}
