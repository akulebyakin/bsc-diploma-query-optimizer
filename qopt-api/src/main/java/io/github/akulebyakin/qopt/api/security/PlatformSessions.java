package io.github.akulebyakin.qopt.api.security;

import org.springframework.session.FindByIndexNameSessionRepository;
import org.springframework.session.Session;
import org.springframework.stereotype.Component;

/**
 * Ends the browser sessions of an account (Spring Session's index by principal name, which is the account id; see
 * {@link PlatformOidcUser#getName()}). For user administration (B8): a deactivated account, or one whose roles
 * changed, must not keep a session with the old authorities.
 */
@Component
public class PlatformSessions {

    private final FindByIndexNameSessionRepository<? extends Session> sessions;

    public PlatformSessions(FindByIndexNameSessionRepository<? extends Session> sessions) {
        this.sessions = sessions;
    }

    /**
     * Deletes every session of the account.
     *
     * @return the number of sessions ended
     */
    public int endAll(long userId) {
        var found = sessions.findByPrincipalName(Long.toString(userId));
        found.keySet().forEach(sessions::deleteById);
        return found.size();
    }
}
