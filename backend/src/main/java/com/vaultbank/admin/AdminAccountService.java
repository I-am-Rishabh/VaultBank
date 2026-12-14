package com.vaultbank.admin;

import com.vaultbank.account.Account;
import com.vaultbank.account.AccountRepository;
import com.vaultbank.account.AccountService;
import com.vaultbank.account.AccountStatus;
import com.vaultbank.account.AccountType;
import com.vaultbank.admin.dto.AdminAccountResponse;
import com.vaultbank.common.exception.ResourceNotFoundException;
import com.vaultbank.common.web.PageResponse;
import com.vaultbank.common.web.Pageables;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Search and admin actions on accounts. Freeze rules live in AccountService; this adds the admin view. */
@Service
@RequiredArgsConstructor
public class AdminAccountService {

    private static final Set<String> SORTABLE = Set.of("createdAt", "balance", "accountNumber");
    private static final Sort DEFAULT_SORT = Sort.by(Sort.Direction.DESC, "createdAt");

    private final AccountRepository accountRepository;
    private final AccountService accountService;

    /** Customer accounts by default; pass type=INTERNAL to see the bank's own books. */
    @Transactional(readOnly = true)
    public PageResponse<AdminAccountResponse> search(String q, AccountStatus status, AccountType type, Pageable pageable) {
        Specification<Account> spec = type == null
                ? AdminSearchSpecifications.customerAccounts()
                : AdminSearchSpecifications.hasType(type);
        if (q != null && !q.isBlank()) {
            spec = spec.and(AdminSearchSpecifications.accountMatches(q));
        }
        if (status != null) {
            spec = spec.and(AdminSearchSpecifications.hasStatus(status));
        }
        return PageResponse.from(accountRepository.findAll(spec, Pageables.sanitize(pageable, SORTABLE, DEFAULT_SORT)),
                a -> AdminUserService.toResponse(a, a.getUser()));
    }

    @Transactional(readOnly = true)
    public AdminAccountResponse get(Long accountId) {
        Account account = accountRepository.findById(accountId)
                .orElseThrow(() -> new ResourceNotFoundException("Account", accountId));
        return AdminUserService.toResponse(account, account.getUser());
    }

    @Transactional
    public AdminAccountResponse freeze(Long accountId, Long adminId, String reason) {
        accountService.freeze(accountId, adminId, reason);
        return get(accountId);
    }

    @Transactional
    public AdminAccountResponse unfreeze(Long accountId, Long adminId, String reason) {
        accountService.unfreeze(accountId, adminId, reason);
        return get(accountId);
    }
}
