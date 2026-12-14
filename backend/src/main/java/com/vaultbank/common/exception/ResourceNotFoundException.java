package com.vaultbank.common.exception;

import org.springframework.http.HttpStatus;

/** 404: the requested entity does not exist (or is not visible to the caller). */
public class ResourceNotFoundException extends VaultBankException {

    public ResourceNotFoundException(String message) {
        super(HttpStatus.NOT_FOUND, message);
    }

    public ResourceNotFoundException(String resource, Object identifier) {
        this("%s not found: %s".formatted(resource, identifier));
    }
}
