package com.splitexpense.gateway.security;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jws;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;

/**
 * Verifies the shared SplitExpense JWT signing key. Every service on the platform
 * (auth, group, expense, notification) trusts the same {@code splitexpense.jwt.secret},
 * so a token minted by auth-service verifies here with no network call back to it.
 *
 * <p>Only signature and expiry are checked here — issuer/claim-level checks are
 * each service's own concern. This is deliberately a fast edge check, not a full
 * authorization decision; see the class Javadoc on
 * {@link com.splitexpense.gateway.filter.JwtAuthenticationGlobalFilter} for why every
 * service still validates independently.
 */
@Component
public class JwtValidator {

    /** Claim carrying the authenticated user's surrogate id, set by auth-service. */
    public static final String CLAIM_USER_ID = "uid";

    /** HS256 requires a key of at least 256 bits; jjwt rejects anything shorter. */
    private static final int MINIMUM_SECRET_BYTES = 32;

    private final SecretKey signingKey;

    public JwtValidator(@Value("${splitexpense.jwt.secret}") String secret) {
        byte[] secretBytes = secret.getBytes(StandardCharsets.UTF_8);
        if (secretBytes.length < MINIMUM_SECRET_BYTES) {
            throw new IllegalArgumentException(
                    "splitexpense.jwt.secret must be at least " + MINIMUM_SECRET_BYTES + " bytes for HS256 signing");
        }
        this.signingKey = Keys.hmacShaKeyFor(secretBytes);
    }

    /**
     * @param token compact JWT from the Authorization header
     * @return the verified claims
     * @throws io.jsonwebtoken.JwtException if the signature is invalid or the token is malformed/expired
     */
    public Jws<Claims> validate(String token) {
        return Jwts.parser()
                .verifyWith(signingKey)
                .build()
                .parseSignedClaims(token);
    }
}
