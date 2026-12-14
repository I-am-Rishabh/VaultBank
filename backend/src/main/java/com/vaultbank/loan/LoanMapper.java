package com.vaultbank.loan;

import com.vaultbank.loan.dto.InstallmentResponse;
import com.vaultbank.loan.dto.LoanProductResponse;
import com.vaultbank.loan.dto.LoanResponse;
import org.springframework.stereotype.Component;

@Component
public class LoanMapper {

    public LoanResponse toResponse(Loan loan) {
        return new LoanResponse(
                loan.getId(),
                loan.getLoanNumber(),
                loan.getLoanType(),
                loan.getPrincipal(),
                loan.getTenureMonths(),
                loan.getAnnualRate(),
                loan.getEmi(),
                loan.getCreditScore(),
                loan.getRiskBand(),
                loan.getFoir(),
                loan.getStatus(),
                loan.getDecisionReason(),
                loan.getReviewRemarks(),
                loan.getDisbursementAccount().getAccountNumber(),
                loan.getOutstandingPrincipal(),
                loan.getCreatedAt(),
                loan.getDecidedAt(),
                loan.getDisbursedOn(),
                loan.getClosedOn());
    }

    public InstallmentResponse toResponse(LoanInstallment i) {
        return new InstallmentResponse(i.getInstallmentNumber(), i.getDueDate(), i.getEmiAmount(),
                i.getPrincipalComponent(), i.getInterestComponent(), i.getClosingBalance(), i.getStatus(),
                i.getLateFee(), i.getPaidOn());
    }

    public InstallmentResponse toResponse(ScheduledInstallment row) {
        return new InstallmentResponse(row.number(), row.dueDate(), row.emi(), row.principal(), row.interest(),
                row.closingBalance(), null, null, null);
    }

    public LoanProductResponse toResponse(LoanProduct p) {
        return new LoanProductResponse(p.getLoanType(), p.getBaseRate(), p.getMinAmount(), p.getMaxAmount(),
                p.getMinTenureMonths(), p.getMaxTenureMonths());
    }
}
