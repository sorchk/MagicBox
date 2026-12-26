package com.magicbox.webview;

/**
 * Allowed background-lock grace periods, in seconds.
 */
public final class AppLockGracePolicy {
    public static final long DEFAULT_SECONDS = 60L;

    private static final long[] OPTION_SECONDS = {
            0L, 15L, 30L, 60L, 120L, 300L, 600L, 1800L, 3600L
    };

    private AppLockGracePolicy() {
    }

    public static long normalize(long seconds) {
        for (long option : OPTION_SECONDS) {
            if (option == seconds) {
                return option;
            }
        }
        return DEFAULT_SECONDS;
    }

    public static int indexOf(long seconds) {
        long normalized = normalize(seconds);
        for (int index = 0; index < OPTION_SECONDS.length; index += 1) {
            if (OPTION_SECONDS[index] == normalized) {
                return index;
            }
        }
        return indexOf(DEFAULT_SECONDS);
    }

    public static long secondsAt(int index) {
        if (index < 0 || index >= OPTION_SECONDS.length) {
            return DEFAULT_SECONDS;
        }
        return OPTION_SECONDS[index];
    }

    public static long toMillis(long seconds) {
        return normalize(seconds) * 1000L;
    }
}
