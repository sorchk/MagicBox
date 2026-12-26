package com.magicbox.webview;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.security.spec.InvalidKeySpecException;
import java.util.Base64;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

/**
 * Pure-Java validation and salted hashing helpers for the app lock.
 */
final class LockCredentials {
    static final int MIN_PASSWORD_LENGTH = 4;
    static final int MIN_PATTERN_LENGTH = 4;
    static final int MAX_PATTERN_LENGTH = 9;
    static final int PBKDF2_ITERATIONS = 120_000;
    static final int HASH_BITS = 256;
    private static final int SALT_BYTES = 16;
    private static final String ALGORITHM = "PBKDF2WithHmacSHA256";
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final Base64.Encoder ENCODER = Base64.getEncoder();
    private static final Base64.Decoder DECODER = Base64.getDecoder();

    private LockCredentials() {
    }

    static boolean isValidPassword(String password) {
        return password != null
                && password.length() >= MIN_PASSWORD_LENGTH
                && !password.trim().isEmpty();
    }

    static boolean isValidPattern(String pattern) {
        if (pattern == null
                || pattern.length() < MIN_PATTERN_LENGTH
                || pattern.length() > MAX_PATTERN_LENGTH) {
            return false;
        }
        boolean[] seen = new boolean[9];
        for (int index = 0; index < pattern.length(); index += 1) {
            char value = pattern.charAt(index);
            if (value < '1' || value > '9') {
                return false;
            }
            int dot = value - '1';
            if (seen[dot]) {
                return false;
            }
            seen[dot] = true;
        }
        return true;
    }

    static String newSalt() {
        byte[] salt = new byte[SALT_BYTES];
        RANDOM.nextBytes(salt);
        return ENCODER.encodeToString(salt);
    }

    static String hash(String secret, String saltBase64) {
        if (secret == null || saltBase64 == null) {
            throw new IllegalArgumentException("secret and salt are required");
        }
        return ENCODER.encodeToString(
                derive(secret, saltBase64, PBKDF2_ITERATIONS, HASH_BITS));
    }

    static boolean verify(String secret, String saltBase64, String expectedHashBase64) {
        if (secret == null || saltBase64 == null || expectedHashBase64 == null) {
            return false;
        }
        try {
            byte[] expected = DECODER.decode(expectedHashBase64);
            byte[] actual = derive(secret, saltBase64, PBKDF2_ITERATIONS, HASH_BITS);
            return MessageDigest.isEqual(expected, actual);
        } catch (IllegalArgumentException error) {
            return false;
        }
    }

    private static byte[] derive(
            String secret, String saltBase64, int iterations, int keyBits) {
        byte[] salt = DECODER.decode(saltBase64);
        char[] chars = secret.toCharArray();
        PBEKeySpec spec = null;
        try {
            spec = new PBEKeySpec(chars, salt, iterations, keyBits);
            SecretKeyFactory factory = SecretKeyFactory.getInstance(ALGORITHM);
            return factory.generateSecret(spec).getEncoded();
        } catch (NoSuchAlgorithmException | InvalidKeySpecException error) {
            throw new IllegalStateException("Unable to hash app lock credential", error);
        } finally {
            if (spec != null) {
                spec.clearPassword();
            }
            java.util.Arrays.fill(chars, '\0');
        }
    }
}
