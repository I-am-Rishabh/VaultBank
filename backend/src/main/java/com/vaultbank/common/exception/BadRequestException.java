package com.vaultbank.common.exception;

import org.springframework.http.HttpStatus;

/** 400: a request that is syntactically valid but semantically malformed (e.g. from-date after to-date). */
public class BadRequestException extends VaultBankException {

    public BadRequestException(String message) {
        super(HttpStatus.BAD_REQUEST, message);
    }
}
