package com.vaultbank.common.exception;

import org.springframework.http.HttpStatus;

/**
 * 422: the request is well-formed but breaks a banking rule
 * (insufficient funds, daily limit exceeded, account frozen, invalid loan status change).
 */
public class BusinessRuleException extends VaultBankException {

    public BusinessRuleException(String message) {
        super(HttpStatus.UNPROCESSABLE_CONTENT, message);
    }
}
