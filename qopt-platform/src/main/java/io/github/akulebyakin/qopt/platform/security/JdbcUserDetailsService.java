package io.github.akulebyakin.qopt.platform.security;

import java.util.List;

import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;

/**
 * Sign-in by e-mail, regardless of letter case, against {@code user_account} (US7.2). Inactive users are returned
 * as disabled, so Spring Security refuses them. Roles become authorities {@code ROLE_<code>}, e.g.
 * {@code ROLE_ADMINISTRATOR}.
 */
public class JdbcUserDetailsService implements UserDetailsService {

    private final UserAccountRepository users;

    public JdbcUserDetailsService(UserAccountRepository users) {
        this.users = users;
    }

    @Override
    public UserDetails loadUserByUsername(String email) {
        UserAccountRepository.UserAccount user = users.findByEmail(email)
                .orElseThrow(() -> new UsernameNotFoundException("unknown user"));
        List<SimpleGrantedAuthority> authorities = user.roles().stream()
                .map(role -> new SimpleGrantedAuthority("ROLE_" + role.name()))
                .toList();
        return new PlatformUser(user.id(), user.email().toLowerCase(java.util.Locale.ROOT), user.passwordHash(),
                user.active(), authorities, user.fullName());
    }
}
