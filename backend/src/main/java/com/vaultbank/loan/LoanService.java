package com.vaultbank.loan;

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
import com.vaultbank.common.web.PageResponse;
import com.vaultbank.common.web.Pageables;
import com.vaultbank.credit.CreditBureauService;
import com.vaultbank.credit.CreditScore;
import com.vaultbank.ledger.BankTransaction;
import com.vaultbank.ledger.BankTransactionRepository;
import com.vaultbank.ledger.LedgerService;
import com.vaultbank.ledger.Leg;
import com.vaultbank.ledger.LockedAccounts;
import com.vaultbank.ledger.SystemAccount;
import com.vaultbank.ledger.SystemAccounts;
import com.vaultbank.ledger.TransactionType;
import com.vaultbank.loan.dto.InstallmentResponse;
import com.vaultbank.loan.dto.LoanApplicationRequest;
import com.vaultbank.loan.dto.LoanPreviewResponse;
import com.vaultbank.loan.dto.LoanResponse;
import com.vaultbank.loan.dto.LoanScheduleResponse;
import com.vaultbank.user.User;
import com.vaultbank.user.UserRepository;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Customer-facing loan operations: preview, apply, view, accept (disbursal).
 * <pre>
 *   disbursal: DEBIT INT-LOAN (receivable)   CREDIT customer account
 * </pre>
 * Lock order: idempotency key, then user row (apply) or loan row (accept), then accounts in ascending id.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class LoanService {

    static final String OP_APPLY = "LOAN_APPLY";
    static final String OP_ACCEPT = "LOAN_ACCEPT";
    private static final Set<String> SORTABLE = Set.of("createdAt", "principal");
    private static final Sort DEFAULT_SORT = Sort.by(Sort.Direction.DESC, "createdAt");

    private final LoanRepository loanRepository;
    private final LoanInstallmentRepository installmentRepository;
    private final LoanProductService productService;
    private final LoanEligibilityPolicy policy;
    private final CreditBureauService creditBureau;
    private final AccountRepository accountRepository;
    private final UserRepository userRepository;
    private final BankTransactionRepository transactionRepository;
    private final LedgerService ledgerService;
    private final SystemAccounts systemAccounts;
    private final IdempotencyService idempotencyService;
    private final LoanProperties properties;
    private final LoanMapper mapper;
    private final Clock clock;
    private final AuditService auditService;

    /** Hashed into the idempotency fingerprint, so one key cannot accept two different loans. */
    record AcceptCommand(Long loanId) {
    }

    /** Runs the real policy on the real score without storing anything (the bureau may record the enquiry). */
    @Transactional
    public LoanPreviewResponse preview(Long userId, LoanType type, BigDecimal amount, int tenureMonths) {
        BigDecimal principal = MoneyUtils.normalize(amount);
        LoanProduct product = productService.require(type);
        product.requireWithinLimits(principal, tenureMonths);
        User user = requireUser(userId);
        CreditScore score = creditBureau.fetchScore(user.getPan());
        BigDecimal existing = existingEmis(userId);
        EligibilityDecision decision = policy.evaluate(new LoanEligibilityPolicy.Facts(score.score(),
                user.getMonthlyIncome(), existing, product.getBaseRate(), principal, tenureMonths));

        List<ScheduledInstallment> schedule = decision.emi() == null ? List.of()
                : LoanCalculator.schedule(principal, decision.annualRate(), tenureMonths, LocalDate.now(clock),
                properties.emiDayOfMonth());
        BigDecimal totalInterest = schedule.isEmpty() ? null : LoanCalculator.totalInterest(schedule);
        return new LoanPreviewResponse(type, principal, tenureMonths, score.score(), decision.band(),
                decision.outcome(), decision.reasons(), product.getBaseRate(), decision.annualRate(), decision.emi(),
                existing, decision.foir(), decision.maxEligibleAmount(), totalInterest,
                totalInterest == null ? null : principal.add(totalInterest),
                schedule.stream().map(mapper::toResponse).toList());
    }

    /**
     * Records the application and decides it immediately: auto-approve, send to review, or reject.
     * A rejection is a normal outcome (201 with status REJECTED and the reasons), not an error.
     */
    @Transactional
    public IdempotentResult<LoanResponse> apply(Long userId, LoanApplicationRequest request, String idempotencyKey) {
        return idempotencyService.execute(userId, idempotencyKey, OP_APPLY, request, LoanResponse.class, () -> {
            BigDecimal principal = MoneyUtils.normalize(request.amount());
            LoanProduct product = productService.require(request.loanType());
            product.requireWithinLimits(principal, request.tenureMonths());
            AccountRef ref = accountRepository.findRefById(request.disbursementAccountId())
                    .filter(r -> r.isOwnedBy(userId))
                    .orElseThrow(() -> new ResourceNotFoundException("Account", request.disbursementAccountId()));

            // User row lock: two parallel applications must not both pass FOIR on the same "existing EMIs"
            User user = userRepository.findByIdForUpdate(userId)
                    .orElseThrow(() -> new ResourceNotFoundException("User", userId));
            Account account = accountRepository.findById(ref.id()).orElseThrow();
            if (!account.isActive()) {
                throw new BusinessRuleException("Account " + account.getAccountNumber() + " is " + account.getStatus());
            }
            CreditScore score = creditBureau.fetchScore(user.getPan());
            BigDecimal existing = existingEmis(userId);
            EligibilityDecision decision = policy.evaluate(new LoanEligibilityPolicy.Facts(score.score(),
                    user.getMonthlyIncome(), existing, product.getBaseRate(), principal, request.tenureMonths()));

            Loan loan = loanRepository.save(Loan.apply(Loan.formatNumber(loanRepository.nextLoanNumberSequence()),
                    user, request.loanType(), account, principal, request.tenureMonths(), score.score(), existing,
                    decision, clock.instant()));
            log.info("User {} applied for {} loan {} of {} over {} months: score {} ({}) -> {}", userId,
                    loan.getLoanType(), loan.getLoanNumber(), principal, loan.getTenureMonths(), score.score(),
                    decision.band(), loan.getStatus());
            auditService.record(AuditEvent.of(AuditAction.LOAN_APPLIED, AuditEntityType.LOAN, loan.getLoanNumber())
                    .by(userId).amount(principal).details("%s %d months, score %d -> %s".formatted(
                            loan.getLoanType(), loan.getTenureMonths(), score.score(), loan.getStatus())));
            return mapper.toResponse(loan);
        });
    }

    @Transactional(readOnly = true)
    public PageResponse<LoanResponse> list(Long userId, LoanStatus status, Pageable pageable) {
        Pageable page = Pageables.sanitize(pageable, SORTABLE, DEFAULT_SORT);
        return PageResponse.from(status == null
                ? loanRepository.findByUserId(userId, page)
                : loanRepository.findByUserIdAndStatus(userId, status, page), mapper::toResponse);
    }

    @Transactional(readOnly = true)
    public LoanResponse get(Long userId, Long loanId) {
        return mapper.toResponse(requireOwnLoan(userId, loanId));
    }

    @Transactional(readOnly = true)
    public LoanScheduleResponse schedule(Long userId, Long loanId) {
        Loan loan = requireOwnLoan(userId, loanId);
        List<InstallmentResponse> rows;
        boolean projected;
        BigDecimal totalInterest;
        if (loan.getDisbursedOn() != null) {
            List<LoanInstallment> stored = installmentRepository.findByLoanIdOrderByInstallmentNumber(loanId);
            rows = stored.stream().map(mapper::toResponse).toList();
            totalInterest = stored.stream().map(LoanInstallment::getInterestComponent)
                    .reduce(MoneyUtils.zero(), BigDecimal::add);
            projected = false;
        } else if (loan.getStatus() == LoanStatus.REJECTED) {
            throw new BusinessRuleException("Loan " + loan.getLoanNumber() + " was rejected; it has no schedule");
        } else {
            List<ScheduledInstallment> plan = LoanCalculator.schedule(loan.getPrincipal(), loan.getAnnualRate(),
                    loan.getTenureMonths(), LocalDate.now(clock), properties.emiDayOfMonth());
            rows = plan.stream().map(mapper::toResponse).toList();
            totalInterest = LoanCalculator.totalInterest(plan);
            projected = true;
        }
        return new LoanScheduleResponse(loan.getLoanNumber(), loan.getStatus(), projected, loan.getPrincipal(),
                loan.getAnnualRate(), loan.getEmi(), totalInterest, loan.getPrincipal().add(totalInterest), rows);
    }

    /** The customer accepts an APPROVED offer: money is disbursed and the schedule is fixed. */
    @Transactional
    public IdempotentResult<LoanResponse> accept(Long userId, Long loanId, String idempotencyKey) {
        return idempotencyService.execute(userId, idempotencyKey, OP_ACCEPT, new AcceptCommand(loanId),
                LoanResponse.class, () -> {
                    Loan loan = loanRepository.findByIdForUpdate(loanId)
                            .filter(l -> l.isOwnedBy(userId))
                            .orElseThrow(() -> new ResourceNotFoundException("Loan", loanId));
                    if (loan.getStatus() != LoanStatus.APPROVED) {
                        throw new BusinessRuleException("Loan %s cannot be accepted: it is %s"
                                .formatted(loan.getLoanNumber(), loan.getStatus()));
                    }
                    Long receivableId = systemAccounts.idOf(SystemAccount.LOAN_RECEIVABLE);
                    Long accountId = loan.getDisbursementAccount().getId();
                    LockedAccounts locked = ledgerService.lockInOrder(List.of(receivableId, accountId));
                    Account account = locked.get(accountId);
                    if (!account.isActive()) {
                        throw new BusinessRuleException(
                                "Account " + account.getAccountNumber() + " is " + account.getStatus());
                    }

                    LocalDate today = LocalDate.now(clock);
                    BankTransaction txn = transactionRepository.save(BankTransaction.of(TransactionType.LOAN_DISBURSAL,
                            loan.getPrincipal(), null, account, userId, "Disbursal of loan " + loan.getLoanNumber()));
                    ledgerService.post(txn, locked, List.of(Leg.debit(receivableId, loan.getPrincipal()),
                            Leg.credit(accountId, loan.getPrincipal())));
                    loan.disburse(today);
                    installmentRepository.saveAll(LoanCalculator.schedule(loan.getPrincipal(), loan.getAnnualRate(),
                                    loan.getTenureMonths(), today, properties.emiDayOfMonth())
                            .stream().map(row -> LoanInstallment.of(loan, row)).toList());

                    log.info("Loan {} disbursed: {} to account {}, {} EMIs of {}", loan.getLoanNumber(),
                            loan.getPrincipal(), account.getAccountNumber(), loan.getTenureMonths(), loan.getEmi());
                    auditService.record(AuditEvent.of(AuditAction.LOAN_DISBURSED, AuditEntityType.LOAN,
                            loan.getLoanNumber()).by(userId).amount(loan.getPrincipal())
                            .details("to " + account.getAccountNumber()));
                    return mapper.toResponse(loan);
                });
    }

    private BigDecimal existingEmis(Long userId) {
        return MoneyUtils.normalize(loanRepository.sumEmiByUserIdAndStatusIn(userId, LoanStatus.COMMITTED));
    }

    private Loan requireOwnLoan(Long userId, Long loanId) {
        return loanRepository.findByIdAndUserId(loanId, userId)
                .orElseThrow(() -> new ResourceNotFoundException("Loan", loanId));
    }

    private User requireUser(Long userId) {
        return userRepository.findById(userId).orElseThrow(() -> new ResourceNotFoundException("User", userId));
    }
}
