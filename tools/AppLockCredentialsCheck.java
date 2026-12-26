package com.magicbox.webview;

import java.util.Base64;

public final class AppLockCredentialsCheck {
    public static void main(String[] args) {
        check(!LockCredentials.isValidPassword(null), "null password");
        check(!LockCredentials.isValidPassword("abc"), "short password");
        check(!LockCredentials.isValidPassword("    "), "blank password");
        check(LockCredentials.isValidPassword("1234"), "valid password");
        check(LockCredentials.isValidPassword("  pass  "), "padded password");

        check(!LockCredentials.isValidPattern(null), "null pattern");
        check(!LockCredentials.isValidPattern("123"), "short pattern");
        check(!LockCredentials.isValidPattern("1231"), "repeated dot");
        check(!LockCredentials.isValidPattern("1230"), "invalid dot");
        check(!LockCredentials.isValidPattern("1234567891"), "long pattern");
        check(LockCredentials.isValidPattern("1234"), "valid pattern");
        check(LockCredentials.isValidPattern("123456789"), "full pattern");

        String salt = LockCredentials.newSalt();
        check(Base64.getDecoder().decode(salt).length == 16, "salt length");
        String hash = LockCredentials.hash("correct horse", salt);
        check(Base64.getDecoder().decode(hash).length == 32, "hash length");
        check(hash.equals(LockCredentials.hash("correct horse", salt)),
                "hash is deterministic");
        check(!hash.equals(LockCredentials.hash("correct horse", LockCredentials.newSalt())),
                "hash is salted");
        check(LockCredentials.verify("correct horse", salt, hash), "verify hash");
        check(!LockCredentials.verify("wrong horse", salt, hash), "reject wrong hash");
        check(!LockCredentials.verify("correct horse", salt, "not base64"),
                "reject malformed hash");
        check(!LockCredentials.verify(null, salt, hash), "reject null secret");

        System.out.println("AppLockCredentialsCheck passed");
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
