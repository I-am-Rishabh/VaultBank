package com.vaultbank.common.exception;

import lombok.Getter;
import org.springframework.http.HttpStatus;

/**
 * Base class for expected, domain-level failures. Each subclass maps to one HTTP status,
 * so services throw meaningful exceptions and never deal with HTTP themselves.
 * Unchecked on purpose: Spring rolls back @Transactional methods on RuntimeException.
 */
@Getter
public abstract class VaultBankException extends RuntimeException {

    private final HttpStatus status;

    protected VaultBankException(HttpStatus status, String message) {
        super(message);
        this.status = status;
    }
}
