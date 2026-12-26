package com.magicbox.webview;

public final class AppLockGracePolicyCheck {
    public static void main(String[] args) {
        check(AppLockGracePolicy.DEFAULT_SECONDS == 60L, "default is one minute");
        check(AppLockGracePolicy.normalize(0L) == 0L, "immediate option");
        check(AppLockGracePolicy.normalize(30L) == 30L, "30 second option");
        check(AppLockGracePolicy.normalize(60L) == 60L, "one minute option");
        check(AppLockGracePolicy.normalize(999L) == 60L,
                "unknown value falls back to default");
        check(AppLockGracePolicy.indexOf(60L) == 3, "default spinner index");
        check(AppLockGracePolicy.indexOf(999L) == 3,
                "unknown value uses default spinner index");
        check(AppLockGracePolicy.secondsAt(0) == 0L, "first option");
        check(AppLockGracePolicy.secondsAt(3) == 60L, "default option");
        check(AppLockGracePolicy.secondsAt(-1) == 60L, "invalid index falls back");
        check(AppLockGracePolicy.toMillis(30L) == 30_000L, "millisecond conversion");
        System.out.println("AppLockGracePolicyCheck passed");
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
