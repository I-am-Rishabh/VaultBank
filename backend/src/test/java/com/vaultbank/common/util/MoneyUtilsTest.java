package com.vaultbank.common.util;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatNullPointerException;

import java.math.BigDecimal;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class MoneyUtilsTest {

    @ParameterizedTest(name = "{0} -> {1}")
    @CsvSource({
            "10.125, 10.12",   // .5 rounds to the even neighbour (2)
            "10.135, 10.14",   // .5 rounds to the even neighbour (4)
            "10.126, 10.13",
            "-10.125, -10.12",
            "5, 5.00"
    })
    void normalizeUsesBankersRounding(String input, String expected) {
        assertThat(MoneyUtils.normalize(new BigDecimal(input))).isEqualTo(new BigDecimal(expected));
    }

    @Test
    void ofAlwaysProducesScaleTwo() {
        assertThat(MoneyUtils.of("100").scale()).isEqualTo(2);
        assertThat(MoneyUtils.zero()).isEqualTo(new BigDecimal("0.00"));
    }

    @Test
    void comparisonsIgnoreScale() {
        assertThat(MoneyUtils.isGreaterOrEqual(new BigDecimal("10.0"), new BigDecimal("10.00"))).isTrue();
        assertThat(MoneyUtils.isPositive(new BigDecimal("0.00"))).isFalse();
        assertThat(MoneyUtils.isPositive(null)).isFalse();
        assertThat(MoneyUtils.isPositive(new BigDecimal("0.01"))).isTrue();
    }

    @Test
    void periodicRateConvertsAnnualPercent() {
        // 12% a year = 1% a month = 0.01
        assertThat(MoneyUtils.periodicRate(new BigDecimal("12"), 12)).isEqualByComparingTo("0.01");
        // 8% a year compounded quarterly = 0.02 per quarter
        assertThat(MoneyUtils.periodicRate(new BigDecimal("8"), 4)).isEqualByComparingTo("0.02");
    }

    @Test
    void normalizeRejectsNull() {
        assertThatNullPointerException().isThrownBy(() -> MoneyUtils.normalize(null));
    }
}
