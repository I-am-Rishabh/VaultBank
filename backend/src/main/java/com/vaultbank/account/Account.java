package com.vaultbank.account;

import com.vaultbank.common.entity.AuditableEntity;
import com.vaultbank.common.exception.BusinessRuleException;
import com.vaultbank.common.util.MoneyUtils;
import com.vaultbank.user.User;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.math.BigDecimal;
import java.util.Objects;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * A customer (SAVINGS/CURRENT) or internal bank account.
 * <p>
 * {@code balance} is a cached total of this account's ledger entries, kept so that reads and
 * overdraft checks are O(1). It changes ONLY through {@link #credit}/{@link #debit}, which are
 * called ONLY by LedgerService while it holds a row lock, and always together with a ledger
 * entry. Reconciliation tests assert that balance equals SUM(ledger) for every account.
 */
@Getter
@Entity
@Table(name = "accounts")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Account extends AuditableEntity {

    public static final String DEFAULT_CURRENCY = "INR";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "account_number", nullable = false, updatable = false, length = 20)
    private String accountNumber;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id", updatable = false)
    private User user;

    @Enumerated(EnumType.STRING)
    @Column(name = "account_type", nullable = false, updatable = false, length = 20)
    private AccountType type;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private AccountStatus status;

    @Column(nullable = false, precision = 19, scale = 2)
    private BigDecimal balance;

    @Column(nullable = false, length = 3)
    private String currency;

    /** Optimistic version on top of pessimistic locks: a safety net if a code path ever forgets to lock. */
    @Version
    private long version;

    private Account(User user, AccountType type, String accountNumber) {
        this.user = user;
        this.type = type;
        this.accountNumber = accountNumber;
        this.status = AccountStatus.ACTIVE;
        this.balance = MoneyUtils.zero();
        this.currency = DEFAULT_CURRENCY;
    }

    public static Account open(User owner, AccountType type, String accountNumber) {
        Objects.requireNonNull(owner, "owner");
        if (type == AccountType.INTERNAL) {
            throw new IllegalArgumentException("Internal accounts are created by migrations only");
        }
        return new Account(owner, type, accountNumber);
    }

    public boolean isInternal() {
        return type == AccountType.INTERNAL;
    }

    public boolean isActive() {
        return status == AccountStatus.ACTIVE;
    }

    /** Reads the owner's id from the lazy proxy without loading the User row. */
    public boolean isOwnedBy(Long userId) {
        return user != null && user.getId().equals(userId);
    }

    /** Ledger use only. Credit increases a (customer) account's balance. */
    public void credit(BigDecimal amount) {
        requirePositive(amount);
        balance = MoneyUtils.normalize(balance.add(amount));
    }

    /**
     * Ledger use only. Customer accounts can never go negative (no overdraft); internal accounts
     * can, because they carry the bank's side of every customer balance.
     */
    public void debit(BigDecimal amount) {
        requirePositive(amount);
        if (!isInternal() && balance.compareTo(amount) < 0) {
            throw new BusinessRuleException("Insufficient balance");
        }
        balance = MoneyUtils.normalize(balance.subtract(amount));
    }

    public void freeze() {
        if (status != AccountStatus.ACTIVE) {
            throw new BusinessRuleException("Only an active account can be frozen (current status: " + status + ")");
        }
        status = AccountStatus.FROZEN;
    }

    public void unfreeze() {
        if (status != AccountStatus.FROZEN) {
            throw new BusinessRuleException("Only a frozen account can be unfrozen (current status: " + status + ")");
        }
        status = AccountStatus.ACTIVE;
    }

    private static void requirePositive(BigDecimal amount) {
        if (!MoneyUtils.isPositive(amount)) {
            throw new IllegalArgumentException("Ledger amounts must be positive: " + amount);
        }
    }
}
