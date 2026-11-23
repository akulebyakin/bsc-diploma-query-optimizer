package io.github.akulebyakin.qopt.platform.security;

import java.util.Collection;

import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.userdetails.User;

/**
 * A signed-in platform user (row of {@code user_account}). The user name is the e-mail address in lower case;
 * {@link #id()} is written to {@code qopt.current_user_id} at the start of every transaction made for this user.
 */
public class PlatformUser extends User {

    private final long id;

    public PlatformUser(long id, String email, String passwordHash, boolean active,
                        Collection<? extends GrantedAuthority> authorities) {
        super(email, passwordHash, active, true, true, true, authorities);
        this.id = id;
    }

    public long id() {
        return id;
    }

    @Override
    public boolean equals(Object other) {
        return super.equals(other);
    }

    @Override
    public int hashCode() {
        return super.hashCode();
    }
}
