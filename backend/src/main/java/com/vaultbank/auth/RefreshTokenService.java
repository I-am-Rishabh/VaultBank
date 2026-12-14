package com.vaultbank.auth;

import com.vaultbank.audit.AuditAction;
import com.vaultbank.audit.AuditEntityType;
import com.vaultbank.audit.AuditEvent;
import com.vaultbank.audit.AuditService;
import com.vaultbank.common.exception.UnauthorizedException;
import com.vaultbank.common.security.JwtProperties;
import com.vaultbank.common.util.HashUtils;
import com.vaultbank.common.web.ClientInfo;
import com.vaultbank.user.User;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.util.Base64;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Refresh-token rotation with reuse detection (the OAuth 2.0 Security BCP pattern):
 * <ol>
 *   <li>Every successful refresh revokes the presented token and issues a new one in the same family.</li>
 *   <li>A legitimate client therefore never presents a revoked token. If one shows up, it was
 *       stolen and replayed (or the client is broken), so the whole family is revoked and both
 *       the attacker and the victim must log in again.</li>
 * </ol>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class RefreshTokenService {

    private static final int TOKEN_BYTES = 32; // 256 bits
    private static final SecureRandom RANDOM = new SecureRandom();

    private final RefreshTokenRepository repository;
    private final JwtProperties jwtProperties;
    private final Clock clock;
    private final AuditService auditService;

    @Transactional
    public IssuedRefreshToken issue(User user, UUID familyId, ClientInfo client) {
        byte[] bytes = new byte[TOKEN_BYTES];
        RANDOM.nextBytes(bytes);
        String rawToken = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        Instant expiresAt = clock.instant().plus(jwtProperties.refreshTokenTtl());

        repository.save(new RefreshToken(user, HashUtils.sha256Hex(rawToken), familyId, expiresAt,
                client.ipAddress(), client.userAgent()));
        return new IssuedRefreshToken(rawToken, expiresAt);
    }

    /**
     * {@code noRollbackFor}: when reuse is detected we revoke the family AND throw. Without this,
     * the exception would roll back the revocation, which is the very thing we need to persist.
     */
    @Transactional(noRollbackFor = UnauthorizedException.class)
    public Rotation rotate(String rawToken, ClientInfo client) {
        RefreshToken current = repository.findByTokenHashForUpdate(HashUtils.sha256Hex(rawToken))
                .orElseThrow(() -> new UnauthorizedException("Refresh token is invalid"));
        Instant now = clock.instant();

        // Checked first: disabling a user revokes all their tokens, and that must not look like token theft
        User user = current.getUser();
        if (!user.isEnabled()) {
            repository.revokeFamily(current.getFamilyId(), now);
            throw new UnauthorizedException("Account is disabled");
        }
        if (current.isRevoked()) {
            int revoked = repository.revokeFamily(current.getFamilyId(), now);
            log.warn("Refresh token reuse detected for user {} (family {}): revoked {} active token(s)",
                    current.getUser().getId(), current.getFamilyId(), revoked);
            auditService.record(AuditEvent.of(AuditAction.REFRESH_TOKEN_REUSE, AuditEntityType.USER, current.getUser().getId())
                    .details("Revoked token family " + current.getFamilyId() + " (" + revoked + " active token(s))"));
            throw new UnauthorizedException("Refresh token has been revoked; please log in again");
        }
        if (current.isExpired(now)) {
            throw new UnauthorizedException("Refresh token has expired; please log in again");
        }
        current.revoke(now);
        IssuedRefreshToken next = issue(user, current.getFamilyId(), client);
        return new Rotation(user, next);
    }

    /**
     * Logout: revokes the session's whole family. Unknown tokens are ignored, so logout is idempotent.
     * Returns the owner's id when the token was known, for the audit trail.
     */
    @Transactional
    public Optional<Long> revokeFamilyOf(String rawToken) {
        return repository.findByTokenHash(HashUtils.sha256Hex(rawToken)).map(token -> {
            repository.revokeFamily(token.getFamilyId(), clock.instant());
            return token.getUser().getId();
        });
    }

    /** "Log out of all devices"; also called when an admin disables a user. */
    @Transactional
    public int revokeAllForUser(Long userId) {
        return repository.revokeAllForUser(userId, clock.instant());
    }

    public record IssuedRefreshToken(String value, Instant expiresAt) {
    }

    public record Rotation(User user, IssuedRefreshToken refreshToken) {
    }
}
