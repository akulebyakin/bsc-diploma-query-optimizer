package io.github.akulebyakin.qopt.platform.security;

import java.util.Arrays;
import java.util.Collection;
import java.util.Locale;
import java.util.stream.Collectors;

import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.userdetails.User;

/**
 * A signed-in platform user (row of {@code user_account}). The user name is the e-mail address in lower case;
 * {@link #id()} is written to {@code qopt.current_user_id} at the start of every transaction made for this user.
 */
public class PlatformUser extends User {

    private final long id;
    private final String fullName;

    public PlatformUser(long id, String email, String passwordHash, boolean active,
                        Collection<? extends GrantedAuthority> authorities, String fullName) {
        super(email, passwordHash, active, true, true, true, authorities);
        this.id = id;
        this.fullName = fullName == null ? "" : fullName.strip();
    }

    public long id() {
        return id;
    }

    /**
     * Name shown in the interface: initials only ("A. K."), so a screen shared in a meeting or a screenshot in a
     * report does not show the full name (UX specification 3.4). Falls back to the first letter of the e-mail.
     */
    public String maskedName() {
        String source = fullName.isEmpty() ? getUsername() : fullName;
        String initials = Arrays.stream(source.split("[\\s@.]+"))
                .filter(part -> !part.isBlank())
                .limit(fullName.isEmpty() ? 1 : 3)
                .map(part -> part.substring(0, 1).toUpperCase(Locale.ROOT) + ".")
                .collect(Collectors.joining(" "));
        return initials.isEmpty() ? "?" : initials;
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
