package com.vaultbank.ledger;

import com.vaultbank.account.Account;
import com.vaultbank.account.AccountRepository;
import com.vaultbank.common.exception.ResourceNotFoundException;
import com.vaultbank.common.util.MoneyUtils;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * The ONLY code that changes account balances.
 * <p>
 * <b>Deadlock prevention:</b> {@link #lockInOrder} always locks rows in ascending id order.
 * Without it, transfer A to B (locks A, waits for B) running alongside B to A (locks B, waits
 * for A) would deadlock. With one global order, every transaction waits in the same direction,
 * so no cycle can form.
 * <p>
 * Both methods are propagation MANDATORY: the locks, balance updates and entries must belong
 * to the caller's transaction. Calling them without one is a bug and fails immediately.
 */
@Service
@RequiredArgsConstructor
public class LedgerService {

    private final AccountRepository accountRepository;
    private final LedgerEntryRepository ledgerEntryRepository;

    @Transactional(propagation = Propagation.MANDATORY)
    public LockedAccounts lockInOrder(Collection<Long> accountIds) {
        Map<Long, Account> locked = new LinkedHashMap<>();
        for (Long id : new TreeSet<>(accountIds)) { // TreeSet: sorted ascending and de-duplicated
            locked.put(id, accountRepository.findByIdForUpdate(id)
                    .orElseThrow(() -> new ResourceNotFoundException("Account", id)));
        }
        return LockedAccounts.of(locked);
    }

    /**
     * Applies balanced legs: updates each locked account's balance and appends one entry per leg
     * with the resulting running balance. Imbalance is a programming error, never user input,
     * so it fails loudly here. A DB trigger re-checks it at commit as well.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public List<LedgerEntry> post(BankTransaction transaction, LockedAccounts accounts, List<Leg> legs) {
        requireBalanced(legs);
        List<LedgerEntry> entries = new ArrayList<>(legs.size());
        for (Leg leg : legs) {
            Account account = accounts.get(leg.accountId());
            BigDecimal amount = MoneyUtils.normalize(leg.amount());
            if (leg.direction() == EntryDirection.DEBIT) {
                account.debit(amount);
            } else {
                account.credit(amount);
            }
            entries.add(new LedgerEntry(transaction, account, leg.direction(), amount, account.getBalance()));
        }
        return ledgerEntryRepository.saveAll(entries);
    }

    static void requireBalanced(List<Leg> legs) {
        if (legs.size() < 2) {
            throw new IllegalArgumentException("A posting needs at least one debit and one credit");
        }
        BigDecimal debits = BigDecimal.ZERO;
        BigDecimal credits = BigDecimal.ZERO;
        for (Leg leg : legs) {
            if (!MoneyUtils.isPositive(leg.amount())) {
                throw new IllegalArgumentException("Leg amounts must be positive: " + leg);
            }
            if (leg.direction() == EntryDirection.DEBIT) {
                debits = debits.add(leg.amount());
            } else {
                credits = credits.add(leg.amount());
            }
        }
        if (debits.compareTo(credits) != 0) {
            throw new IllegalArgumentException("Unbalanced posting: debits %s != credits %s".formatted(debits, credits));
        }
    }
}
