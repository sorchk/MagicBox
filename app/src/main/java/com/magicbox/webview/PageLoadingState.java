package com.magicbox.webview;

/**
 * Pure state machine for the page loading indicator.
 *
 * <p>Visible from the first load event until the indicator is hidden; a page that
 * starts loading is shown even if progress callbacks arrive before
 * {@code onPageStarted}. Minimum on-screen time is enforced through
 * {@link #millisUntilFade(long)}.
 */
public final class PageLoadingState {
    public static final int COMPLETE_PROGRESS = 100;
    public static final long MIN_VISIBLE_MS = 300L;

    private boolean loading;
    private boolean visible;
    private int progress;
    private long shownAtMs;

    public void reset() {
        loading = false;
        visible = false;
        progress = 0;
        shownAtMs = 0L;
    }

    public void pageStarted(long nowMs) {
        loading = true;
        visible = true;
        progress = 0;
        shownAtMs = nowMs;
    }

    public boolean progress(int percent, long nowMs) {
        int clamped = Math.max(0, Math.min(COMPLETE_PROGRESS, percent));
        if (clamped >= COMPLETE_PROGRESS) {
            if (!visible) {
                return false;
            }
            loading = false;
            progress = COMPLETE_PROGRESS;
            return true;
        }
        if (!loading) {
            pageStarted(nowMs);
        }
        progress = clamped;
        return true;
    }

    public boolean pageFinished() {
        if (!loading) {
            return false;
        }
        loading = false;
        progress = COMPLETE_PROGRESS;
        return true;
    }

    public boolean isVisible() {
        return visible;
    }

    public boolean isLoading() {
        return loading;
    }

    public int progress() {
        return progress;
    }

    public long millisUntilFade(long nowMs) {
        if (loading || !visible) {
            return -1L;
        }
        return Math.max(0L, shownAtMs + MIN_VISIBLE_MS - nowMs);
    }

    public void hide() {
        loading = false;
        visible = false;
        progress = 0;
        shownAtMs = 0L;
    }
}
