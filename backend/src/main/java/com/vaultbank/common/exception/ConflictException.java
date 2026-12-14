package com.vaultbank.common.exception;

import org.springframework.http.HttpStatus;

/**
 * 409: the request conflicts with current state, e.g. an email that is already registered,
 * or an Idempotency-Key reused with a different request body.
 */
public class ConflictException extends VaultBankException {

    public ConflictException(String message) {
        super(HttpStatus.CONFLICT, message);
    }
}
