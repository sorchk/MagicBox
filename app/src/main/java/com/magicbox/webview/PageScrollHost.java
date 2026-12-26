package com.magicbox.webview;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.webkit.JavascriptInterface;
import android.webkit.WebView;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ScrollView;

public final class PageScrollHost extends FrameLayout {
    public static final int DESKTOP_WIDTH_CSS = 1280;
    public static final int MAX_WIDTH_CSS = 4096;
    public static final int MAX_HEIGHT_CSS = 12000;
    public static final String BRIDGE_NAME = "MagicBoxPage";

    private final WebView webView;
    private final HorizontalScrollView horizontalScroll;
    private final ScrollView verticalScroll;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    private double contentWidthCss = DESKTOP_WIDTH_CSS;
    private double contentHeightCss = 0;

    public PageScrollHost(Context context, WebView webView) {
        super(context);
        this.webView = webView;

        horizontalScroll = new HorizontalScrollView(context);
        verticalScroll = new FixedChildHeightScrollView(context);
        horizontalScroll.setScrollbarFadingEnabled(false);
        verticalScroll.setScrollbarFadingEnabled(false);
        horizontalScroll.setFillViewport(false);
        verticalScroll.setFillViewport(false);
        horizontalScroll.setHorizontalScrollBarEnabled(true);
        verticalScroll.setVerticalScrollBarEnabled(true);

        float density = getResources().getDisplayMetrics().density;
        int initialWidthPx = Math.round(DESKTOP_WIDTH_CSS * density);
        int initialHeightPx = getResources().getDisplayMetrics().heightPixels;
        verticalScroll.addView(
                webView, new FrameLayout.LayoutParams(initialWidthPx, initialHeightPx));
        horizontalScroll.addView(
                verticalScroll,
                new FrameLayout.LayoutParams(
                        LayoutParams.WRAP_CONTENT, LayoutParams.MATCH_PARENT));
        addView(
                horizontalScroll,
                new FrameLayout.LayoutParams(
                        LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));

        webView.addJavascriptInterface(new PageBridge(), BRIDGE_NAME);
        applySize();
    }

    public WebView getWebView() {
        return webView;
    }

    public void updateContentSize(double widthCss, double heightCss) {
        if (Double.isNaN(widthCss)
                || Double.isNaN(heightCss)
                || widthCss < 0
                || heightCss < 0) {
            return;
        }
        double width = Math.min(Math.ceil(widthCss), MAX_WIDTH_CSS);
        contentWidthCss = Math.max(contentWidthCss, width);
        contentHeightCss = Math.max(
                0d, Math.min(MAX_HEIGHT_CSS, Math.ceil(heightCss)));
        applySize();
    }

    public void resetForNewPage() {
        contentWidthCss = DESKTOP_WIDTH_CSS;
        contentHeightCss = 0;
        horizontalScroll.scrollTo(0, 0);
        verticalScroll.scrollTo(0, 0);
        applySize();
        mainHandler.post(() -> {
            horizontalScroll.scrollTo(0, 0);
            verticalScroll.scrollTo(0, 0);
        });
    }

    private void applySize() {
        float density = getResources().getDisplayMetrics().density;
        int widthPx = Math.round(
                (float) Math.min(contentWidthCss, MAX_WIDTH_CSS) * density);
        int heightPx = Math.round(
                (float) Math.max(contentHeightCss, 1d) * density);
        int minHeight = getHeight() > 0
                ? getHeight()
                : getResources().getDisplayMetrics().heightPixels;
        heightPx = Math.max(heightPx, minHeight);
        android.view.ViewGroup.LayoutParams params = webView.getLayoutParams();
        if (params != null
                && params.width == widthPx
                && params.height == heightPx) {
            return;
        }
        webView.setLayoutParams(new FrameLayout.LayoutParams(widthPx, heightPx));
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        applySize();
    }

    private final class PageBridge {
        @JavascriptInterface
        public void reportSize(final double widthCss, final double heightCss) {
            mainHandler.post(() -> updateContentSize(widthCss, heightCss));
        }
    }

    private static final class FixedChildHeightScrollView extends ScrollView {
        FixedChildHeightScrollView(Context context) {
            super(context);
        }

        @Override
        protected void measureChild(View child, int parentWidthMeasureSpec,
                int parentHeightMeasureSpec) {
            MarginLayoutParams params = (MarginLayoutParams) child.getLayoutParams();
            int childWidthMeasureSpec = getChildMeasureSpec(
                    parentWidthMeasureSpec,
                    getPaddingLeft() + getPaddingRight()
                            + params.leftMargin + params.rightMargin,
                    params.width);
            child.measure(childWidthMeasureSpec, exactHeightSpec(params.height));
        }

        @Override
        protected void measureChildWithMargins(View child, int parentWidthMeasureSpec,
                int widthUsed, int parentHeightMeasureSpec, int heightUsed) {
            MarginLayoutParams params = (MarginLayoutParams) child.getLayoutParams();
            int childWidthMeasureSpec = getChildMeasureSpec(
                    parentWidthMeasureSpec,
                    getPaddingLeft() + getPaddingRight()
                            + params.leftMargin + params.rightMargin
                            + widthUsed,
                    params.width);
            child.measure(childWidthMeasureSpec, exactHeightSpec(params.height));
        }

        private static int exactHeightSpec(int height) {
            return height > 0
                    ? MeasureSpec.makeMeasureSpec(height, MeasureSpec.EXACTLY)
                    : MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED);
        }
    }
}
