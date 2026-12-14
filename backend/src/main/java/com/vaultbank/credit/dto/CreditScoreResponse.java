package com.vaultbank.credit.dto;

import com.vaultbank.credit.RiskBand;
import java.time.Instant;

public record CreditScoreResponse(int score, RiskBand band, int missedPayments, String bureau, Instant asOf) {
}
