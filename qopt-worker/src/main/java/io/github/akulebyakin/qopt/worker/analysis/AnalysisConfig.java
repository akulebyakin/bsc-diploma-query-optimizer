package io.github.akulebyakin.qopt.worker.analysis;

import io.github.akulebyakin.qopt.worker.analysis.checks.CheckProperties;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

@Configuration
@EnableConfigurationProperties({AnalysisProperties.class, CheckProperties.class})
public class AnalysisConfig {
}
