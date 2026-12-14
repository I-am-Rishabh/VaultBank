package com.vaultbank.fd;

import com.vaultbank.fd.dto.FdResponse;
import org.springframework.stereotype.Component;

@Component
public class FdMapper {

    public FdResponse toResponse(FixedDeposit fd) {
        return new FdResponse(
                fd.getId(),
                fd.getFdNumber(),
                fd.getLinkedAccount().getAccountNumber(),
                fd.getPrincipal(),
                fd.getAnnualRate(),
                fd.isSeniorCitizenBonus(),
                fd.getTenureMonths(),
                fd.getPayoutMode(),
                fd.getStartDate(),
                fd.getMaturityDate(),
                fd.getMaturityAmount(),
                fd.interestAtMaturity(),
                fd.getStatus(),
                fd.getClosedOn(),
                fd.getInterestPaid(),
                fd.getAmountPaid(),
                fd.getRenewedFrom() == null ? null : fd.getRenewedFrom().getFdNumber());
    }
}
