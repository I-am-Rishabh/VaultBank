package com.vaultbank.transaction;

import com.vaultbank.audit.AuditAction;
import com.vaultbank.audit.AuditEntityType;
import com.vaultbank.audit.AuditEvent;
import com.vaultbank.audit.AuditService;
import com.vaultbank.account.Account;
import com.vaultbank.common.exception.BusinessRuleException;
import com.vaultbank.common.exception.ResourceNotFoundException;
import com.vaultbank.common.web.PageResponse;
import com.vaultbank.common.web.Pageables;
import com.vaultbank.ledger.BankTransaction;
import com.vaultbank.ledger.BankTransactionRepository;
import com.vaultbank.ledger.LedgerService;
import com.vaultbank.ledger.Leg;
import com.vaultbank.ledger.LockedAccounts;
import com.vaultbank.ledger.SystemAccount;
import com.vaultbank.ledger.SystemAccounts;
import com.vaultbank.ledger.TransactionStatus;
import com.vaultbank.transaction.dto.TransactionResponse;
import java.time.Clock;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Admin decision on held high-value transfers (endpoints: TransferAdminController).
 * Approve: suspense to beneficiary. Reject: suspense back to the sender.
 * Either way the suspense account nets to zero for that transfer, and the journal stays balanced.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class TransferReviewService {

    private static final Set<String> SORTABLE = Set.of("createdAt", "amount");
    private static final Sort DEFAULT_SORT = Sort.by(Sort.Direction.ASC, "createdAt"); // oldest first: a queue

    private final BankTransactionRepository transactionRepository;
    private final LedgerService ledgerService;
    private final SystemAccounts systemAccounts;
    private final TransactionMapper mapper;
    private final Clock clock;
    private final AuditService auditService;

    @Transactional(readOnly = true)
    public PageResponse<TransactionResponse> pendingReview(Pageable pageable) {
        return PageResponse.from(
                transactionRepository.findByStatus(TransactionStatus.PENDING_REVIEW,
                        Pageables.sanitize(pageable, SORTABLE, DEFAULT_SORT)),
                t -> mapper.toResponse(t, null));
    }

    @Transactional
    public TransactionResponse approve(UUID reference, Long adminId, String remarks) {
        BankTransaction txn = lockPending(reference);
        Long holdId = systemAccounts.idOf(SystemAccount.TRANSFER_HOLD);
        Long destinationId = txn.getDestinationAccount().getId();

        LockedAccounts locked = ledgerService.lockInOrder(List.of(holdId, destinationId));
        Account destination = locked.get(destinationId);
        if (!destination.isActive()) {
            throw new BusinessRuleException("The beneficiary account is " + destination.getStatus()
                    + "; reject this transfer to refund the sender");
        }
        ledgerService.post(txn, locked, List.of(Leg.debit(holdId, txn.getAmount()), Leg.credit(destinationId, txn.getAmount())));
        txn.approve(adminId, remarks, clock.instant());
        log.info("Admin {} approved held transfer {}", adminId, reference);
        auditService.record(AuditEvent.of(AuditAction.TRANSFER_APPROVED, AuditEntityType.TRANSACTION, reference)
                .by(adminId).amount(txn.getAmount()).details(remarks));
        return mapper.toResponse(txn, null);
    }

    @Transactional
    public TransactionResponse reject(UUID reference, Long adminId, String remarks) {
        BankTransaction txn = lockPending(reference);
        Long holdId = systemAccounts.idOf(SystemAccount.TRANSFER_HOLD);
        Long sourceId = txn.getSourceAccount().getId();

        // The refund goes back even to a frozen account: it is the customer's own money returning
        LockedAccounts locked = ledgerService.lockInOrder(List.of(holdId, sourceId));
        ledgerService.post(txn, locked, List.of(Leg.debit(holdId, txn.getAmount()), Leg.credit(sourceId, txn.getAmount())));
        txn.reject(adminId, remarks, clock.instant());
        log.info("Admin {} rejected held transfer {}: funds returned to source", adminId, reference);
        auditService.record(AuditEvent.of(AuditAction.TRANSFER_REJECTED, AuditEntityType.TRANSACTION, reference)
                .by(adminId).amount(txn.getAmount()).details(remarks));
        return mapper.toResponse(txn, null);
    }

    /** The journal row lock stops two admins deciding the same transfer at the same time. */
    private BankTransaction lockPending(UUID reference) {
        BankTransaction txn = transactionRepository.findByReferenceForUpdate(reference)
                .orElseThrow(() -> new ResourceNotFoundException("Transaction", reference));
        if (!txn.isPendingReview()) {
            throw new BusinessRuleException("Transaction is not awaiting review (status: " + txn.getStatus() + ")");
        }
        return txn;
    }
}
