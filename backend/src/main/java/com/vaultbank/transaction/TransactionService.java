package com.vaultbank.transaction;

import com.vaultbank.audit.AuditAction;
import com.vaultbank.audit.AuditEntityType;
import com.vaultbank.audit.AuditEvent;
import com.vaultbank.audit.AuditService;
import com.vaultbank.account.Account;
import com.vaultbank.account.AccountRef;
import com.vaultbank.account.AccountRepository;
import com.vaultbank.common.exception.BusinessRuleException;
import com.vaultbank.common.exception.ResourceNotFoundException;
import com.vaultbank.common.idempotency.IdempotencyService;
import com.vaultbank.common.idempotency.IdempotentResult;
import com.vaultbank.common.util.MoneyUtils;
import com.vaultbank.ledger.BankTransaction;
import com.vaultbank.ledger.BankTransactionRepository;
import com.vaultbank.ledger.LedgerService;
import com.vaultbank.ledger.Leg;
import com.vaultbank.ledger.LockedAccounts;
import com.vaultbank.ledger.SystemAccount;
import com.vaultbank.ledger.SystemAccounts;
import com.vaultbank.ledger.TransactionStatus;
import com.vaultbank.ledger.TransactionType;
import com.vaultbank.transaction.dto.DepositRequest;
import com.vaultbank.transaction.dto.TransactionResponse;
import com.vaultbank.transaction.dto.TransferRequest;
import com.vaultbank.transaction.dto.WithdrawRequest;
import com.vaultbank.user.UserRepository;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Customer money movements: deposit, withdraw, transfer.
 * <p>
 * Every method follows the same steps inside ONE database transaction:
 * <ol>
 *   <li>Claim the Idempotency-Key (a duplicate request stops here and gets the stored response).</li>
 *   <li>Resolve the accounts involved from immutable data (id, owner, type), without locking.</li>
 *   <li>Lock the user row if a per-user limit must be checked.</li>
 *   <li>Lock every account row involved, in ascending id order.</li>
 *   <li>Validate business rules against the <i>locked</i>, fresh state.</li>
 *   <li>Write the journal plus balanced ledger entries; commit.</li>
 * </ol>
 * Checking the balance before locking would be a classic TOCTOU race: two withdrawals could
 * both see 1,000 and both take 800.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class TransactionService {

    static final String OP_DEPOSIT = "DEPOSIT";
    static final String OP_WITHDRAW = "WITHDRAW";
    static final String OP_TRANSFER = "TRANSFER";

    private final AccountRepository accountRepository;
    private final UserRepository userRepository;
    private final BankTransactionRepository transactionRepository;
    private final LedgerService ledgerService;
    private final SystemAccounts systemAccounts;
    private final IdempotencyService idempotencyService;
    private final TransactionProperties limits;
    private final TransactionMapper mapper;
    private final Clock clock;
    private final AuditService auditService;

    @Transactional
    public IdempotentResult<TransactionResponse> deposit(Long userId, DepositRequest request, String idempotencyKey) {
        return idempotencyService.execute(userId, idempotencyKey, OP_DEPOSIT, request, TransactionResponse.class, () -> {
            BigDecimal amount = MoneyUtils.normalize(request.amount());
            AccountRef target = requireOwnAccount(userId, request.accountId());
            Long cashId = systemAccounts.idOf(SystemAccount.CASH);

            LockedAccounts locked = ledgerService.lockInOrder(List.of(cashId, target.id()));
            Account account = locked.get(target.id());
            requireActive(account, "This account cannot receive deposits (status: %s)");

            BankTransaction txn = transactionRepository.save(
                    BankTransaction.deposit(account, amount, userId, clean(request.description())));
            ledgerService.post(txn, locked, List.of(Leg.debit(cashId, amount), Leg.credit(account.getId(), amount)));
            log.info("Deposit {} of {} into account {}", txn.getReference(), amount, account.getAccountNumber());
            auditService.record(AuditEvent.of(AuditAction.DEPOSIT, AuditEntityType.TRANSACTION, txn.getReference())
                    .by(userId).amount(amount).details("into " + account.getAccountNumber()));
            return mapper.toResponse(txn, account.getBalance());
        });
    }

    @Transactional
    public IdempotentResult<TransactionResponse> withdraw(Long userId, WithdrawRequest request, String idempotencyKey) {
        return idempotencyService.execute(userId, idempotencyKey, OP_WITHDRAW, request, TransactionResponse.class, () -> {
            BigDecimal amount = MoneyUtils.normalize(request.amount());
            AccountRef source = requireOwnAccount(userId, request.accountId());
            Long cashId = systemAccounts.idOf(SystemAccount.CASH);

            LockedAccounts locked = ledgerService.lockInOrder(List.of(cashId, source.id()));
            Account account = locked.get(source.id());
            requireActive(account, "Withdrawals are not allowed from this account (status: %s)");
            requireSufficientBalance(account, amount);

            BankTransaction txn = transactionRepository.save(
                    BankTransaction.withdrawal(account, amount, userId, clean(request.description())));
            ledgerService.post(txn, locked, List.of(Leg.debit(account.getId(), amount), Leg.credit(cashId, amount)));
            log.info("Withdrawal {} of {} from account {}", txn.getReference(), amount, account.getAccountNumber());
            auditService.record(AuditEvent.of(AuditAction.WITHDRAWAL, AuditEntityType.TRANSACTION, txn.getReference())
                    .by(userId).amount(amount).details("from " + account.getAccountNumber()));
            return mapper.toResponse(txn, account.getBalance());
        });
    }

    /**
     * Transfers between the caller's own accounts are exempt from the daily limit and from review.
     * Transfers to other customers count toward the daily limit; above the review threshold they are
     * debited now but parked in the suspense account until an admin approves (see TransferReviewService).
     */
    @Transactional
    public IdempotentResult<TransactionResponse> transfer(Long userId, TransferRequest request, String idempotencyKey) {
        return idempotencyService.execute(userId, idempotencyKey, OP_TRANSFER, request, TransactionResponse.class, () -> {
            BigDecimal amount = MoneyUtils.normalize(request.amount());
            AccountRef source = requireOwnAccount(userId, request.fromAccountId());
            AccountRef destination = accountRepository.findRefByAccountNumber(request.toAccountNumber())
                    .filter(ref -> !ref.isInternal())
                    .orElseThrow(() -> new ResourceNotFoundException("Beneficiary account not found"));
            if (source.id().equals(destination.id())) {
                throw new BusinessRuleException("Source and destination accounts must be different");
            }

            boolean thirdParty = !destination.isOwnedBy(userId);
            boolean needsReview = thirdParty && amount.compareTo(limits.reviewThreshold()) > 0;

            if (thirdParty) {
                // Serialise this user's transfers so two parallel requests cannot both fit under the limit
                userRepository.findByIdForUpdate(userId)
                        .orElseThrow(() -> new ResourceNotFoundException("User", userId));
                enforceDailyLimit(userId, amount);
            }

            Long holdId = systemAccounts.idOf(SystemAccount.TRANSFER_HOLD);
            Set<Long> toLock = new HashSet<>(List.of(source.id(), destination.id()));
            if (needsReview) {
                toLock.add(holdId); // known BEFORE locking, so it joins the same ascending order
            }
            LockedAccounts locked = ledgerService.lockInOrder(toLock);
            Account from = locked.get(source.id());
            Account to = locked.get(destination.id());
            requireActive(from, "Transfers are not allowed from this account (status: %s)");
            requireActive(to, "The beneficiary account cannot receive funds (status: %s)");
            requireSufficientBalance(from, amount);

            String description = clean(request.description());
            BankTransaction txn = transactionRepository.save(needsReview
                    ? BankTransaction.heldTransfer(from, to, amount, userId, description)
                    : BankTransaction.transfer(from, to, amount, userId, thirdParty, description));
            Long creditAccountId = needsReview ? holdId : to.getId();
            ledgerService.post(txn, locked, List.of(Leg.debit(from.getId(), amount), Leg.credit(creditAccountId, amount)));

            if (needsReview) {
                log.info("Transfer {} of {} from {} to {} held for admin review",
                        txn.getReference(), amount, from.getAccountNumber(), to.getAccountNumber());
            } else {
                log.info("Transfer {} of {} from {} to {}", txn.getReference(), amount,
                        from.getAccountNumber(), to.getAccountNumber());
            }
            auditService.record(AuditEvent.of(needsReview ? AuditAction.TRANSFER_HELD : AuditAction.TRANSFER,
                            AuditEntityType.TRANSACTION, txn.getReference()).by(userId).amount(amount)
                    .details("from %s to %s%s".formatted(from.getAccountNumber(), to.getAccountNumber(),
                            thirdParty ? "" : " (own account)")));
            return mapper.toResponse(txn, from.getBalance());
        });
    }

    private void enforceDailyLimit(Long userId, BigDecimal amount) {
        Instant startOfBankDay = LocalDate.now(clock).atStartOfDay(clock.getZone()).toInstant();
        BigDecimal usedToday = transactionRepository.sumThirdPartyTransfersSince(
                userId, TransactionType.TRANSFER, TransactionStatus.REJECTED, startOfBankDay);
        BigDecimal remaining = limits.dailyTransferLimit().subtract(usedToday);
        if (amount.compareTo(remaining) > 0) {
            throw new BusinessRuleException("Daily transfer limit of INR %s exceeded; remaining today: INR %s"
                    .formatted(MoneyUtils.normalize(limits.dailyTransferLimit()),
                            MoneyUtils.normalize(remaining.max(BigDecimal.ZERO))));
        }
    }

    /** 404 for an account that is missing OR belongs to someone else: we don't confirm it exists. */
    private AccountRef requireOwnAccount(Long userId, Long accountId) {
        return accountRepository.findRefById(accountId)
                .filter(ref -> ref.isOwnedBy(userId))
                .orElseThrow(() -> new ResourceNotFoundException("Account", accountId));
    }

    private static void requireActive(Account account, String messageTemplate) {
        if (!account.isActive()) {
            throw new BusinessRuleException(messageTemplate.formatted(account.getStatus()));
        }
    }

    private static void requireSufficientBalance(Account account, BigDecimal amount) {
        if (account.getBalance().compareTo(amount) < 0) {
            throw new BusinessRuleException("Insufficient balance: available INR %s, requested INR %s"
                    .formatted(account.getBalance(), amount));
        }
    }

    private static String clean(String description) {
        return description == null || description.isBlank() ? null : description.trim();
    }
}
