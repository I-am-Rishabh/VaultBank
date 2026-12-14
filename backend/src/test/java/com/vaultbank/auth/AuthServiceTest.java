package com.vaultbank.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.vaultbank.audit.AuditService;
import com.vaultbank.auth.RefreshTokenService.IssuedRefreshToken;
import com.vaultbank.auth.dto.AuthResponse;
import com.vaultbank.auth.dto.LoginRequest;
import com.vaultbank.auth.dto.RegisterRequest;
import com.vaultbank.common.exception.BusinessRuleException;
import com.vaultbank.common.exception.ConflictException;
import com.vaultbank.common.security.JwtService;
import com.vaultbank.common.web.ClientInfo;
import com.vaultbank.user.Role;
import com.vaultbank.user.User;
import com.vaultbank.user.UserMapper;
import com.vaultbank.user.UserRepository;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.support.TransactionOperations;

@ExtendWith(MockitoExtension.class)
class AuthServiceTest {

    private static final ZoneId IST = ZoneId.of("Asia/Kolkata");
    private static final LocalDate TODAY = LocalDate.of(2026, 6, 15);
    private static final Clock CLOCK = Clock.fixed(TODAY.atStartOfDay(IST).plusHours(10).toInstant(), IST);

    @Mock private UserRepository userRepository;
    @Mock private PasswordEncoder passwordEncoder;
    @Mock private AuthenticationManager authenticationManager;
    @Mock private JwtService jwtService;
    @Mock private RefreshTokenService refreshTokenService;
    @Mock private AuditService auditService;

    private AuthService authService;

    @BeforeEach
    void setUp() {
        // TransactionOperations.withoutTransaction() runs the callback directly: no TX manager needed in a unit test
        authService = new AuthService(userRepository, passwordEncoder, authenticationManager, jwtService,
                refreshTokenService, new UserMapper(CLOCK), TransactionOperations.withoutTransaction(), CLOCK, auditService);
    }

    private static RegisterRequest request(String email, LocalDate dob) {
        return new RegisterRequest("Rahul Sharma", email, "9876543210", "abcde1234f", dob,
                new BigDecimal("85000.5"), "Str0ng@Pass");
    }

    private void stubTokenIssuing() {
        when(jwtService.generateAccessToken(any())).thenReturn(
                new JwtService.AccessToken("access-jwt", CLOCK.instant().plusSeconds(900)));
        when(refreshTokenService.issue(any(), any(UUID.class), any())).thenReturn(
                new IssuedRefreshToken("refresh-opaque", CLOCK.instant().plusSeconds(604800)));
    }

    @Test
    void registerNormalisesInputHashesPasswordAndIssuesTokens() {
        when(passwordEncoder.encode("Str0ng@Pass")).thenReturn("$2a$hash");
        when(userRepository.save(any(User.class))).thenAnswer(inv -> inv.getArgument(0));
        stubTokenIssuing();

        AuthResponse response = authService.register(
                request("  Rahul.Sharma@Example.COM ", LocalDate.of(1990, 5, 20)), ClientInfo.unknown());

        ArgumentCaptor<User> saved = ArgumentCaptor.forClass(User.class);
        verify(userRepository).save(saved.capture());
        User user = saved.getValue();
        assertThat(user.getEmail()).isEqualTo("rahul.sharma@example.com");
        assertThat(user.getPan()).isEqualTo("ABCDE1234F");
        assertThat(user.getPasswordHash()).isEqualTo("$2a$hash");
        assertThat(user.getRole()).isEqualTo(Role.CUSTOMER);
        assertThat(user.getMonthlyIncome()).isEqualTo(new BigDecimal("85000.50"));

        assertThat(response.tokenType()).isEqualTo("Bearer");
        assertThat(response.accessToken()).isEqualTo("access-jwt");
        assertThat(response.refreshToken()).isEqualTo("refresh-opaque");
        assertThat(response.user().maskedPan()).isEqualTo("******234F");
    }

    @Test
    void registerRejectsApplicantsUnderEighteen() {
        LocalDate seventeenYearsOld = TODAY.minusYears(18).plusDays(1);

        assertThatThrownBy(() -> authService.register(request("kid@example.com", seventeenYearsOld), ClientInfo.unknown()))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("at least 18");
        verify(userRepository, never()).save(any());
    }

    @Test
    void registerAcceptsApplicantOnEighteenthBirthday() {
        when(passwordEncoder.encode(anyString())).thenReturn("$2a$hash");
        when(userRepository.save(any(User.class))).thenAnswer(inv -> inv.getArgument(0));
        stubTokenIssuing();

        AuthResponse response = authService.register(request("adult@example.com", TODAY.minusYears(18)), ClientInfo.unknown());

        assertThat(response.user().age()).isEqualTo(18);
    }

    @Test
    void registerRejectsDuplicateEmailCaseInsensitively() {
        when(userRepository.existsByEmail("taken@example.com")).thenReturn(true);

        assertThatThrownBy(() -> authService.register(request("TAKEN@example.com", LocalDate.of(1990, 1, 1)), ClientInfo.unknown()))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("email");
        verify(passwordEncoder, never()).encode(anyString()); // fail fast, before the expensive hash
    }

    @Test
    void registerRejectsDuplicatePan() {
        when(userRepository.existsByPan("ABCDE1234F")).thenReturn(true);

        assertThatThrownBy(() -> authService.register(request("new@example.com", LocalDate.of(1990, 1, 1)), ClientInfo.unknown()))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("PAN");
    }

    @Test
    void loginWithBadCredentialsIssuesNoTokens() {
        when(authenticationManager.authenticate(any())).thenThrow(new BadCredentialsException("Bad credentials"));

        assertThatThrownBy(() -> authService.login(new LoginRequest("a@b.com", "wrong"), ClientInfo.unknown()))
                .isInstanceOf(BadCredentialsException.class);
        verifyNoInteractions(jwtService, refreshTokenService);
    }

    @Test
    void logoutDelegatesToFamilyRevocation() {
        authService.logout("some-refresh-token");
        verify(refreshTokenService).revokeFamilyOf(eq("some-refresh-token"));
    }

    @Test
    void accessTokenExpiryIsReturnedToClient() {
        when(passwordEncoder.encode(anyString())).thenReturn("$2a$hash");
        when(userRepository.save(any(User.class))).thenAnswer(inv -> inv.getArgument(0));
        stubTokenIssuing();

        AuthResponse response = authService.register(request("x@example.com", LocalDate.of(1990, 1, 1)), ClientInfo.unknown());

        assertThat(response.accessTokenExpiresAt()).isEqualTo(Instant.from(CLOCK.instant().plusSeconds(900)));
    }
}
