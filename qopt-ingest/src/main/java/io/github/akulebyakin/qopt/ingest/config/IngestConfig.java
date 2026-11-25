package io.github.akulebyakin.qopt.ingest.config;

import java.time.Clock;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Beans shared by the ingest features. */
@Configuration(proxyBeanMethods = false)
public class IngestConfig {

    @Bean
    Clock clock() {
        return Clock.systemUTC();
    }
}
