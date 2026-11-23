package io.github.akulebyakin.qopt.platform.security;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

// "test-only-password" below is a test-only value, not a real credential
class DatabaseCredentialsCheckTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withUserConfiguration(DatabaseCredentialsCheck.class);

    @Test
    void startupFailsWithoutDatabasePassword() {
        runner.run(context -> assertThat(context).hasFailed()
                .getFailure().hasMessageContaining("QOPT_DB_PASSWORD must be set"));
    }

    @Test
    void startupFailsWithBlankDatabasePassword() {
        runner.withPropertyValues("spring.datasource.password= ")
                .run(context -> assertThat(context).hasFailed()
                        .getFailure().hasMessageContaining("QOPT_DB_PASSWORD must be set"));
    }

    @Test
    void startsWithDatabasePassword() {
        runner.withPropertyValues("spring.datasource.password=test-only-password")
                .run(context -> assertThat(context).hasNotFailed());
    }
}
