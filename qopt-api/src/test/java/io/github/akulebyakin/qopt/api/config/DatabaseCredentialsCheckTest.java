package io.github.akulebyakin.qopt.api.config;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.mock.env.MockEnvironment;

class DatabaseCredentialsCheckTest {

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = "  ")
    void startUpStopsWithoutAPassword(String password) {
        MockEnvironment environment = new MockEnvironment();
        if (password != null) {
            environment.setProperty("spring.datasource.password", password);
        }
        DatabaseCredentialsCheck check = new DatabaseCredentialsCheck();
        check.setEnvironment(environment);

        assertThatThrownBy(() -> check.postProcessBeanFactory(new DefaultListableBeanFactory()))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("QOPT_DB_API_PASSWORD");
    }

    @Test
    void passwordSetMeansNoComplaint() {
        DatabaseCredentialsCheck check = new DatabaseCredentialsCheck();
        check.setEnvironment(new MockEnvironment().withProperty("spring.datasource.password", "x"));

        assertThatCode(() -> check.postProcessBeanFactory(new DefaultListableBeanFactory())).doesNotThrowAnyException();
    }
}
