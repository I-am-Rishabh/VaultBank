package com.vaultbank.transaction;

import com.vaultbank.account.AccountRepository;
import com.vaultbank.common.exception.BadRequestException;
import com.vaultbank.common.exception.ResourceNotFoundException;
import com.vaultbank.common.web.PageResponse;
import com.vaultbank.common.web.Pageables;
import com.vaultbank.ledger.BankTransaction;
import com.vaultbank.ledger.BankTransactionRepository;
import com.vaultbank.ledger.LedgerEntry;
import com.vaultbank.ledger.LedgerEntryRepository;
import com.vaultbank.ledger.TransactionType;
import com.vaultbank.transaction.dto.StatementEntryResponse;
import com.vaultbank.transaction.dto.TransactionResponse;
import java.time.Clock;
import java.time.LocalDate;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Read side: statements are built from ledger entries (the source of truth), so what a customer
 * sees always matches the money actually moved, including the running balance on each line.
 */
@Service
@RequiredArgsConstructor
public class TransactionHistoryService {

    private static final Set<String> SORTABLE = Set.of("createdAt", "amount");
    private static final Sort DEFAULT_SORT = Sort.by(Sort.Direction.DESC, "createdAt");

    private final LedgerEntryRepository ledgerEntryRepository;
    private final BankTransactionRepository transactionRepository;
    private final AccountRepository accountRepository;
    private final TransactionMapper mapper;
    private final Clock clock;

    /**
     * @param accountId optional: one of the caller's accounts; if null, all of them
     * @param from      optional: inclusive bank-local date
     * @param to        optional: inclusive bank-local date
     */
    @Transactional(readOnly = true)
    public PageResponse<StatementEntryResponse> history(Long userId, Long accountId, TransactionType type,
                                                        LocalDate from, LocalDate to, Pageable pageable) {
        if (from != null && to != null && from.isAfter(to)) {
            throw new BadRequestException("'from' must not be after 'to'");
        }
        Specification<LedgerEntry> spec = LedgerEntrySpecifications.ownedBy(userId);
        if (accountId != null) {
            accountRepository.findRefById(accountId)
                    .filter(ref -> ref.isOwnedBy(userId))
                    .orElseThrow(() -> new ResourceNotFoundException("Account", accountId));
            spec = spec.and(LedgerEntrySpecifications.forAccount(accountId));
        }
        if (type != null) {
            spec = spec.and(LedgerEntrySpecifications.ofType(type));
        }
        if (from != null) {
            spec = spec.and(LedgerEntrySpecifications.createdFrom(from.atStartOfDay(clock.getZone()).toInstant()));
        }
        if (to != null) {
            spec = spec.and(LedgerEntrySpecifications.createdBefore(to.plusDays(1).atStartOfDay(clock.getZone()).toInstant()));
        }
        return PageResponse.from(
                ledgerEntryRepository.findAll(spec, Pageables.sanitize(pageable, SORTABLE, DEFAULT_SORT)),
                mapper::toStatementEntry);
    }

    /** Visible to the initiator and to the owners of either account involved. */
    @Transactional(readOnly = true)
    public TransactionResponse get(Long userId, UUID reference) {
        BankTransaction txn = transactionRepository.findByReference(reference)
                .filter(t -> involves(t, userId))
                .orElseThrow(() -> new ResourceNotFoundException("Transaction", reference));
        return mapper.toResponse(txn, null);
    }

    private static boolean involves(BankTransaction t, Long userId) {
        return userId.equals(t.getInitiatedById())
                || (t.getSourceAccount() != null && t.getSourceAccount().isOwnedBy(userId))
                || (t.getDestinationAccount() != null && t.getDestinationAccount().isOwnedBy(userId));
    }
}
