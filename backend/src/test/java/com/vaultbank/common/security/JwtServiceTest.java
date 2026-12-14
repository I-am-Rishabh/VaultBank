package com.vaultbank.common.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.vaultbank.user.Role;
import com.vaultbank.user.User;
import io.jsonwebtoken.ExpiredJwtException;
import io.jsonwebtoken.JwtException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Base64;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

class JwtServiceTest {

    private static final String SECRET = Base64.getEncoder()
            .encodeToString("0123456789abcdef0123456789abcdef0123456789".getBytes(StandardCharsets.UTF_8));
    private static final Instant NOW = Instant.parse("2026-03-01T10:00:00Z");

    private static JwtService serviceAt(Instant instant, String secret, String issuer) {
        JwtProperties props = new JwtProperties(secret, issuer, Duration.ofMinutes(15), Duration.ofDays(7));
        return new JwtService(props, Clock.fixed(instant, ZoneOffset.UTC));
    }

    private static JwtService serviceAt(Instant instant) {
        return serviceAt(instant, SECRET, "vaultbank");
    }

    private static User customer(long id) {
        User user = User.newCustomer("Asha", "asha@example.com", "9876543210", "ABCDE1234F",
                LocalDate.of(1990, 1, 1), BigDecimal.TEN, "hash");
        ReflectionTestUtils.setField(user, "id", id);
        return user;
    }

    @Test
    void issuedTokenRoundTripsToPrincipal() {
        JwtService jwt = serviceAt(NOW);
        JwtService.AccessToken token = jwt.generateAccessToken(customer(7L));

        assertThat(token.expiresAt()).isEqualTo(NOW.plus(Duration.ofMinutes(15)));
        assertThat(jwt.parseAccessToken(token.value()))
                .isEqualTo(new AuthenticatedUser(7L, "asha@example.com", Role.CUSTOMER));
    }

    @Test
    void tokenIsRejectedAfterExpiry() {
        String token = serviceAt(NOW).generateAccessToken(customer(1L)).value();

        // still valid inside the 30 s clock-skew allowance
        assertThat(serviceAt(NOW.plus(Duration.ofMinutes(15)).plusSeconds(20)).parseAccessToken(token)).isNotNull();
        assertThatThrownBy(() -> serviceAt(NOW.plus(Duration.ofMinutes(16))).parseAccessToken(token))
                .isInstanceOf(ExpiredJwtException.class);
    }

    @Test
    void forgedPayloadIsRejected() {
        // Privilege-escalation attempt: swap the payload for one claiming ADMIN, keep the old signature
        String[] parts = serviceAt(NOW).generateAccessToken(customer(1L)).value().split("\\.");
        String forgedPayload = Base64.getUrlEncoder().withoutPadding().encodeToString(
                ("{\"iss\":\"vaultbank\",\"sub\":\"1\",\"email\":\"asha@example.com\",\"role\":\"ADMIN\","
                        + "\"exp\":" + NOW.plusSeconds(600).getEpochSecond() + "}").getBytes(StandardCharsets.UTF_8));
        String forged = parts[0] + "." + forgedPayload + "." + parts[2];

        assertThatThrownBy(() -> serviceAt(NOW).parseAccessToken(forged)).isInstanceOf(JwtException.class);
    }

    @Test
    void tokenSignedWithAnotherKeyIsRejected() {
        String otherSecret = Base64.getEncoder()
                .encodeToString("another-secret-key-that-is-long-enough-123".getBytes(StandardCharsets.UTF_8));
        String token = serviceAt(NOW, otherSecret, "vaultbank").generateAccessToken(customer(1L)).value();

        assertThatThrownBy(() -> serviceAt(NOW).parseAccessToken(token)).isInstanceOf(JwtException.class);
    }

    @Test
    void tokenFromAnotherIssuerIsRejected() {
        String token = serviceAt(NOW, SECRET, "someone-else").generateAccessToken(customer(1L)).value();

        assertThatThrownBy(() -> serviceAt(NOW).parseAccessToken(token)).isInstanceOf(JwtException.class);
    }

    @Test
    void garbageIsRejected() {
        assertThatThrownBy(() -> serviceAt(NOW).parseAccessToken("not-a-jwt")).isInstanceOf(JwtException.class);
    }

    @Test
    void weakSecretFailsFastAtStartup() {
        String weak = Base64.getEncoder().encodeToString("too-short".getBytes(StandardCharsets.UTF_8));
        assertThatIllegalStateException().isThrownBy(() -> serviceAt(NOW, weak, "vaultbank"))
                .withMessageContaining("at least 256 bits");
    }

    @Test
    void keyWrappedAcrossLinesIsAccepted() {
        // As pasted from `openssl rand -base64 64` in a Windows editor: wrapped, with CR LF
        String wrapped = SECRET.substring(0, 20) + "\r\n" + SECRET.substring(20) + "\r";
        JwtService fromWrapped = serviceAt(NOW, wrapped, "vaultbank");

        String token = fromWrapped.generateAccessToken(customer(7L)).value();

        // Same key as the unwrapped one: tokens are interchangeable
        assertThat(serviceAt(NOW).parseAccessToken(token))
                .isEqualTo(new AuthenticatedUser(7L, "asha@example.com", Role.CUSTOMER));
    }
}
