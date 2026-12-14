package com.vaultbank.common.util;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

/**
 * SHA-256 for refresh tokens and idempotency request fingerprints. A fast hash is right here,
 * unlike for passwords: tokens are 256 bits of randomness, so there is nothing to brute-force,
 * and lookups by hash stay O(1) through a unique index.
 */
public final class HashUtils {

    private HashUtils() {
    }

    public static String sha256Hex(String value) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is guaranteed by the JDK", e);
        }
    }
}
