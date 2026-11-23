package io.github.akulebyakin.qopt.platform.security;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.crypto.password.PasswordEncoder;

// "secret" below is a test-only value, not a real credential
class AdminUserConfigTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withUserConfiguration(AdminUserConfig.class);

    @Test
    void startupFailsWithoutPassword() {
        runner.withPropertyValues("qopt.admin.user=admin")
                .run(context -> assertThat(context).hasFailed()
                        .getFailure().rootCause().hasMessageContaining("QOPT_ADMIN_PASSWORD must be set"));
    }

    @Test
    void startupFailsWithBlankPassword() {
        runner.withPropertyValues("qopt.admin.user=admin", "qopt.admin.password=  ")
                .run(context -> assertThat(context).hasFailed()
                        .getFailure().rootCause().hasMessageContaining("QOPT_ADMIN_PASSWORD must be set"));
    }

    @Test
    void startupFailsWithBlankUser() {
        runner.withPropertyValues("qopt.admin.user=", "qopt.admin.password=secret")
                .run(context -> assertThat(context).hasFailed()
                        .getFailure().rootCause().hasMessageContaining("QOPT_ADMIN_USER must be set"));
    }

    @Test
    void configuredAdministratorHasEncodedPassword() {
        runner.withPropertyValues("qopt.admin.user=admin", "qopt.admin.password=secret")
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    UserDetails admin = context.getBean(UserDetailsService.class).loadUserByUsername("admin");
                    assertThat(admin.getPassword()).startsWith("{bcrypt}");
                    assertThat(context.getBean(PasswordEncoder.class).matches("secret", admin.getPassword())).isTrue();
                    assertThat(admin.getAuthorities()).extracting(Object::toString).containsExactly("ROLE_ADMIN");
                });
    }
}
