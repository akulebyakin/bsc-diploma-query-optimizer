package io.github.akulebyakin.qopt.platform.security;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

// "test-only-password" below is a test-only value, not a real credential
class DatabaseCredentialsCheckTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withUserConfiguration(DatabaseCredentialsCheck.class);

    @Test
    void startupFailsWithoutApplicationPassword() {
        runner.withPropertyValues("spring.flyway.password=test-only-password")
                .run(context -> assertThat(context).hasFailed()
                        .getFailure().hasMessageContaining("QOPT_DB_APP_PASSWORD must be set"));
    }

    @Test
    void startupFailsWithBlankApplicationPassword() {
        runner.withPropertyValues("spring.datasource.password= ", "spring.flyway.password=test-only-password")
                .run(context -> assertThat(context).hasFailed()
                        .getFailure().hasMessageContaining("QOPT_DB_APP_PASSWORD must be set"));
    }

    @Test
    void startupFailsWithoutMigrationPassword() {
        runner.withPropertyValues("spring.datasource.password=test-only-password")
                .run(context -> assertThat(context).hasFailed()
                        .getFailure().hasMessageContaining("QOPT_DB_ADMIN_PASSWORD must be set"));
    }

    @Test
    void startsWithBothPasswords() {
        runner.withPropertyValues("spring.datasource.password=test-only-password",
                        "spring.flyway.password=test-only-password")
                .run(context -> assertThat(context).hasNotFailed());
    }
}
