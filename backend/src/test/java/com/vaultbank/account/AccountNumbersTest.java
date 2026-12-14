package com.vaultbank.account;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class AccountNumbersTest {

    @Test
    void appendsLuhnCheckDigitToSequenceValue() {
        assertThat(AccountNumbers.fromSequence(1_000_000_001L)).isEqualTo("10000000017");
        // The textbook Luhn example: payload 7992739871 has check digit 3
        assertThat(AccountNumbers.luhnCheckDigit("7992739871")).isEqualTo(3);
    }

    @Test
    void generatedNumbersAreValid() {
        for (long seq = 1_000_000_001L; seq < 1_000_000_501L; seq++) {
            assertThat(AccountNumbers.isValid(AccountNumbers.fromSequence(seq))).isTrue();
        }
    }

    @Test
    void detectsSingleDigitTypos() {
        String valid = AccountNumbers.fromSequence(1_234_567_890L);
        for (int pos = 0; pos < valid.length(); pos++) {
            for (char d = '0'; d <= '9'; d++) {
                if (d == valid.charAt(pos)) {
                    continue;
                }
                String typo = valid.substring(0, pos) + d + valid.substring(pos + 1);
                assertThat(AccountNumbers.isValid(typo)).as("typo %s", typo).isFalse();
            }
        }
    }

    @Test
    void detectsAdjacentSwap() {
        String valid = AccountNumbers.fromSequence(1_000_000_012L); // "1000000012" + check
        String swapped = valid.substring(0, 8) + valid.charAt(9) + valid.charAt(8) + valid.substring(10);
        assertThat(swapped).isNotEqualTo(valid);
        assertThat(AccountNumbers.isValid(swapped)).isFalse();
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "1000000001", "100000000170", "1000000001A", "INT-CASH", "abcdefghijk"})
    void rejectsMalformedNumbers(String candidate) {
        assertThat(AccountNumbers.isValid(candidate)).isFalse();
    }
}
