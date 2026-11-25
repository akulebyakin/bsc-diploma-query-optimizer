package io.github.akulebyakin.qopt.api.security;

import io.github.akulebyakin.qopt.api.user.service.AccountRefusal;
import io.github.akulebyakin.qopt.api.user.service.AccountSignIn;
import io.github.akulebyakin.qopt.api.user.service.IdentityClaims;
import io.github.akulebyakin.qopt.api.user.service.SignedInAccount;
import io.github.akulebyakin.qopt.commons.error.ErrorCode;

import org.springframework.core.convert.converter.Converter;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Component;

/**
 * Bearer sign-in of the experiment scripts (ADR 0019). Spring Security has verified signature, issuer and lifetime;
 * this converter accepts only tokens issued to the script client (claim {@code azp}), maps the subject (the client's
 * service-account user) to its platform account with {@link AccountSignIn} and grants the authorities of its roles
 * plus {@link Roles#SCRIPT_CLIENT}. Tokens of other clients and refused accounts end in {@link AccountRefusedException}.
 */
@Component
public class PlatformJwtConverter implements Converter<Jwt, AbstractAuthenticationToken> {

    /** Authorized party: the client the token was issued to. */
    static final String AUTHORIZED_PARTY = "azp";

    private final AccountSignIn signIn;
    private final SecurityProperties.Scripts scripts;

    public PlatformJwtConverter(AccountSignIn signIn, SecurityProperties properties) {
        this.signIn = signIn;
        this.scripts = properties.scripts();
    }

    @Override
    public AbstractAuthenticationToken convert(Jwt jwt) {
        if (!scripts.clientId().equals(jwt.getClaimAsString(AUTHORIZED_PARTY))) {
            throw new AccountRefusedException(ErrorCode.UNAUTHENTICATED, "token not issued to the script client",
                    null);
        }
        IdentityClaims claims = PlatformAuthorities.claims(jwt.getSubject(), jwt.getClaimAsString("email"),
                jwt.getClaimAsBoolean("email_verified"));
        if (claims == null) {
            throw new AccountRefusedException(ErrorCode.UNAUTHENTICATED, "subject is not a Keycloak user id", null);
        }
        SignedInAccount account;
        try {
            account = signIn.signIn(claims, scripts.accountEmail(), jwt.getIssuedAt());
        } catch (AccountRefusal refusal) {
            throw new AccountRefusedException(refusal.code(), refusal.getMessage(), refusal);
        }
        return new PlatformJwtAuthentication(jwt, PlatformAuthorities.of(account, Roles.SCRIPT_CLIENT), account.id());
    }
}
