package com.vaultbank.fd;

import com.vaultbank.audit.AuditAction;
import com.vaultbank.audit.AuditEntityType;
import com.vaultbank.audit.AuditEvent;
import com.vaultbank.audit.AuditService;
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
import java.util.List;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Settles ONE matured FD per transaction. The job calls this once per FD, so a failure
 * (e.g. no rate slab for a renewal) rolls back only that FD and the rest still settle.
 * <p>
 * Idempotent by construction: the FD is re-read under lock and must still be ACTIVE and due.
 * Running the job twice, or on two instances at once, cannot pay anyone twice.
 * <pre>
 *   PAYOUT:     DEBIT INT-FD (principal)  DEBIT INT-FD-INTEREST (interest)  CREDIT savings (sum)
 *   AUTO_RENEW: DEBIT INT-FD-INTEREST (interest)  CREDIT INT-FD (interest)
 *               then a new FD whose principal = old maturity amount
 * </pre>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class FdMaturityService {

    public enum Outcome { PAID_OUT, RENEWED, SKIPPED }

    private final FixedDepositRepository fdRepository;
    private final BankTransactionRepository transactionRepository;
    private final LedgerService ledgerService;
    private final SystemAccounts systemAccounts;
    private final FdRateService rateService;
    private final AuditService auditService;

    @Transactional
    public Outcome settleIfDue(Long fdId, LocalDate businessDate) {
        Optional<FixedDeposit> claimed = fdRepository.findByIdForUpdateSkipLocked(fdId);
        if (claimed.isEmpty()) {
            return Outcome.SKIPPED; // someone else is working on it right now
        }
        FixedDeposit fd = claimed.get();
        if (!fd.isActive() || fd.getMaturityDate().isAfter(businessDate)) {
            return Outcome.SKIPPED; // already settled, or not due yet
        }
        return fd.getPayoutMode() == PayoutMode.PAYOUT ? payOut(fd) : renew(fd);
    }

    private Outcome payOut(FixedDeposit fd) {
        Long poolId = systemAccounts.idOf(SystemAccount.FD_POOL);
        Long interestId = systemAccounts.idOf(SystemAccount.FD_INTEREST_EXPENSE);
        Long savingsId = fd.getLinkedAccount().getId();
        LockedAccounts locked = ledgerService.lockInOrder(List.of(poolId, interestId, savingsId));

        // Credited even if the savings account is FROZEN: it is the customer's own money coming home
        BankTransaction txn = transactionRepository.save(BankTransaction.of(TransactionType.FD_MATURITY_PAYOUT,
                fd.getMaturityAmount(), null, locked.get(savingsId), null, "Maturity payout of FD " + fd.getFdNumber()));
        ledgerService.post(txn, locked,
                FdService.payoutLegs(poolId, interestId, savingsId, fd.getPrincipal(), fd.interestAtMaturity()));
        fd.payOutAtMaturity();
        log.info("FD {} matured: paid {} to account {}", fd.getFdNumber(), fd.getMaturityAmount(),
                locked.get(savingsId).getAccountNumber());
        auditService.record(AuditEvent.of(AuditAction.FD_MATURED, AuditEntityType.FIXED_DEPOSIT, fd.getFdNumber())
                .amount(fd.getMaturityAmount()).details("paid to " + locked.get(savingsId).getAccountNumber()));
        return Outcome.PAID_OUT;
    }

    private Outcome renew(FixedDeposit fd) {
        BigDecimal interest = fd.interestAtMaturity();
        if (interest.signum() > 0) {
            Long poolId = systemAccounts.idOf(SystemAccount.FD_POOL);
            Long interestId = systemAccounts.idOf(SystemAccount.FD_INTEREST_EXPENSE);
            LockedAccounts locked = ledgerService.lockInOrder(List.of(poolId, interestId));
            BankTransaction txn = transactionRepository.save(BankTransaction.of(TransactionType.FD_RENEWAL, interest,
                    null, null, null, "Interest capitalised on renewal of FD " + fd.getFdNumber()));
            ledgerService.post(txn, locked, List.of(Leg.debit(interestId, interest), Leg.credit(poolId, interest)));
        }
        fd.renewAtMaturity();

        // The new term starts ON the old maturity date (not "today"): if the job ran late, no days are lost
        LocalDate newStart = fd.getMaturityDate();
        RateBreakdown rate = rateService.rateFor(fd.getTenureMonths(), fd.getUser().isSeniorCitizen(newStart));
        FixedDeposit successor = fdRepository.save(FixedDeposit.open(
                FixedDeposit.formatNumber(fdRepository.nextFdNumberSequence()), fd.getUser(), fd.getLinkedAccount(),
                fd.getMaturityAmount(), rate, fd.getTenureMonths(), PayoutMode.AUTO_RENEW, newStart, fd));
        log.info("FD {} renewed as {}: {} for {} months at {}%", fd.getFdNumber(), successor.getFdNumber(),
                successor.getPrincipal(), successor.getTenureMonths(), successor.getAnnualRate());
        auditService.record(AuditEvent.of(AuditAction.FD_RENEWED, AuditEntityType.FIXED_DEPOSIT, fd.getFdNumber())
                .amount(successor.getPrincipal()).details("renewed as " + successor.getFdNumber()));
        return Outcome.RENEWED;
    }
}
