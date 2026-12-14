package com.vaultbank.auth;

import com.vaultbank.audit.AuditAction;
import com.vaultbank.audit.AuditEntityType;
import com.vaultbank.audit.AuditEvent;
import com.vaultbank.audit.AuditService;
import com.vaultbank.auth.RefreshTokenService.IssuedRefreshToken;
import com.vaultbank.auth.RefreshTokenService.Rotation;
import com.vaultbank.auth.dto.AuthResponse;
import com.vaultbank.auth.dto.LoginRequest;
import com.vaultbank.auth.dto.RegisterRequest;
import com.vaultbank.common.exception.BusinessRuleException;
import com.vaultbank.common.exception.ConflictException;
import com.vaultbank.common.exception.UnauthorizedException;
import com.vaultbank.common.security.JwtService;
import com.vaultbank.common.security.JwtService.AccessToken;
import com.vaultbank.common.util.MoneyUtils;
import com.vaultbank.common.web.ClientInfo;
import com.vaultbank.user.User;
import com.vaultbank.user.UserMapper;
import com.vaultbank.user.UserRepository;
import java.time.Clock;
import java.time.LocalDate;
import java.time.Period;
import java.util.Locale;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionOperations;

/**
 * Registration, login, refresh and logout.
 * <p>
 * BCrypt is slow on purpose (~250 ms), so it always runs <b>outside</b> a DB transaction.
 * Hashing inside one would keep a pooled connection idle for the whole hash; under a burst
 * of logins that exhausts the pool and stalls every other request.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AuthService {

    static final int MINIMUM_AGE = 18;
    private static final String TOKEN_TYPE = "Bearer";

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final AuthenticationManager authenticationManager;
    private final JwtService jwtService;
    private final RefreshTokenService refreshTokenService;
    private final UserMapper userMapper;
    private final TransactionOperations transactionOperations;
    private final Clock clock;
    private final AuditService auditService;

    public AuthResponse register(RegisterRequest request, ClientInfo client) {
        String email = normalizeEmail(request.email());
        String pan = request.pan().trim().toUpperCase(Locale.ROOT);
        String phone = request.phone().trim();

        if (Period.between(request.dateOfBirth(), LocalDate.now(clock)).getYears() < MINIMUM_AGE) {
            throw new BusinessRuleException("You must be at least " + MINIMUM_AGE + " years old to open an account");
        }
        // Friendly, specific messages for the common case. The DB unique constraints still catch
        // a race between two simultaneous registrations (reported as a 409 by the global handler).
        if (userRepository.existsByEmail(email)) {
            throw new ConflictException("An account with this email already exists");
        }
        if (userRepository.existsByPhone(phone)) {
            throw new ConflictException("An account with this phone number already exists");
        }
        if (userRepository.existsByPan(pan)) {
            throw new ConflictException("An account with this PAN already exists");
        }

        String passwordHash = passwordEncoder.encode(request.password()); // slow: outside the transaction

        return transactionOperations.execute(status -> {
            User user = userRepository.save(User.newCustomer(
                    request.fullName().trim(), email, phone, pan, request.dateOfBirth(),
                    MoneyUtils.normalize(request.monthlyIncome()), passwordHash));
            log.info("Registered customer {}", user.getId());
            auditService.record(AuditEvent.of(AuditAction.REGISTER, AuditEntityType.USER, user.getId()).by(user.getId()));
            return issueTokens(user, UUID.randomUUID(), client);
        });
    }

    public AuthResponse login(LoginRequest request, ClientInfo client) {
        String email = normalizeEmail(request.email());
        // Throws BadCredentialsException (-> 401) for a wrong password AND for an unknown email
        try {
            authenticationManager.authenticate(UsernamePasswordAuthenticationToken.unauthenticated(email, request.password()));
        } catch (AuthenticationException e) {
            // Recorded even for unknown emails: a burst of these is what brute-force detection looks for
            auditService.record(AuditEvent.of(AuditAction.LOGIN_FAILED, AuditEntityType.USER, null)
                    .details("email=" + email + ", reason=" + e.getClass().getSimpleName()));
            throw e;
        }

        return transactionOperations.execute(status -> {
            User user = userRepository.findByEmail(email)
                    .orElseThrow(() -> new BadCredentialsException("Bad credentials"));
            log.info("User {} logged in from {}", user.getId(), client.ipAddress());
            auditService.record(AuditEvent.of(AuditAction.LOGIN, AuditEntityType.USER, user.getId()).by(user.getId()));
            return issueTokens(user, UUID.randomUUID(), client); // new family = new device session
        });
    }

    @Transactional(noRollbackFor = UnauthorizedException.class) // keep the family revocation on reuse
    public AuthResponse refresh(String refreshToken, ClientInfo client) {
        Rotation rotation = refreshTokenService.rotate(refreshToken, client);
        AccessToken accessToken = jwtService.generateAccessToken(rotation.user());
        return toResponse(rotation.user(), accessToken, rotation.refreshToken());
    }

    /**
     * Revokes the refresh-token family. The access token stays valid until it expires
     * (at most 15 min): the stateless trade-off. A jti deny-list would close that gap at
     * the cost of a lookup on every request.
     */
    @Transactional
    public void logout(String refreshToken) {
        refreshTokenService.revokeFamilyOf(refreshToken).ifPresent(userId -> auditService.record(
                AuditEvent.of(AuditAction.LOGOUT, AuditEntityType.USER, userId).by(userId)));
    }

    private AuthResponse issueTokens(User user, UUID familyId, ClientInfo client) {
        AccessToken accessToken = jwtService.generateAccessToken(user);
        IssuedRefreshToken refreshToken = refreshTokenService.issue(user, familyId, client);
        return toResponse(user, accessToken, refreshToken);
    }

    private AuthResponse toResponse(User user, AccessToken accessToken, IssuedRefreshToken refreshToken) {
        return new AuthResponse(TOKEN_TYPE, accessToken.value(), accessToken.expiresAt(),
                refreshToken.value(), refreshToken.expiresAt(), userMapper.toResponse(user));
    }

    private static String normalizeEmail(String email) {
        return email.trim().toLowerCase(Locale.ROOT);
    }
}
