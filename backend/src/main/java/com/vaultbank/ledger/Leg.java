package com.vaultbank.ledger;

import java.math.BigDecimal;

/** One side of a posting, as requested by a service: "debit account 7 by 500.00". */
public record Leg(Long accountId, EntryDirection direction, BigDecimal amount) {

    public static Leg debit(Long accountId, BigDecimal amount) {
        return new Leg(accountId, EntryDirection.DEBIT, amount);
    }

    public static Leg credit(Long accountId, BigDecimal amount) {
        return new Leg(accountId, EntryDirection.CREDIT, amount);
    }
}
