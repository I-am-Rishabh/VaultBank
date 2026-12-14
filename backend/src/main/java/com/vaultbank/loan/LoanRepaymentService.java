package com.vaultbank.loan;

import com.vaultbank.audit.AuditAction;
import com.vaultbank.audit.AuditEntityType;
import com.vaultbank.audit.AuditEvent;
import com.vaultbank.audit.AuditService;
import com.vaultbank.account.Account;
import com.vaultbank.credit.CreditBureauService;
import com.vaultbank.ledger.BankTransaction;
import com.vaultbank.ledger.BankTransactionRepository;
import com.vaultbank.ledger.LedgerService;
import com.vaultbank.ledger.Leg;
import com.vaultbank.ledger.LockedAccounts;
import com.vaultbank.ledger.SystemAccount;
import com.vaultbank.ledger.SystemAccounts;
import com.vaultbank.ledger.TransactionType;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Collects the due EMIs of ONE loan in one transaction (the job calls this per loan, so one
 * failure never blocks the others).
 * <pre>
 *   EMI paid: DEBIT customer (EMI + late fee)
 *             CREDIT INT-LOAN (principal part)  CREDIT INT-LOAN-INTEREST (interest)  CREDIT INT-LOAN-FEES (fee)
 * </pre>
 * Installments are paid strictly oldest first. On the first one the balance cannot cover:
 * the late fee is charged (once per installment), the installment and loan become OVERDUE,
 * the bureau is told, and collection stops. The next run retries, so a customer who tops up
 * the account is caught up automatically, fee included.
 * <p>
 * The late fee is income only when collected (cash basis), so charging it posts nothing to the ledger.
 * A frozen account cannot be debited, so its EMI counts as missed.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class LoanRepaymentService {

    public record CollectionResult(boolean skipped, int installmentsPaid, int installmentsMissed, boolean closed) {
        static final CollectionResult SKIPPED = new CollectionResult(true, 0, 0, false);
    }

    private final LoanRepository loanRepository;
    private final LoanInstallmentRepository installmentRepository;
    private final BankTransactionRepository transactionRepository;
    private final LedgerService ledgerService;
    private final SystemAccounts systemAccounts;
    private final CreditBureauService creditBureau;
    private final LoanProperties properties;
    private final AuditService auditService;

    @Transactional
    public CollectionResult collectDue(Long loanId, LocalDate businessDate) {
        Optional<Loan> claimed = loanRepository.findByIdForUpdateSkipLocked(loanId);
        if (claimed.isEmpty() || !claimed.get().getStatus().isRunning()) {
            return CollectionResult.SKIPPED; // busy elsewhere, or closed since the job listed it
        }
        Loan loan = claimed.get();
        List<LoanInstallment> due = installmentRepository.findUnpaidDue(loanId, businessDate);
        if (due.isEmpty()) {
            return CollectionResult.SKIPPED;
        }

        Long receivableId = systemAccounts.idOf(SystemAccount.LOAN_RECEIVABLE);
        Long interestId = systemAccounts.idOf(SystemAccount.LOAN_INTEREST_INCOME);
        Long feesId = systemAccounts.idOf(SystemAccount.LOAN_FEE_INCOME);
        Long accountId = loan.getDisbursementAccount().getId();
        LockedAccounts locked = ledgerService.lockInOrder(List.of(receivableId, interestId, feesId, accountId));
        Account account = locked.get(accountId);

        int paid = 0;
        int missed = 0;
        boolean behind = false;
        for (LoanInstallment installment : due) {
            BigDecimal amount = installment.amountDue();
            if (account.isActive() && account.getBalance().compareTo(amount) >= 0) {
                BankTransaction txn = transactionRepository.save(BankTransaction.of(TransactionType.LOAN_EMI, amount,
                        account, null, null, "EMI %d/%d of loan %s".formatted(installment.getInstallmentNumber(),
                                loan.getTenureMonths(), loan.getLoanNumber())));
                ledgerService.post(txn, locked, emiLegs(accountId, receivableId, interestId, feesId, installment));
                installment.markPaid(businessDate, txn.getId());
                loan.repayPrincipal(installment.getPrincipalComponent());
                auditService.record(AuditEvent.of(AuditAction.EMI_PAID, AuditEntityType.LOAN, loan.getLoanNumber())
                        .amount(amount).details("installment %d/%d".formatted(installment.getInstallmentNumber(),
                                loan.getTenureMonths())));
                paid++;
            } else {
                if (installment.markMissed(properties.lateFee())) {
                    creditBureau.reportMissedPayment(loan.getUser().getPan());
                    auditService.record(AuditEvent.of(AuditAction.EMI_MISSED, AuditEntityType.LOAN, loan.getLoanNumber())
                            .amount(amount).details("installment %d; balance %s; late fee %s".formatted(
                                    installment.getInstallmentNumber(), account.getBalance(), properties.lateFee())));
                    missed++;
                    log.warn("Loan {}: EMI {} of {} missed (account {} has {}); late fee {} charged",
                            loan.getLoanNumber(), installment.getInstallmentNumber(), amount,
                            account.getAccountNumber(), account.getBalance(), properties.lateFee());
                }
                behind = true;
                break; // strictly in order: never pay a later EMI while an earlier one is unpaid
            }
        }

        boolean closed = false;
        if (loan.getOutstandingPrincipal().signum() == 0) {
            loan.close(businessDate);
            closed = true;
            log.info("Loan {} fully repaid and closed", loan.getLoanNumber());
            auditService.record(AuditEvent.of(AuditAction.LOAN_CLOSED, AuditEntityType.LOAN, loan.getLoanNumber())
                    .amount(loan.getPrincipal()));
        } else if (behind) {
            loan.markOverdue();
        } else {
            loan.markCurrent();
        }
        return new CollectionResult(false, paid, missed, closed);
    }

    static List<Leg> emiLegs(Long accountId, Long receivableId, Long interestId, Long feesId, LoanInstallment i) {
        List<Leg> legs = new ArrayList<>(4);
        legs.add(Leg.debit(accountId, i.amountDue()));
        legs.add(Leg.credit(receivableId, i.getPrincipalComponent()));
        if (i.getInterestComponent().signum() > 0) {
            legs.add(Leg.credit(interestId, i.getInterestComponent()));
        }
        if (i.getLateFee().signum() > 0) {
            legs.add(Leg.credit(feesId, i.getLateFee()));
        }
        return legs;
    }
}
