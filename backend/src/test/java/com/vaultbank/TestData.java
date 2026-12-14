package com.vaultbank;

import com.vaultbank.auth.dto.RegisterRequest;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.atomic.AtomicLong;

/** Unique, valid registration data, so tests never collide in the shared database. */
public final class TestData {

    public static final String PASSWORD = "Str0ng@Pass";
    private static final AtomicLong SEQUENCE = new AtomicLong(System.nanoTime() % 1_000_000_000L);
    private static final String LETTERS = "ABCDEFGHIJKLMNOPQRSTUVWXYZ";

    private TestData() {
    }

    public static RegisterRequest randomRegistration() {
        return randomRegistration(LocalDate.of(1990, 1, 1));
    }

    public static RegisterRequest randomRegistration(LocalDate dateOfBirth) {
        long n = SEQUENCE.incrementAndGet();
        return new RegisterRequest("Test User", "user" + n + "@example.com", randomPhone(), randomPan(),
                dateOfBirth, new BigDecimal("75000.00"), PASSWORD);
    }

    /** A customer whose mock-bureau score is exactly {@code creditScore} (sandbox PAN), with the given income. */
    public static RegisterRequest registrationWithScore(int creditScore, String monthlyIncome) {
        long n = SEQUENCE.incrementAndGet();
        return new RegisterRequest("Test User", "user" + n + "@example.com", randomPhone(), randomPanWithScore(creditScore),
                LocalDate.of(1990, 1, 1), new BigDecimal(monthlyIncome), PASSWORD);
    }

    /** Sandbox PAN for the mock bureau: digits 0300-0900 are the score. Random letters keep it unique. */
    public static String randomPanWithScore(int creditScore) {
        ThreadLocalRandom r = ThreadLocalRandom.current();
        StringBuilder pan = new StringBuilder();
        for (int i = 0; i < 5; i++) {
            pan.append(LETTERS.charAt(r.nextInt(26)));
        }
        return pan.append(String.format("%04d", creditScore)).append(LETTERS.charAt(r.nextInt(26))).toString();
    }

    public static String randomPhone() {
        return "9" + String.format("%09d", ThreadLocalRandom.current().nextLong(1_000_000_000L));
    }

    public static String randomPan() {
        ThreadLocalRandom r = ThreadLocalRandom.current();
        StringBuilder pan = new StringBuilder();
        for (int i = 0; i < 5; i++) {
            pan.append(LETTERS.charAt(r.nextInt(26)));
        }
        return pan.append(String.format("%04d", r.nextInt(10_000))).append(LETTERS.charAt(r.nextInt(26))).toString();
    }
}
