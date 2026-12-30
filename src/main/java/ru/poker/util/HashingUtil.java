package ru.poker.util;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

/** Утилита вычисления SHA-256 отпечатка запроса. */
public final class HashingUtil {
    private static final String ALGORITHM = "SHA-256";

    private HashingUtil() {
    }

    public static byte[] sha256(final String value) {
        try {
            return MessageDigest.getInstance(ALGORITHM)
                    .digest(value.getBytes(StandardCharsets.UTF_8));
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException("В JVM отсутствует SHA-256", impossible);
        }
    }
}
