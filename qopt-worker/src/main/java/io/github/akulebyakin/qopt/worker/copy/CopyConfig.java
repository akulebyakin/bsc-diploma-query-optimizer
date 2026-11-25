package io.github.akulebyakin.qopt.worker.copy;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

/** Binds the container settings of database copies. */
@Configuration
@EnableConfigurationProperties(CopyContainerProperties.class)
public class CopyConfig {
}
