package com.vaultbank.credit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class MockCreditBureauServiceTest {

    @ParameterizedTest(name = "{0} -> {1}")
    @CsvSource({"ABCDE0780F, 780", "ABCDE0300F, 300", "ABCDE0900F, 900", "ZZZZZ0649Z, 649", "ZZZZZ0650Z, 650"})
    void sandboxPansScoreExactlyTheirDigits(String pan, int score) {
        assertThat(MockCreditBureauService.initialScore(pan)).isEqualTo(score);
    }

    @Test
    void otherPansGetAStableHashedScoreInRange() {
        Set<Integer> seen = new HashSet<>();
        for (int i = 0; i < 300; i++) {
            String pan = "PQRS%c%04d%c".formatted('A' + i % 26, 1000 + i, 'A' + i % 7); // digits 1000+: not sandbox
            int score = MockCreditBureauService.initialScore(pan);
            assertThat(score).isBetween(300, 900);
            assertThat(MockCreditBureauService.initialScore(pan)).isEqualTo(score); // deterministic
            seen.add(score);
        }
        assertThat(seen.size()).as("scores should be spread out, not clustered").isGreaterThan(150);
    }

    @ParameterizedTest(name = "{0} -> {1}")
    @CsvSource({"900, EXCELLENT", "750, EXCELLENT", "749, GOOD", "700, GOOD", "699, FAIR", "650, FAIR",
            "649, POOR", "300, POOR"})
    void riskBandBoundaries(int score, RiskBand band) {
        assertThat(RiskBand.of(score)).isEqualTo(band);
    }

    @Test
    void scoresOutsideTheScaleAreRefused() {
        assertThatThrownBy(() -> RiskBand.of(299)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> RiskBand.of(901)).isInstanceOf(IllegalArgumentException.class);
    }
}
