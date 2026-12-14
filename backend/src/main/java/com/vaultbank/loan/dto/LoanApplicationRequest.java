package com.vaultbank.loan.dto;

import com.vaultbank.loan.LoanType;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;

public record LoanApplicationRequest(
        @Schema(example = "PERSONAL")
        @NotNull LoanType loanType,
        @Schema(example = "300000.00")
        @NotNull @DecimalMin("1000.00") @DecimalMax("100000000.00") @Digits(integer = 9, fraction = 2)
        BigDecimal amount,
        @Schema(example = "24")
        @NotNull @Min(1) @Max(360)
        Integer tenureMonths,
        @Schema(example = "3", description = "One of your accounts: receives the loan and pays the EMIs")
        @NotNull Long disbursementAccountId) {
}
