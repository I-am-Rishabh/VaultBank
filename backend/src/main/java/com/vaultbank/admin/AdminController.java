package com.vaultbank.admin;

import com.vaultbank.account.AccountStatus;
import com.vaultbank.account.AccountType;
import com.vaultbank.admin.dto.AdminAccountResponse;
import com.vaultbank.admin.dto.AdminStatsResponse;
import com.vaultbank.admin.dto.AdminUserDetailResponse;
import com.vaultbank.admin.dto.AdminUserResponse;
import com.vaultbank.common.security.AuthenticatedUser;
import com.vaultbank.common.web.PageResponse;
import com.vaultbank.common.web.RemarksRequest;
import com.vaultbank.user.Role;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Cross-feature back office: users, accounts, dashboard stats. Feature-specific admin actions
 * (transfer review, FD rates, loan review/rates, job runs) live with their feature under /api/v1/admin/*.
 */
@Tag(name = "Admin: users, accounts & stats")
@RestController
@RequestMapping("/api/v1/admin")
@RequiredArgsConstructor
@PreAuthorize("hasRole('ADMIN')")
public class AdminController {

    private final AdminUserService userService;
    private final AdminAccountService accountService;
    private final AdminStatsService statsService;

    @Operation(summary = "Dashboard figures: customers, balances, today's activity, review queues, FDs, loans")
    @GetMapping("/stats")
    public AdminStatsResponse stats() {
        return statsService.stats();
    }

    @Operation(summary = "Search users by name, email, phone prefix or exact PAN (sortable by createdAt, fullName, email)")
    @GetMapping("/users")
    public PageResponse<AdminUserResponse> users(@RequestParam(required = false) @Size(max = 100) String q,
                                                 @RequestParam(required = false) Role role,
                                                 @RequestParam(required = false) Boolean enabled,
                                                 @ParameterObject @PageableDefault(size = 20) Pageable pageable) {
        return userService.search(q, role, enabled, pageable);
    }

    @Operation(summary = "A user with their accounts and product counts")
    @GetMapping("/users/{userId}")
    public AdminUserDetailResponse user(@PathVariable Long userId) {
        return userService.get(userId);
    }

    @Operation(summary = "Disable a customer: blocks login and revokes all their sessions' refresh tokens")
    @PostMapping("/users/{userId}/disable")
    public AdminUserResponse disable(@AuthenticationPrincipal AuthenticatedUser admin, @PathVariable Long userId,
                                     @Valid @RequestBody RemarksRequest request) {
        return userService.disable(userId, admin.id(), request.remarks());
    }

    @Operation(summary = "Re-enable a disabled customer")
    @PostMapping("/users/{userId}/enable")
    public AdminUserResponse enable(@AuthenticationPrincipal AuthenticatedUser admin, @PathVariable Long userId,
                                    @Valid @RequestBody RemarksRequest request) {
        return userService.enable(userId, admin.id(), request.remarks());
    }

    @Operation(summary = "Search accounts by number prefix or owner name/email (type=INTERNAL shows the bank's books)")
    @GetMapping("/accounts")
    public PageResponse<AdminAccountResponse> accounts(@RequestParam(required = false) @Size(max = 100) String q,
                                                       @RequestParam(required = false) AccountStatus status,
                                                       @RequestParam(required = false) AccountType type,
                                                       @ParameterObject @PageableDefault(size = 20) Pageable pageable) {
        return accountService.search(q, status, type, pageable);
    }

    @Operation(summary = "One account with its owner")
    @GetMapping("/accounts/{accountId}")
    public AdminAccountResponse account(@PathVariable Long accountId) {
        return accountService.get(accountId);
    }

    @Operation(summary = "Freeze an account: no customer money in or out until unfrozen")
    @PostMapping("/accounts/{accountId}/freeze")
    public AdminAccountResponse freeze(@AuthenticationPrincipal AuthenticatedUser admin, @PathVariable Long accountId,
                                       @Valid @RequestBody RemarksRequest request) {
        return accountService.freeze(accountId, admin.id(), request.remarks());
    }

    @Operation(summary = "Unfreeze an account")
    @PostMapping("/accounts/{accountId}/unfreeze")
    public AdminAccountResponse unfreeze(@AuthenticationPrincipal AuthenticatedUser admin, @PathVariable Long accountId,
                                         @Valid @RequestBody RemarksRequest request) {
        return accountService.unfreeze(accountId, admin.id(), request.remarks());
    }
}
