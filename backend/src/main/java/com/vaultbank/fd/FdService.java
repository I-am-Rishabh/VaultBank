package com.vaultbank.fd;

import com.vaultbank.audit.AuditAction;
import com.vaultbank.audit.AuditEntityType;
import com.vaultbank.audit.AuditEvent;
import com.vaultbank.audit.AuditService;
import com.vaultbank.account.Account;
import com.vaultbank.account.AccountRef;
import com.vaultbank.account.AccountRepository;
import com.vaultbank.account.AccountType;
import com.vaultbank.common.exception.BusinessRuleException;
import com.vaultbank.common.exception.ResourceNotFoundException;
import com.vaultbank.common.idempotency.IdempotencyService;
import com.vaultbank.common.idempotency.IdempotentResult;
import com.vaultbank.common.util.MoneyUtils;
import com.vaultbank.common.web.PageResponse;
import com.vaultbank.common.web.Pageables;
import com.vaultbank.fd.dto.FdQuoteResponse;
import com.vaultbank.fd.dto.FdResponse;
import com.vaultbank.fd.dto.OpenFdRequest;
import com.vaultbank.fd.dto.PrematureWithdrawalQuote;
import com.vaultbank.ledger.BankTransaction;
import com.vaultbank.ledger.BankTransactionRepository;
import com.vaultbank.ledger.LedgerService;
import com.vaultbank.ledger.Leg;
import com.vaultbank.ledger.LockedAccounts;
import com.vaultbank.ledger.SystemAccount;
import com.vaultbank.ledger.SystemAccounts;
import com.vaultbank.ledger.TransactionType;
import com.vaultbank.user.User;
import com.vaultbank.user.UserRepository;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Customer-facing FD operations. Money moves only through the ledger:
 * <pre>
 *   open:      DEBIT savings            CREDIT INT-FD (pool)
 *   premature: DEBIT INT-FD (principal) DEBIT INT-FD-INTEREST (interest)  CREDIT savings (both)
 * </pre>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class FdService {

    static final String OP_OPEN = "FD_OPEN";
    static final String OP_PREMATURE_WITHDRAWAL = "FD_PREMATURE_WITHDRAWAL";
    private static final Set<String> SORTABLE = Set.of("createdAt", "maturityDate", "principal");
    private static final Sort DEFAULT_SORT = Sort.by(Sort.Direction.DESC, "createdAt");

    private final FixedDepositRepository fdRepository;
    private final AccountRepository accountRepository;
    private final UserRepository userRepository;
    private final BankTransactionRepository transactionRepository;
    private final LedgerService ledgerService;
    private final SystemAccounts systemAccounts;
    private final IdempotencyService idempotencyService;
    private final FdRateService rateService;
    private final FdProperties properties;
    private final FdMapper mapper;
    private final Clock clock;
    private final AuditService auditService;

    /** Hashed into the idempotency fingerprint, so the same key cannot close a different FD. */
    record PrematureWithdrawalCommand(Long fdId) {
    }

    @Transactional(readOnly = true)
    public FdQuoteResponse quote(Long userId, BigDecimal amount, int tenureMonths) {
        LocalDate today = LocalDate.now(clock);
        RateBreakdown rate = rateService.rateFor(tenureMonths, requireUser(userId).isSeniorCitizen(today));
        BigDecimal principal = MoneyUtils.normalize(amount);
        BigDecimal maturity = FdCalculator.maturityAmount(principal, rate.annualRate(), tenureMonths);
        return new FdQuoteResponse(principal, tenureMonths, rate.baseRate(), rate.seniorCitizenBonus(),
                rate.annualRate(), today, today.plusMonths(tenureMonths), maturity, maturity.subtract(principal));
    }

    @Transactional
    public IdempotentResult<FdResponse> open(Long userId, OpenFdRequest request, String idempotencyKey) {
        return idempotencyService.execute(userId, idempotencyKey, OP_OPEN, request, FdResponse.class, () -> {
            BigDecimal principal = MoneyUtils.normalize(request.amount());
            AccountRef source = accountRepository.findRefById(request.sourceAccountId())
                    .filter(ref -> ref.isOwnedBy(userId))
                    .orElseThrow(() -> new ResourceNotFoundException("Account", request.sourceAccountId()));
            if (source.type() != AccountType.SAVINGS) {
                throw new BusinessRuleException("Fixed deposits can only be funded from a savings account");
            }
            User owner = requireUser(userId);
            LocalDate today = LocalDate.now(clock);
            RateBreakdown rate = rateService.rateFor(request.tenureMonths(), owner.isSeniorCitizen(today));

            Long poolId = systemAccounts.idOf(SystemAccount.FD_POOL);
            LockedAccounts locked = ledgerService.lockInOrder(List.of(poolId, source.id()));
            Account savings = locked.get(source.id());
            if (!savings.isActive()) {
                throw new BusinessRuleException("This account cannot fund a deposit (status: " + savings.getStatus() + ")");
            }
            if (savings.getBalance().compareTo(principal) < 0) {
                throw new BusinessRuleException("Insufficient balance: available INR %s, requested INR %s"
                        .formatted(savings.getBalance(), principal));
            }

            FixedDeposit fd = fdRepository.save(FixedDeposit.open(nextFdNumber(), owner, savings, principal, rate,
                    request.tenureMonths(), request.payoutMode(), today, null));
            BankTransaction txn = transactionRepository.save(BankTransaction.of(TransactionType.FD_OPEN, principal,
                    savings, null, userId, "Fixed deposit " + fd.getFdNumber() + " opened"));
            ledgerService.post(txn, locked, List.of(Leg.debit(savings.getId(), principal), Leg.credit(poolId, principal)));

            log.info("User {} opened FD {}: {} for {} months at {}% (matures {} at {})", userId, fd.getFdNumber(),
                    principal, fd.getTenureMonths(), fd.getAnnualRate(), fd.getMaturityDate(), fd.getMaturityAmount());
            auditService.record(AuditEvent.of(AuditAction.FD_OPENED, AuditEntityType.FIXED_DEPOSIT, fd.getFdNumber())
                    .by(userId).amount(principal).details("%d months at %s%%, %s".formatted(
                            fd.getTenureMonths(), fd.getAnnualRate(), fd.getPayoutMode())));
            return mapper.toResponse(fd);
        });
    }

    @Transactional(readOnly = true)
    public PageResponse<FdResponse> list(Long userId, FdStatus status, Pageable pageable) {
        Pageable page = Pageables.sanitize(pageable, SORTABLE, DEFAULT_SORT);
        return PageResponse.from(status == null
                ? fdRepository.findByUserId(userId, page)
                : fdRepository.findByUserIdAndStatus(userId, status, page), mapper::toResponse);
    }

    @Transactional(readOnly = true)
    public FdResponse get(Long userId, Long fdId) {
        return mapper.toResponse(requireOwnFd(userId, fdId));
    }

    @Transactional(readOnly = true)
    public PrematureWithdrawalQuote withdrawalQuote(Long userId, Long fdId) {
        FixedDeposit fd = requireOwnFd(userId, fdId);
        LocalDate today = LocalDate.now(clock);
        requireWithdrawable(fd, today);
        return priceWithdrawal(fd, today);
    }

    @Transactional
    public IdempotentResult<FdResponse> withdrawPrematurely(Long userId, Long fdId, String idempotencyKey) {
        return idempotencyService.execute(userId, idempotencyKey, OP_PREMATURE_WITHDRAWAL,
                new PrematureWithdrawalCommand(fdId), FdResponse.class, () -> {
                    // FD row first, then accounts: the same lock order as the maturity job
                    FixedDeposit fd = fdRepository.findByIdForUpdate(fdId)
                            .filter(f -> f.isOwnedBy(userId))
                            .orElseThrow(() -> new ResourceNotFoundException("Fixed deposit", fdId));
                    LocalDate today = LocalDate.now(clock);
                    requireWithdrawable(fd, today);
                    PrematureWithdrawalQuote quote = priceWithdrawal(fd, today);

                    Long poolId = systemAccounts.idOf(SystemAccount.FD_POOL);
                    Long interestId = systemAccounts.idOf(SystemAccount.FD_INTEREST_EXPENSE);
                    Long savingsId = fd.getLinkedAccount().getId();
                    LockedAccounts locked = ledgerService.lockInOrder(List.of(poolId, interestId, savingsId));

                    BankTransaction txn = transactionRepository.save(BankTransaction.of(
                            TransactionType.FD_PREMATURE_CLOSURE, quote.payoutAmount(), null, locked.get(savingsId),
                            userId, "Premature closure of FD " + fd.getFdNumber()));
                    ledgerService.post(txn, locked, payoutLegs(poolId, interestId, savingsId, fd.getPrincipal(), quote.interest()));
                    fd.closePrematurely(today, quote.interest());

                    log.info("User {} closed FD {} early: paid {} (interest {} at {}%)", userId, fd.getFdNumber(),
                            quote.payoutAmount(), quote.interest(), quote.effectiveRate());
                    auditService.record(AuditEvent.of(AuditAction.FD_PREMATURE_CLOSURE, AuditEntityType.FIXED_DEPOSIT,
                            fd.getFdNumber()).by(userId).amount(quote.payoutAmount())
                            .details("interest %s at %s%%".formatted(quote.interest(), quote.effectiveRate())));
                    return mapper.toResponse(fd);
                });
    }

    /** Principal from the pool, interest (if any) from the expense account, the sum to savings. */
    static List<Leg> payoutLegs(Long poolId, Long interestId, Long savingsId, BigDecimal principal, BigDecimal interest) {
        List<Leg> legs = new ArrayList<>();
        legs.add(Leg.debit(poolId, principal));
        if (interest.signum() > 0) {
            legs.add(Leg.debit(interestId, interest)); // ledger legs must be positive: skip a zero-interest leg
        }
        legs.add(Leg.credit(savingsId, principal.add(interest)));
        return legs;
    }

    /** Interest at (booked rate - penalty), floored at 0%, for the time actually held. */
    PrematureWithdrawalQuote priceWithdrawal(FixedDeposit fd, LocalDate today) {
        BigDecimal effectiveRate = fd.getAnnualRate().subtract(properties.prematurePenalty()).max(BigDecimal.ZERO);
        BigDecimal value = FdCalculator.valueAfterHolding(fd.getPrincipal(), effectiveRate, fd.getStartDate(), today);
        BigDecimal interest = value.subtract(fd.getPrincipal());
        return new PrematureWithdrawalQuote(fd.getFdNumber(), fd.getPrincipal(), fd.getAnnualRate(), effectiveRate,
                fd.getStartDate(), today, ChronoUnit.DAYS.between(fd.getStartDate(), today), interest, value,
                fd.interestAtMaturity());
    }

    private static void requireWithdrawable(FixedDeposit fd, LocalDate today) {
        if (!fd.isActive()) {
            throw new BusinessRuleException("FD " + fd.getFdNumber() + " is already " + fd.getStatus());
        }
        if (!today.isBefore(fd.getMaturityDate())) {
            throw new BusinessRuleException("FD " + fd.getFdNumber() + " has reached maturity; it is settled automatically");
        }
    }

    private FixedDeposit requireOwnFd(Long userId, Long fdId) {
        return fdRepository.findByIdAndUserId(fdId, userId)
                .orElseThrow(() -> new ResourceNotFoundException("Fixed deposit", fdId));
    }

    private User requireUser(Long userId) {
        return userRepository.findById(userId).orElseThrow(() -> new ResourceNotFoundException("User", userId));
    }

    String nextFdNumber() {
        return FixedDeposit.formatNumber(fdRepository.nextFdNumberSequence());
    }
}
