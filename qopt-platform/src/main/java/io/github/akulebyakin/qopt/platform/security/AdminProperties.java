package io.github.akulebyakin.qopt.platform.security;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * The first administrator, from {@code QOPT_ADMIN_USER} (an e-mail address) and {@code QOPT_ADMIN_PASSWORD}; created
 * in {@code user_account} when no active administrator exists. There is no default password; the platform does not
 * start without one.
 *
 * @param createIfMissing also create the configured user when other administrators exist but no user with this
 *                        e-mail does (profile "demo": its seed administrator has an unknown password)
 */
@ConfigurationProperties("qopt.admin")
public record AdminProperties(String user, String password, boolean createIfMissing) {
}
