package com.magicbox.webview;

public final class SessionTimeoutPolicy {
    public static final long DEFAULT_MINUTES = 480L;
    public static final long NEVER_MINUTES = -1L;

    private static final long MILLIS_PER_MINUTE = 60_000L;
    private static final int DEFAULT_INDEX = 6;
    private static final long[] OPTION_MINUTES = {
            5L, 15L, 30L, 60L, 120L, 240L, DEFAULT_MINUTES, 1440L, 4320L, 10080L, NEVER_MINUTES
    };

    private SessionTimeoutPolicy() {
    }

    public static long[] optionMinutes() {
        return OPTION_MINUTES.clone();
    }

    public static long normalize(long minutes) {
        for (long option : OPTION_MINUTES) {
            if (option == minutes) {
                return option;
            }
        }
        return DEFAULT_MINUTES;
    }

    public static int indexOf(long minutes) {
        long normalized = normalize(minutes);
        for (int i = 0; i < OPTION_MINUTES.length; i++) {
            if (OPTION_MINUTES[i] == normalized) {
                return i;
            }
        }
        return DEFAULT_INDEX;
    }

    public static long minutesAt(int index) {
        if (index < 0 || index >= OPTION_MINUTES.length) {
            return DEFAULT_MINUTES;
        }
        return OPTION_MINUTES[index];
    }

    public static long deadlineMillis(long hiddenAt, long minutes) {
        if (minutes == NEVER_MINUTES) {
            return Long.MAX_VALUE;
        }
        return hiddenAt + minutes * MILLIS_PER_MINUTE;
    }

    public static boolean isExpired(long hiddenAt, long now, long minutes) {
        if (minutes == NEVER_MINUTES) {
            return false;
        }
        return deadlineMillis(hiddenAt, minutes) <= now;
    }
}
