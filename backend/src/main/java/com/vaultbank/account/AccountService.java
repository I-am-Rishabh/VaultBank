package com.vaultbank.account;

import com.vaultbank.account.dto.AccountResponse;
import com.vaultbank.audit.AuditAction;
import com.vaultbank.audit.AuditEntityType;
import com.vaultbank.audit.AuditEvent;
import com.vaultbank.audit.AuditService;
import com.vaultbank.account.dto.OpenAccountRequest;
import com.vaultbank.common.exception.BadRequestException;
import com.vaultbank.common.exception.BusinessRuleException;
import com.vaultbank.common.exception.ResourceNotFoundException;
import com.vaultbank.common.web.PageResponse;
import com.vaultbank.common.web.Pageables;
import com.vaultbank.user.User;
import com.vaultbank.user.UserRepository;
import java.util.Set;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@Service
public class AccountService {

    private static final Set<String> SORTABLE = Set.of("createdAt", "balance", "accountNumber", "type");
    private static final Sort DEFAULT_SORT = Sort.by(Sort.Direction.ASC, "createdAt");

    private final AccountRepository accountRepository;
    private final UserRepository userRepository;
    private final AccountMapper accountMapper;
    private final AuditService auditService;
    private final int maxAccountsPerUser;

    public AccountService(AccountRepository accountRepository, UserRepository userRepository,
                          AccountMapper accountMapper, AuditService auditService,
                          @Value("${app.accounts.max-per-user:5}") int maxAccountsPerUser) {
        this.accountRepository = accountRepository;
        this.userRepository = userRepository;
        this.accountMapper = accountMapper;
        this.auditService = auditService;
        this.maxAccountsPerUser = maxAccountsPerUser;
    }

    @Transactional
    public AccountResponse open(Long userId, OpenAccountRequest request) {
        if (request.type() == AccountType.INTERNAL) {
            throw new BadRequestException("Account type must be SAVINGS or CURRENT");
        }
        // Lock the user row so two parallel "open account" calls cannot both pass the limit check
        User owner = userRepository.findByIdForUpdate(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User", userId));
        if (accountRepository.countByUserIdAndStatusNot(userId, AccountStatus.CLOSED) >= maxAccountsPerUser) {
            throw new BusinessRuleException("You can hold at most " + maxAccountsPerUser + " open accounts");
        }
        String accountNumber = AccountNumbers.fromSequence(accountRepository.nextAccountNumberSequence());
        Account account = accountRepository.save(Account.open(owner, request.type(), accountNumber));
        log.info("User {} opened {} account {}", userId, account.getType(), account.getAccountNumber());
        auditService.record(AuditEvent.of(AuditAction.ACCOUNT_OPENED, AuditEntityType.ACCOUNT, account.getAccountNumber())
                .by(userId).details(account.getType().name()));
        return accountMapper.toResponse(account);
    }

    /**
     * Admin freeze: the account can no longer send or receive customer money (every money path
     * checks isActive under the row lock). Money owed TO the customer still lands: FD payouts and
     * refunds of rejected transfers. EMI auto-debits fail and count as missed.
     */
    @Transactional
    public AccountResponse freeze(Long accountId, Long adminId, String reason) {
        Account account = lockCustomerAccount(accountId);
        account.freeze();
        log.info("Admin {} froze account {}: {}", adminId, account.getAccountNumber(), reason);
        auditService.record(AuditEvent.of(AuditAction.ACCOUNT_FROZEN, AuditEntityType.ACCOUNT, account.getAccountNumber())
                .by(adminId).amount(account.getBalance()).details(reason));
        return accountMapper.toResponse(account);
    }

    @Transactional
    public AccountResponse unfreeze(Long accountId, Long adminId, String reason) {
        Account account = lockCustomerAccount(accountId);
        account.unfreeze();
        log.info("Admin {} unfroze account {}: {}", adminId, account.getAccountNumber(), reason);
        auditService.record(AuditEvent.of(AuditAction.ACCOUNT_UNFROZEN, AuditEntityType.ACCOUNT, account.getAccountNumber())
                .by(adminId).details(reason));
        return accountMapper.toResponse(account);
    }

    /** Row lock: a freeze waits for an in-flight transfer on this account to commit, then applies. */
    private Account lockCustomerAccount(Long accountId) {
        Account account = accountRepository.findByIdForUpdate(accountId)
                .orElseThrow(() -> new ResourceNotFoundException("Account", accountId));
        if (account.isInternal()) {
            throw new BusinessRuleException("Internal bank accounts cannot be frozen or unfrozen");
        }
        return account;
    }

    @Transactional(readOnly = true)
    public PageResponse<AccountResponse> listForUser(Long userId, Pageable pageable) {
        return PageResponse.from(
                accountRepository.findByUserId(userId, Pageables.sanitize(pageable, SORTABLE, DEFAULT_SORT)),
                accountMapper::toResponse);
    }

    /** 404 (not 403) for someone else's account: confirming that an account exists is itself a leak. */
    @Transactional(readOnly = true)
    public AccountResponse getForUser(Long userId, Long accountId) {
        return accountRepository.findByIdAndUserId(accountId, userId)
                .map(accountMapper::toResponse)
                .orElseThrow(() -> new ResourceNotFoundException("Account", accountId));
    }
}
