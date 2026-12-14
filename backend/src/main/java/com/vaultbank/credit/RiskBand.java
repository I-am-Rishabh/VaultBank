package com.vaultbank.credit;

/**
 * Score bands, as a bureau would label them. Pure classification: what a band MEANS for a loan
 * (rate premium, income multiple, review) is lending policy and lives in the loan package.
 */
public enum RiskBand {
    EXCELLENT(750, 900),
    GOOD(700, 749),
    FAIR(650, 699),
    POOR(300, 649);

    private final int minScore;
    private final int maxScore;

    RiskBand(int minScore, int maxScore) {
        this.minScore = minScore;
        this.maxScore = maxScore;
    }

    public static RiskBand of(int score) {
        for (RiskBand band : values()) {
            if (score >= band.minScore && score <= band.maxScore) {
                return band;
            }
        }
        throw new IllegalArgumentException("Credit score out of range 300-900: " + score);
    }

    public int minScore() {
        return minScore;
    }

    public int maxScore() {
        return maxScore;
    }
}
