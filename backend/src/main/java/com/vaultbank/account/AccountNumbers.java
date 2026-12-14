package com.vaultbank.account;

/**
 * Account numbers: 10 digits from a DB sequence plus a Luhn check digit (11 digits in total).
 * The check digit catches every single-digit typo and most adjacent swaps when a customer
 * types a beneficiary's number, so such mistakes are rejected before reaching the database
 * and money cannot go to a wrong-but-existing account. Card numbers use the same scheme.
 */
public final class AccountNumbers {

    public static final int LENGTH = 11;

    private AccountNumbers() {
    }

    public static String fromSequence(long sequenceValue) {
        String payload = Long.toString(sequenceValue);
        return payload + luhnCheckDigit(payload);
    }

    public static boolean isValid(String accountNumber) {
        if (accountNumber == null || accountNumber.length() != LENGTH || !accountNumber.chars().allMatch(Character::isDigit)) {
            return false;
        }
        String payload = accountNumber.substring(0, LENGTH - 1);
        return luhnCheckDigit(payload) == accountNumber.charAt(LENGTH - 1) - '0';
    }

    /** Doubles every second digit starting from the right of the payload (the check digit goes after it). */
    static int luhnCheckDigit(String payload) {
        int sum = 0;
        boolean doubleIt = true;
        for (int i = payload.length() - 1; i >= 0; i--) {
            int digit = payload.charAt(i) - '0';
            if (doubleIt) {
                digit *= 2;
                if (digit > 9) {
                    digit -= 9;
                }
            }
            sum += digit;
            doubleIt = !doubleIt;
        }
        return (10 - sum % 10) % 10;
    }
}
