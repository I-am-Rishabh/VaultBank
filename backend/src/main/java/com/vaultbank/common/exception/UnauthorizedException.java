package com.vaultbank.common.exception;

import org.springframework.http.HttpStatus;

/** 401: the credentials or refresh token are missing, invalid, expired or revoked. */
public class UnauthorizedException extends VaultBankException {

    public UnauthorizedException(String message) {
        super(HttpStatus.UNAUTHORIZED, message);
    }
}
