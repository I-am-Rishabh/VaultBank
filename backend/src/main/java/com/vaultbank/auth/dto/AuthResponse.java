package com.vaultbank.auth.dto;

import com.vaultbank.user.dto.UserResponse;
import java.time.Instant;

/**
 * Both tokens are returned in the body. The SPA keeps the access token in memory and the refresh
 * token in storage. The more hardened alternative is an HttpOnly cookie for the refresh token,
 * which keeps it away from XSS but then needs CSRF protection on /refresh.
 */
public record AuthResponse(
        String tokenType,
        String accessToken,
        Instant accessTokenExpiresAt,
        String refreshToken,
        Instant refreshTokenExpiresAt,
        UserResponse user) {
}
