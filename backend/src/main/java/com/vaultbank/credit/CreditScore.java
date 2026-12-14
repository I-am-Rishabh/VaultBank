package com.vaultbank.credit;

import java.time.Instant;

/**
 * A bureau's answer, as an immutable value. Callers never see a JPA entity, so a real bureau
 * client (an HTTP call to CIBIL, Experian, ...) can return the same type without touching our tables.
 */
public record CreditScore(String pan, int score, int missedPayments, String bureau, Instant asOf) {

    public static final int MIN = 300;
    public static final int MAX = 900;
}
