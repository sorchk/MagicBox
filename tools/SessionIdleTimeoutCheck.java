package com.magicbox.webview;

import java.util.Arrays;

public final class SessionIdleTimeoutCheck {
    private static final long MINUTE = 60_000L;

    public static void main(String[] args) {
        check(Arrays.equals(SessionTimeoutPolicy.optionMinutes(),
                new long[] {5, 15, 30, 60, 120, 240, 480, 1440, 4320, 10080, -1}),
                "option order");
        check(SessionTimeoutPolicy.normalize(0) == 480, "zero -> default");
        check(SessionTimeoutPolicy.normalize(999) == 480, "unknown -> default");
        check(SessionTimeoutPolicy.normalize(-1) == -1, "never");
        check(SessionTimeoutPolicy.normalize(15) == 15, "valid");
        check(SessionTimeoutPolicy.minutesAt(SessionTimeoutPolicy.indexOf(1440)) == 1440,
                "index roundtrip");
        check(SessionTimeoutPolicy.indexOf(480) == 6, "default index");
        check(!SessionTimeoutPolicy.isExpired(1_000L, 1_000L + 479 * MINUTE, 480),
                "before deadline");
        check(SessionTimeoutPolicy.isExpired(1_000L, 1_000L + 480 * MINUTE, 480),
                "at deadline");
        check(!SessionTimeoutPolicy.isExpired(1_000L, Long.MAX_VALUE / 2, -1),
                "never expires");

        SessionIdleTracker tracker = new SessionIdleTracker();
        long t0 = 100_000L;
        tracker.hide("a", t0, 5);
        tracker.hide("b", t0 + MINUTE, 30);
        check(tracker.isHidden("a") && tracker.isHidden("b"), "both hidden");
        check(tracker.hiddenAt("a") == t0, "hiddenAt recorded");
        check(tracker.timeoutMinutes("a") == 5, "timeout recorded");
        check(tracker.hiddenAt("missing") == -1L, "missing hiddenAt");
        check(tracker.timeoutMinutes("missing") == SessionTimeoutPolicy.NEVER_MINUTES,
                "missing timeout");
        check(tracker.nextDeadline(t0) == t0 + 5 * MINUTE, "earliest deadline");
        check(tracker.expire(t0 + 4 * MINUTE).isEmpty(), "none due");
        check(tracker.expire(t0 + 5 * MINUTE).equals(Arrays.asList("a")), "a due");
        check(!tracker.isHidden("a") && tracker.isHidden("b"), "a removed");
        tracker.updateTimeout("b", 2);
        check(tracker.expire(t0 + 5 * MINUTE).equals(Arrays.asList("b")),
                "shorter timeout expires immediately");
        tracker.hide("c", t0, -1);
        check(tracker.nextDeadline(t0 + 10_000 * MINUTE) == Long.MAX_VALUE,
                "never has no deadline");
        check(tracker.expire(t0 + 10_000 * MINUTE).isEmpty(), "never not expired");
        tracker.show("c");
        check(!tracker.isHidden("c"), "show clears");
        tracker.hide("d", t0, -1);
        tracker.updateTimeout("d", 10);
        check(tracker.expire(t0 + 10 * MINUTE).equals(Arrays.asList("d")),
                "never -> finite uses original hiddenAt");
        System.out.println("SessionIdleTimeoutCheck passed");
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
