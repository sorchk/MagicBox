package com.magicbox.webview;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * Persists the app lock methods selected in Settings.
 */
final class AppLockStore {
    private static final String PREFS_NAME = "magicbox_app_lock";
    private static final String KEY_PASSWORD_SALT = "password_salt";
    private static final String KEY_PASSWORD_HASH = "password_hash";
    private static final String KEY_PATTERN_SALT = "pattern_salt";
    private static final String KEY_PATTERN_HASH = "pattern_hash";
    private static final String KEY_FINGERPRINT_ENABLED = "fingerprint_enabled";
    private static final String KEY_BACKGROUND_GRACE_SECONDS = "background_grace_seconds";

    private final SharedPreferences prefs;

    AppLockStore(Context context) {
        prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }

    boolean hasPassword() {
        return isPresent(prefs.getString(KEY_PASSWORD_SALT, ""))
                && isPresent(prefs.getString(KEY_PASSWORD_HASH, ""));
    }

    void setPassword(String password) {
        if (!LockCredentials.isValidPassword(password)) {
            throw new IllegalArgumentException("Invalid app password");
        }
        String salt = LockCredentials.newSalt();
        prefs.edit()
                .putString(KEY_PASSWORD_SALT, salt)
                .putString(KEY_PASSWORD_HASH, LockCredentials.hash(password, salt))
                .apply();
    }

    boolean verifyPassword(String password) {
        return LockCredentials.verify(
                password,
                prefs.getString(KEY_PASSWORD_SALT, ""),
                prefs.getString(KEY_PASSWORD_HASH, ""));
    }

    void clearPassword() {
        prefs.edit()
                .remove(KEY_PASSWORD_SALT)
                .remove(KEY_PASSWORD_HASH)
                .apply();
    }

    boolean hasPattern() {
        return isPresent(prefs.getString(KEY_PATTERN_SALT, ""))
                && isPresent(prefs.getString(KEY_PATTERN_HASH, ""));
    }

    void setPattern(String pattern) {
        if (!LockCredentials.isValidPattern(pattern)) {
            throw new IllegalArgumentException("Invalid app pattern");
        }
        String salt = LockCredentials.newSalt();
        prefs.edit()
                .putString(KEY_PATTERN_SALT, salt)
                .putString(KEY_PATTERN_HASH, LockCredentials.hash(pattern, salt))
                .apply();
    }

    boolean verifyPattern(String pattern) {
        return LockCredentials.verify(
                pattern,
                prefs.getString(KEY_PATTERN_SALT, ""),
                prefs.getString(KEY_PATTERN_HASH, ""));
    }

    void clearPattern() {
        prefs.edit()
                .remove(KEY_PATTERN_SALT)
                .remove(KEY_PATTERN_HASH)
                .apply();
    }

    boolean isFingerprintEnabled() {
        return prefs.getBoolean(KEY_FINGERPRINT_ENABLED, false);
    }

    void setFingerprintEnabled(boolean enabled) {
        prefs.edit().putBoolean(KEY_FINGERPRINT_ENABLED, enabled).apply();
    }

    long getBackgroundGraceSeconds() {
        return AppLockGracePolicy.normalize(
                prefs.getLong(
                        KEY_BACKGROUND_GRACE_SECONDS,
                        AppLockGracePolicy.DEFAULT_SECONDS));
    }

    void setBackgroundGraceSeconds(long seconds) {
        prefs.edit()
                .putLong(
                        KEY_BACKGROUND_GRACE_SECONDS,
                        AppLockGracePolicy.normalize(seconds))
                .apply();
    }

    boolean hasBackupLockMethod() {
        return hasPassword() || hasPattern();
    }

    boolean hasAnyLockMethod() {
        return hasBackupLockMethod() || isFingerprintEnabled();
    }

    private static boolean isPresent(String value) {
        return value != null && !value.isEmpty();
    }
}
