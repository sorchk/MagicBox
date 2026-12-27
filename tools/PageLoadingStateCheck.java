package com.magicbox.webview;

public final class PageLoadingStateCheck {
    public static void main(String[] args) {
        PageLoadingState state = new PageLoadingState();
        check(!state.isVisible() && !state.isLoading() && state.progress() == 0,
                "fresh hidden");
        check(state.millisUntilFade(1000L) == -1L, "hidden has no fade delay");
        check(!state.progress(100, 1000L), "idle 100 ignored");
        check(!state.pageFinished(), "idle finish ignored");

        state.pageStarted(1000L);
        check(state.isVisible() && state.isLoading() && state.progress() == 0,
                "started visible loading at 0");
        check(state.millisUntilFade(5000L) == -1L, "loading never fades");
        check(state.progress(37, 1100L) && state.progress() == 37, "mid progress");
        check(state.millisUntilFade(5000L) == -1L, "loading still never fades");
        check(state.progress(-5, 1200L) && state.progress() == 0, "negative clamps");
        check(state.progress(250, 1300L) && state.progress() == 100, "over 100 clamps");
        check(!state.isLoading() && state.isVisible(), "100 finishes while visible");
        check(state.millisUntilFade(1300L) == 0L, "min fell while loading");
        check(state.millisUntilFade(5000L) == 0L, "long elapsed clamps to zero");
        check(!state.pageFinished(), "finish after 100 ignored");
        state.hide();
        check(!state.isVisible() && state.progress() == 0, "hide resets");
        check(!state.progress(100, 2000L), "hidden 100 ignored");
        check(!state.pageFinished(), "hidden finish ignored");

        state.pageStarted(3000L);
        check(state.pageFinished() && state.progress() == 100, "finish fills to 100");
        check(!state.isLoading() && state.isVisible(), "finish stays visible");
        check(state.millisUntilFade(3000L) == 300L, "minimum at start");
        check(state.millisUntilFade(3299L) == 1L, "one ms before minimum");
        check(state.millisUntilFade(3300L) == 0L, "minimum elapsed");
        check(state.millisUntilFade(3100L) == 200L, "finish waits minimum");
        check(!state.pageFinished(), "second finish ignored");
        check(state.progress(100, 3200L), "late 100 while visible");
        check(state.millisUntilFade(3200L) == 100L, "late 100 keeps timing");

        state.pageStarted(3100L);
        state.progress(60, 3150L);
        state.pageStarted(3200L);
        check(state.isLoading() && state.progress() == 0, "restart resets progress");
        check(state.millisUntilFade(3300L) == -1L, "restart is loading");
        state.progress(100, 3300L);
        check(state.millisUntilFade(3400L) == 100L, "restart window after finish");
        state.hide();

        check(state.progress(10, 5000L), "progress before start shows");
        check(state.isVisible() && state.isLoading() && state.progress() == 10,
                "progress starts load");
        check(state.millisUntilFade(5100L) == -1L, "progress start is loading");
        state.progress(100, 5100L);
        check(state.millisUntilFade(5100L) == 200L, "progress start minimum");
        state.hide();

        state.pageStarted(6000L);
        state.progress(100, 6050L);
        check(state.progress(20, 6100L), "below 100 after finish restarts");
        check(state.isLoading() && state.progress() == 20, "restarted loading");
        check(state.millisUntilFade(6400L) == -1L, "restart still loading");
        state.progress(100, 6300L);
        check(state.millisUntilFade(6400L) == 0L, "restart elapsed minimum");
        state.hide();
        check(!state.isVisible() && state.progress() == 0, "hide after restart");
        check(state.millisUntilFade(7000L) == -1L, "hidden after restart");
        System.out.println("PageLoadingStateCheck passed");
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
