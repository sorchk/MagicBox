package com.magicbox.webview;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Rect;
import android.os.Build;
import android.util.AttributeSet;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.animation.AccelerateInterpolator;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Space;
import android.widget.TextView;

import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public final class KeyPanelOverlay extends FrameLayout {
    public interface Listener {
        void onKey(KeyPanelCatalog.Key key);

        void onPanelClosed();
    }

    private static final int ANIMATION_MS = 200;

    private final int touchSlop;
    private final int minimumFlingVelocity;
    private final int panelMaxWidth;
    private final int panelMargin;
    private final int keyViewMinHeight;

    private final int colorTextPrimary;
    private final int colorTextSecondary;
    private final int colorAccent;

    private final FrameLayout handle;
    private final View handleBar;
    private final LinearLayout panel;
    private final ScrollView scrollView;
    private final LinearLayout keysContainer;
    private final LinearLayout functionKeysContainer;
    private final TextView fnKeyView;
    private final Map<String, TextView> modifierViews = new HashMap<>();

    private Listener listener;
    private boolean available;
    private boolean open;
    private boolean fnExpanded;
    private int panelWidth;

    private VelocityTracker velocityTracker;
    private float handleDownRawX;
    private boolean handleDragging;

    private float panelSwipeDownX;
    private float panelSwipeDownY;
    private boolean panelSwipeTracking;
    private boolean panelSwipeCaptured;

    public KeyPanelOverlay(Context context) {
        this(context, null);
    }

    public KeyPanelOverlay(Context context, AttributeSet attrs) {
        super(context, attrs);
        setWillNotDraw(true);
        setBackground(null);
        setClickable(false);
        setFocusable(false);
        setFocusableInTouchMode(false);
        setDescendantFocusability(FOCUS_BLOCK_DESCENDANTS);
        setClipChildren(false);
        setClipToPadding(false);

        float density = getResources().getDisplayMetrics().density;
        touchSlop = ViewConfiguration.get(context).getScaledTouchSlop();
        minimumFlingVelocity = ViewConfiguration.get(context).getScaledMinimumFlingVelocity();
        panelMaxWidth = dp(300);
        panelMargin = dp(8);
        keyViewMinHeight = dp(44);
        colorTextPrimary = resolveThemeColor(R.attr.mbColorTextPrimary, Color.WHITE);
        colorTextSecondary = resolveThemeColor(R.attr.mbColorTextSecondary, Color.GRAY);
        colorAccent = resolveThemeColor(R.attr.mbColorAccent, Color.WHITE);

        handle = new FrameLayout(context);
        handle.setBackground(null);
        handle.setClickable(true);
        handle.setFocusable(false);
        handle.setFocusableInTouchMode(false);
        handle.setContentDescription(context.getString(R.string.key_panel_handle));
        handle.setOnClickListener(v -> toggle());
        handle.setOnTouchListener(this::onHandleTouch);
        handle.addOnLayoutChangeListener((v, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom) ->
                updateGestureExclusion());

        handleBar = new View(context);
        handleBar.setBackgroundResource(R.drawable.bg_key_handle);
        handleBar.setAlpha(0.85f);
        handleBar.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        FrameLayout.LayoutParams barParams = new FrameLayout.LayoutParams(
                dp(4), dp(36), Gravity.END | Gravity.CENTER_VERTICAL);
        handle.addView(handleBar, barParams);

        FrameLayout.LayoutParams handleParams = new FrameLayout.LayoutParams(
                dp(28), dp(56), Gravity.END | Gravity.CENTER_VERTICAL);
        addView(handle, handleParams);

        panel = new LinearLayout(context);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setBackgroundResource(R.drawable.bg_key_panel);
        panel.setClipToOutline(true);
        panel.setElevation(dp(8));
        panel.setPadding(dp(12), dp(12), dp(12), dp(8));
        panel.setClickable(true);
        panel.setFocusable(false);
        panel.setFocusableInTouchMode(false);
        panel.setDescendantFocusability(FOCUS_BLOCK_DESCENDANTS);
        panel.setOnClickListener(v -> {
        });
        FrameLayout.LayoutParams panelParams = new FrameLayout.LayoutParams(
                dp(300), LayoutParams.MATCH_PARENT, Gravity.END | Gravity.CENTER_VERTICAL);
        panelParams.setMargins(0, panelMargin, panelMargin, panelMargin);
        addView(panel, panelParams);

        panel.addView(buildHeader(context), new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        scrollView = new ScrollView(context);
        scrollView.setFillViewport(true);
        scrollView.setFocusable(false);
        scrollView.setFocusableInTouchMode(false);
        scrollView.setVerticalScrollBarEnabled(false);
        scrollView.setClipToPadding(false);
        panel.addView(scrollView, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        keysContainer = new LinearLayout(context);
        keysContainer.setOrientation(LinearLayout.VERTICAL);
        keysContainer.setFocusable(false);
        keysContainer.setDescendantFocusability(FOCUS_BLOCK_DESCENDANTS);
        scrollView.addView(keysContainer, new ScrollView.LayoutParams(
                ScrollView.LayoutParams.MATCH_PARENT, ScrollView.LayoutParams.WRAP_CONTENT));

        addKeyRows(keysContainer, KeyPanelCatalog.mainKeys(), 4);

        fnKeyView = createKeyView(context, KeyPanelCatalog.fnKey());
        fnKeyView.setOnClickListener(v -> toggleFunctionKeys());
        LinearLayout fnRow = new LinearLayout(context);
        fnRow.setOrientation(LinearLayout.HORIZONTAL);
        fnRow.setFocusable(false);
        fnRow.setDescendantFocusability(FOCUS_BLOCK_DESCENDANTS);
        fnRow.setPadding(0, dp(3), 0, dp(3));
        LinearLayout.LayoutParams fnParams = new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        fnParams.setMargins(dp(2), dp(2), dp(2), dp(2));
        fnRow.addView(fnKeyView, fnParams);
        keysContainer.addView(fnRow, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        addKeyRows(keysContainer, KeyPanelCatalog.symbolKeys(), 6);

        functionKeysContainer = new LinearLayout(context);
        functionKeysContainer.setOrientation(LinearLayout.VERTICAL);
        functionKeysContainer.setFocusable(false);
        functionKeysContainer.setDescendantFocusability(FOCUS_BLOCK_DESCENDANTS);
        functionKeysContainer.setVisibility(GONE);
        addKeyRows(functionKeysContainer, KeyPanelCatalog.functionKeys(), 6);
        keysContainer.addView(functionKeysContainer, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        // A little breathing room above the bottom edge of the card.
        keysContainer.setPadding(0, 0, 0, dp(4));
        setAvailable(false);
    }

    public void setListener(Listener listener) {
        this.listener = listener;
    }

    public void setAvailable(boolean available) {
        this.available = available;
        panel.animate().cancel();
        handle.animate().cancel();
        if (handleDragging) {
            recycleVelocityTracker();
            handleDragging = false;
        }
        open = false;
        resetFunctionKeys();
        if (!available) {
            panel.setVisibility(GONE);
            handle.setVisibility(GONE);
            setVisibility(GONE);
            return;
        }
        setVisibility(VISIBLE);
        panel.setVisibility(GONE);
        panel.setTranslationX(panelWidth);
        handle.setVisibility(VISIBLE);
        updatePanelMetrics();
    }

    public boolean isOpen() {
        return open;
    }

    public void close(boolean animate) {
        if (!open) {
            return;
        }
        open = false;
        resetFunctionKeys();
        if (panel.getVisibility() != VISIBLE || !animate) {
            finishClose();
            return;
        }
        panel.setTranslationX(panel.getTranslationX());
        panel.animate()
                .translationX(panelWidth)
                .setDuration(ANIMATION_MS)
                .setInterpolator(new AccelerateInterpolator())
                .withEndAction(this::finishClose)
                .start();
    }

    public void setModifiers(int modifiers) {
        for (Map.Entry<String, TextView> entry : modifierViews.entrySet()) {
            boolean selected = (modifiers & KeyPanelCatalog.modifierMask(entry.getKey())) != 0;
            TextView view = entry.getValue();
            view.setSelected(selected);
            view.setTextColor(selected ? colorAccent : colorTextPrimary);
        }
    }

    private LinearLayout buildHeader(Context context) {
        LinearLayout header = new LinearLayout(context);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(0, 0, 0, dp(8));

        LinearLayout titles = new LinearLayout(context);
        titles.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams titlesParams = new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        header.addView(titles, titlesParams);

        TextView title = new TextView(context);
        title.setText(R.string.key_panel_title);
        title.setTextColor(colorTextPrimary);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        title.setTypeface(android.graphics.Typeface.create("sans-serif-medium",
                android.graphics.Typeface.NORMAL));
        title.setIncludeFontPadding(false);
        titles.addView(title);

        TextView hint = new TextView(context);
        hint.setText(R.string.key_panel_hint);
        hint.setTextColor(colorTextSecondary);
        hint.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        hint.setLineSpacing(dp(1), 1f);
        hint.setIncludeFontPadding(false);
        LinearLayout.LayoutParams hintParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        hintParams.topMargin = dp(2);
        titles.addView(hint, hintParams);

        TextView close = new TextView(context);
        close.setText("×");
        close.setTextColor(colorTextSecondary);
        close.setTextSize(TypedValue.COMPLEX_UNIT_SP, 22);
        close.setGravity(Gravity.CENTER);
        close.setBackgroundResource(R.drawable.bg_key_cap);
        close.setContentDescription(context.getString(R.string.key_panel_close));
        close.setClickable(true);
        close.setFocusable(false);
        close.setFocusableInTouchMode(false);
        close.setIncludeFontPadding(false);
        LinearLayout.LayoutParams closeParams = new LinearLayout.LayoutParams(dp(32), dp(32));
        closeParams.setMarginStart(dp(8));
        close.setOnClickListener(v -> {
            if (listener != null) {
                listener.onPanelClosed();
            }
        });
        header.addView(close, closeParams);
        return header;
    }

    private void addKeyRows(LinearLayout parent, List<KeyPanelCatalog.Key> keys, int columns) {
        int index = 0;
        while (index < keys.size()) {
            LinearLayout row = new LinearLayout(getContext());
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setWeightSum(columns);
            row.setFocusable(false);
            row.setDescendantFocusability(FOCUS_BLOCK_DESCENDANTS);
            row.setPadding(0, dp(3), 0, dp(3));
            for (int column = 0; column < columns; column++) {
                if (index < keys.size()) {
                    KeyPanelCatalog.Key key = keys.get(index++);
                    TextView view = createKeyView(getContext(), key);
                    LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                            0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
                    params.setMargins(dp(2), dp(2), dp(2), dp(2));
                    row.addView(view, params);
                } else {
                    Space spacer = new Space(getContext());
                    LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                            0, 1, 1f);
                    params.setMargins(dp(2), 0, dp(2), 0);
                    row.addView(spacer, params);
                }
            }
            parent.addView(row, new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT));
        }
    }

    private TextView createKeyView(Context context, KeyPanelCatalog.Key key) {
        TextView view = new TextView(context);
        view.setText(key.label);
        view.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        view.setTextColor(colorTextPrimary);
        view.setGravity(Gravity.CENTER);
        view.setMinHeight(keyViewMinHeight);
        view.setPadding(dp(2), dp(6), dp(2), dp(6));
        view.setBackgroundResource(R.drawable.bg_key_cap);
        view.setClickable(true);
        view.setFocusable(false);
        view.setFocusableInTouchMode(false);
        view.setSingleLine(true);
        view.setIncludeFontPadding(false);
        view.setContentDescription(accessibleLabel(key));
        if (key.kind == KeyPanelCatalog.Kind.MODIFIER) {
            modifierViews.put(key.id, view);
            view.setOnClickListener(v -> dispatchKey(key));
        } else if (key.kind == KeyPanelCatalog.Kind.FN_TOGGLE) {
            // Fn is wired by the caller after creation.
        } else {
            view.setOnClickListener(v -> dispatchKey(key));
        }
        return view;
    }

    private void dispatchKey(KeyPanelCatalog.Key key) {
        if (listener != null) {
            listener.onKey(key);
        }
    }

    private void toggleFunctionKeys() {
        fnExpanded = !fnExpanded;
        functionKeysContainer.setVisibility(fnExpanded ? VISIBLE : GONE);
        fnKeyView.setSelected(fnExpanded);
        fnKeyView.setTextColor(fnExpanded ? colorAccent : colorTextPrimary);
    }

    private void resetFunctionKeys() {
        fnExpanded = false;
        functionKeysContainer.setVisibility(GONE);
        fnKeyView.setSelected(false);
        fnKeyView.setTextColor(colorTextPrimary);
    }

    private void toggle() {
        if (!available) {
            return;
        }
        if (open) {
            close(true);
        } else {
            open(true);
        }
    }

    private void open(boolean animate) {
        if (!available) {
            return;
        }
        updatePanelMetrics();
        panel.animate().cancel();
        if (panel.getVisibility() != VISIBLE) {
            panel.setVisibility(VISIBLE);
            panel.setTranslationX(panelWidth);
        }
        open = true;
        handle.animate().cancel();
        handle.setVisibility(GONE);
        if (animate) {
            panel.animate()
                    .translationX(0f)
                    .setDuration(ANIMATION_MS)
                    .setInterpolator(new DecelerateInterpolator())
                    .start();
        } else {
            panel.setTranslationX(0f);
        }
    }

    private void finishClose() {
        panel.setTranslationX(panelWidth);
        panel.setVisibility(GONE);
        if (available && !open) {
            handle.setVisibility(VISIBLE);
        }
    }

    private void updatePanelMetrics() {
        int width = getWidth();
        if (width <= 0) {
            return;
        }
        int newWidth = Math.min(panelMaxWidth, Math.max(dp(120), width - dp(16)));
        boolean changed = newWidth != panelWidth;
        panelWidth = newWidth;
        FrameLayout.LayoutParams params = (FrameLayout.LayoutParams) panel.getLayoutParams();
        if (params.width != newWidth) {
            params.width = newWidth;
            params.height = LayoutParams.MATCH_PARENT;
            params.topMargin = panelMargin;
            params.bottomMargin = panelMargin;
            params.rightMargin = panelMargin;
            params.gravity = Gravity.END | Gravity.CENTER_VERTICAL;
            panel.setLayoutParams(params);
        }
        if (changed) {
            panel.setTranslationX(open ? 0f : panelWidth);
        }
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        updatePanelMetrics();
    }

    @Override
    public boolean onInterceptTouchEvent(MotionEvent event) {
        if (!open || panel.getVisibility() != VISIBLE) {
            return false;
        }
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                panelSwipeTracking = isInPanel(event.getX(), event.getY());
                panelSwipeDownX = event.getX();
                panelSwipeDownY = event.getY();
                panelSwipeCaptured = false;
                return false;
            case MotionEvent.ACTION_MOVE:
                if (panelSwipeTracking && !panelSwipeCaptured) {
                    float dx = event.getX() - panelSwipeDownX;
                    float dy = event.getY() - panelSwipeDownY;
                    float threshold = Math.max(dp(64), panelWidth * 0.25f);
                    if (dx > touchSlop && dx > Math.abs(dy) * 1.2f && dx > threshold) {
                        panelSwipeCaptured = true;
                        if (listener != null) {
                            listener.onPanelClosed();
                        }
                        return true;
                    }
                }
                return false;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                panelSwipeTracking = false;
                return false;
            default:
                return false;
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (panelSwipeCaptured) {
            int action = event.getActionMasked();
            if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                panelSwipeCaptured = false;
                panelSwipeTracking = false;
            }
            return true;
        }
        return super.onTouchEvent(event);
    }

    private boolean isInPanel(float x, float y) {
        float left = panel.getLeft() + panel.getTranslationX();
        float right = panel.getRight() + panel.getTranslationX();
        float top = panel.getTop() + panel.getTranslationY();
        float bottom = panel.getBottom() + panel.getTranslationY();
        return x >= left && x <= right && y >= top && y <= bottom;
    }

    private boolean onHandleTouch(View view, MotionEvent event) {
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                recycleVelocityTracker();
                velocityTracker = VelocityTracker.obtain();
                velocityTracker.addMovement(event);
                handleDownRawX = event.getRawX();
                handleDragging = false;
                return true;
            case MotionEvent.ACTION_MOVE:
                if (velocityTracker != null) {
                    velocityTracker.addMovement(event);
                }
                float dx = event.getRawX() - handleDownRawX;
                if (!handleDragging && dx < -touchSlop) {
                    beginHandleDrag();
                }
                if (handleDragging) {
                    float translation = Math.max(0f, Math.min((float) panelWidth, panelWidth + dx));
                    panel.setTranslationX(translation);
                }
                return true;
            case MotionEvent.ACTION_UP:
                if (velocityTracker != null) {
                    velocityTracker.addMovement(event);
                    velocityTracker.computeCurrentVelocity(1000);
                }
                float velocityX = velocityTracker != null ? velocityTracker.getXVelocity() : 0f;
                float dxUp = event.getRawX() - handleDownRawX;
                recycleVelocityTracker();
                if (handleDragging) {
                    handleDragging = false;
                    boolean shouldOpen = velocityX < -minimumFlingVelocity
                            || (velocityX <= minimumFlingVelocity
                            && panel.getTranslationX() < panelWidth * 0.5f);
                    if (shouldOpen) {
                        open(true);
                    } else {
                        close(true);
                    }
                } else if (Math.abs(dxUp) < touchSlop) {
                    view.performClick();
                }
                return true;
            case MotionEvent.ACTION_CANCEL:
                recycleVelocityTracker();
                if (handleDragging) {
                    handleDragging = false;
                    close(true);
                }
                return true;
            default:
                return true;
        }
    }

    private void beginHandleDrag() {
        handleDragging = true;
        updatePanelMetrics();
        panel.animate().cancel();
        panel.setVisibility(VISIBLE);
        panel.setTranslationX(panelWidth);
        open = true;
    }

    private void recycleVelocityTracker() {
        if (velocityTracker != null) {
            velocityTracker.recycle();
            velocityTracker = null;
        }
    }

    private void updateGestureExclusion() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            handle.setSystemGestureExclusionRects(Collections.singletonList(
                    new Rect(0, 0, handle.getWidth(), handle.getHeight())));
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        panel.animate().cancel();
        handle.animate().cancel();
        recycleVelocityTracker();
        super.onDetachedFromWindow();
    }

    private int resolveThemeColor(int attr, int fallback) {
        TypedValue value = new TypedValue();
        if (getContext().getTheme().resolveAttribute(attr, value, true)) {
            return value.data;
        }
        return fallback;
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private String accessibleLabel(KeyPanelCatalog.Key key) {
        switch (key.id) {
            case "ctrl":
            case "alt":
            case "shift":
            case "cmd":
                return key.label + " 修饰键";
            case "esc":
                return "Esc 键";
            case "tab":
                return "Tab 键";
            case "home":
                return "Home 键";
            case "end":
                return "End 键";
            case "left":
                return "左方向键";
            case "up":
                return "上方向键";
            case "down":
                return "下方向键";
            case "right":
                return "右方向键";
            case "del":
                return "向前删除";
            case "insert":
                return "插入";
            case "pgup":
                return "上一页";
            case "pgdn":
                return "下一页";
            case "fn":
                return "功能键开关";
            default:
                if (key.kind == KeyPanelCatalog.Kind.SYMBOL) {
                    return "符号 " + key.label;
                }
                if (key.kind == KeyPanelCatalog.Kind.FUNCTION) {
                    return key.label + " 键";
                }
                return key.label;
        }
    }
}
