package com.vaultbank.common.idempotency;

/** The response plus whether it was replayed from an earlier request with the same key. */
public record IdempotentResult<T>(T value, boolean replayed) {

    public static <T> IdempotentResult<T> fresh(T value) {
        return new IdempotentResult<>(value, false);
    }

    public static <T> IdempotentResult<T> replayed(T value) {
        return new IdempotentResult<>(value, true);
    }
}
