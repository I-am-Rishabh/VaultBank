package com.vaultbank.admin;

import com.vaultbank.account.Account;
import com.vaultbank.account.AccountRepository;
import com.vaultbank.admin.dto.AdminAccountResponse;
import com.vaultbank.admin.dto.AdminUserDetailResponse;
import com.vaultbank.admin.dto.AdminUserResponse;
import com.vaultbank.audit.AuditAction;
import com.vaultbank.audit.AuditEntityType;
import com.vaultbank.audit.AuditEvent;
import com.vaultbank.audit.AuditService;
import com.vaultbank.auth.RefreshTokenService;
import com.vaultbank.common.exception.ResourceNotFoundException;
import com.vaultbank.common.web.PageResponse;
import com.vaultbank.common.web.Pageables;
import com.vaultbank.fd.FdStatus;
import com.vaultbank.fd.FixedDepositRepository;
import com.vaultbank.loan.LoanRepository;
import com.vaultbank.loan.LoanStatus;
import com.vaultbank.user.Role;
import com.vaultbank.user.User;
import com.vaultbank.user.UserMapper;
import com.vaultbank.user.UserRepository;
import java.time.Clock;
import java.time.LocalDate;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@Service
@RequiredArgsConstructor
public class AdminUserService {

    private static final Set<String> SORTABLE = Set.of("createdAt", "fullName", "email");
    private static final Sort DEFAULT_SORT = Sort.by(Sort.Direction.DESC, "createdAt");

    private final UserRepository userRepository;
    private final AccountRepository accountRepository;
    private final FixedDepositRepository fdRepository;
    private final LoanRepository loanRepository;
    private final RefreshTokenService refreshTokenService;
    private final AuditService auditService;
    private final Clock clock;

    @Transactional(readOnly = true)
    public PageResponse<AdminUserResponse> search(String q, Role role, Boolean enabled, Pageable pageable) {
        Specification<User> spec = AdminSearchSpecifications.any();
        if (q != null && !q.isBlank()) {
            spec = spec.and(AdminSearchSpecifications.userMatches(q));
        }
        if (role != null) {
            spec = spec.and(AdminSearchSpecifications.hasRole(role));
        }
        if (enabled != null) {
            spec = spec.and(AdminSearchSpecifications.isEnabled(enabled));
        }
        LocalDate today = LocalDate.now(clock);
        return PageResponse.from(userRepository.findAll(spec, Pageables.sanitize(pageable, SORTABLE, DEFAULT_SORT)),
                user -> toResponse(user, today));
    }

    @Transactional(readOnly = true)
    public AdminUserDetailResponse get(Long userId) {
        User user = userRepository.findById(userId).orElseThrow(() -> new ResourceNotFoundException("User", userId));
        return new AdminUserDetailResponse(
                toResponse(user, LocalDate.now(clock)),
                accountRepository.findByUserIdOrderByIdAsc(userId).stream().map(a -> toResponse(a, user)).toList(),
                fdRepository.countByUserIdAndStatus(userId, FdStatus.ACTIVE),
                loanRepository.countByUserIdAndStatusIn(userId, LoanStatus.RUNNING));
    }

    /**
     * Blocks login and refresh, and revokes every refresh token now. An access token already issued
     * stays valid until it expires (at most 15 minutes): the stateless-JWT trade-off. Freezing the
     * accounts as well stops money moving immediately.
     */
    @Transactional
    public AdminUserResponse disable(Long userId, Long adminId, String reason) {
        User user = lockUser(userId);
        user.disable();
        int revoked = refreshTokenService.revokeAllForUser(userId);
        log.info("Admin {} disabled user {} ({} session(s) revoked): {}", adminId, userId, revoked, reason);
        auditService.record(AuditEvent.of(AuditAction.USER_DISABLED, AuditEntityType.USER, userId).by(adminId)
                .details(reason));
        return toResponse(user, LocalDate.now(clock));
    }

    @Transactional
    public AdminUserResponse enable(Long userId, Long adminId, String reason) {
        User user = lockUser(userId);
        user.enable();
        log.info("Admin {} re-enabled user {}: {}", adminId, userId, reason);
        auditService.record(AuditEvent.of(AuditAction.USER_ENABLED, AuditEntityType.USER, userId).by(adminId)
                .details(reason));
        return toResponse(user, LocalDate.now(clock));
    }

    private User lockUser(Long userId) {
        return userRepository.findByIdForUpdate(userId).orElseThrow(() -> new ResourceNotFoundException("User", userId));
    }

    static AdminUserResponse toResponse(User u, LocalDate today) {
        return new AdminUserResponse(u.getId(), u.getFullName(), u.getEmail(), u.getPhone(),
                UserMapper.maskPan(u.getPan()), u.getRole(), u.isEnabled(), u.isSeniorCitizen(today),
                u.getMonthlyIncome(), u.getCreatedAt());
    }

    static AdminAccountResponse toResponse(Account a, User owner) {
        return new AdminAccountResponse(a.getId(), a.getAccountNumber(), a.getType(), a.getStatus(), a.getBalance(),
                a.getCurrency(), a.getCreatedAt(), owner == null ? null : owner.getId(),
                owner == null ? null : owner.getFullName(), owner == null ? null : owner.getEmail());
    }
}
