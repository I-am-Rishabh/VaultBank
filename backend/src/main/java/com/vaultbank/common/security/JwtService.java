package com.vaultbank.common.security;

import com.vaultbank.user.Role;
import com.vaultbank.user.User;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;
import java.time.Clock;
import java.time.Instant;
import java.util.Date;
import java.util.UUID;
import javax.crypto.SecretKey;
import org.springframework.stereotype.Service;

/**
 * Issues and verifies <b>access tokens</b>: short-lived (15 min), stateless, HMAC-SHA256 signed JWTs.
 * <p>
 * Claims: sub = user id, email, role, iss, iat, exp, jti. The role is in the token so each
 * request is authorised without a DB query. The trade-off is that a role change or account
 * freeze takes effect within one access-token lifetime at most, which is why that lifetime is short.
 * <p>
 * Refresh tokens are NOT JWTs (see RefreshTokenService): they must be revocable,
 * so they live in the database anyway, and an opaque random string is simpler and safer.
 */
@Service
public class JwtService {

    private static final String CLAIM_EMAIL = "email";
    private static final String CLAIM_ROLE = "role";
    private static final long ALLOWED_CLOCK_SKEW_SECONDS = 30;

    private final JwtProperties properties;
    private final Clock clock;
    private final SecretKey signingKey;

    public JwtService(JwtProperties properties, Clock clock) {
        this.properties = properties;
        this.clock = clock;
        // `openssl rand -base64 64` wraps its output, so a pasted key often contains a line break (and a
        // stray CR from Windows editors). Whitespace is never part of base64: drop it rather than fail.
        byte[] keyBytes = Decoders.BASE64.decode(properties.secret().replaceAll("\\s", ""));
        if (keyBytes.length < 32) {
            throw new IllegalStateException(
                    "JWT_SECRET must be base64 of at least 256 bits (32 bytes); generate one with: openssl rand -base64 64");
        }
        this.signingKey = Keys.hmacShaKeyFor(keyBytes);
    }

    public AccessToken generateAccessToken(User user) {
        Instant now = clock.instant();
        Instant expiresAt = now.plus(properties.accessTokenTtl());
        String token = Jwts.builder()
                .id(UUID.randomUUID().toString())
                .issuer(properties.issuer())
                .subject(String.valueOf(user.getId()))
                .claim(CLAIM_EMAIL, user.getEmail())
                .claim(CLAIM_ROLE, user.getRole().name())
                .issuedAt(Date.from(now))
                .expiration(Date.from(expiresAt))
                .signWith(signingKey, Jwts.SIG.HS256)
                .compact();
        return new AccessToken(token, expiresAt);
    }

    /**
     * Verifies the signature, issuer and expiry, then rebuilds the principal.
     *
     * @throws io.jsonwebtoken.ExpiredJwtException if the token is past its exp
     * @throws JwtException                        for any other invalid token (bad signature, malformed, wrong issuer)
     */
    public AuthenticatedUser parseAccessToken(String token) {
        Claims claims = Jwts.parser()
                .verifyWith(signingKey)
                .requireIssuer(properties.issuer())
                .clock(() -> Date.from(clock.instant()))
                .clockSkewSeconds(ALLOWED_CLOCK_SKEW_SECONDS)
                .build()
                .parseSignedClaims(token)
                .getPayload();
        try {
            return new AuthenticatedUser(
                    Long.valueOf(claims.getSubject()),
                    claims.get(CLAIM_EMAIL, String.class),
                    Role.valueOf(claims.get(CLAIM_ROLE, String.class)));
        } catch (RuntimeException e) {
            // Correctly signed but missing or garbled claims: treat it as invalid, not as a 500
            throw new JwtException("Access token has invalid claims", e);
        }
    }

    public record AccessToken(String value, Instant expiresAt) {
    }
}
