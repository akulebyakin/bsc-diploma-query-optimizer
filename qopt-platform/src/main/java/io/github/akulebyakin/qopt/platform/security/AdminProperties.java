package io.github.akulebyakin.qopt.platform.security;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * The single MVP administrator (ADR 0007), from {@code QOPT_ADMIN_USER} and {@code QOPT_ADMIN_PASSWORD}.
 * There is no default password; the platform does not start without one.
 */
@ConfigurationProperties("qopt.admin")
public record AdminProperties(String user, String password) {
}
