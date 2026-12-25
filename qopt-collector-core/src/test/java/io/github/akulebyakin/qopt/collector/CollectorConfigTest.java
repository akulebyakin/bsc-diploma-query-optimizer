package io.github.akulebyakin.qopt.collector;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.akulebyakin.qopt.protocol.TrafficSource;
import java.net.URI;
import java.util.List;
import org.junit.jupiter.api.Test;

class CollectorConfigTest {

    private static CollectorConfig config(String url, String token) {
        return CollectorConfig.of(URI.create(url), token, "app", List.of());
    }

    @Test
    void rejectsUserInformationWithoutEchoingIt() {
        assertThatThrownBy(() -> config("https://user:hunter2@platform.example", "t"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageNotContaining("hunter2").hasMessageNotContaining("user:");
    }

    @Test
    void rejectsMissingTokenAndNonHttpUrl() {
        assertThatThrownBy(() -> config("https://platform.example", null)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> config("https://platform.example", " ")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> config("ftp://platform.example", "t")).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void detectsTokenSentInClear() {
        assertThat(config("http://platform.example:8080", "t").sendsTokenInClear()).isTrue();
        assertThat(config("http://10.0.0.5", "t").sendsTokenInClear()).isTrue();
        assertThat(config("https://platform.example", "t").sendsTokenInClear()).isFalse();
        assertThat(config("http://localhost:8080", "t").sendsTokenInClear()).isFalse();
        assertThat(config("http://127.0.0.1:8080", "t").sendsTokenInClear()).isFalse();
        assertThat(config("http://[::1]:8080", "t").sendsTokenInClear()).isFalse();
    }

    @Test
    void recognisesATestFrameworkOnTheCallStack() {
        assertThat(config("https://platform.example", "t").source()).isEqualTo(TrafficSource.TESTS);
        assertThat(CollectorConfig.detectSource(new StackTraceElement[] {
            new StackTraceElement("org.springframework.boot.SpringApplication", "run", null, 1),
            new StackTraceElement("com.example.Application", "main", null, 1)})).isEqualTo(TrafficSource.APPLICATION);
    }

    @Test
    void aBlankVersionIsUnknownAndALongOneIsCut() {
        assertThat(config("https://platform.example", "t").appVersion()).isNull();
        assertThat(config("https://platform.example", "t").withAppVersion("  ").appVersion()).isNull();
        assertThat(config("https://platform.example", "t").withAppVersion(" 1.5.0 ").appVersion()).isEqualTo("1.5.0");
        assertThat(config("https://platform.example", "t").withAppVersion("x".repeat(101)).appVersion()).hasSize(100);
    }

    @Test
    void toStringLeavesOutTheToken() {
        assertThat(config("https://platform.example", "s3cr3t-token").toString()).doesNotContain("s3cr3t-token");
    }
}
