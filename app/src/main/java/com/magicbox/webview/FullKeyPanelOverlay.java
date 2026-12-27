package com.magicbox.webview;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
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
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * 独立全键盘：固定的字母/Fn 两层布局，不复用旧按键面板的分组、分页和设置。
 */
public final class FullKeyPanelOverlay extends FrameLayout {
    public interface Listener {
        void onKey(FullKeyPanelCatalog.Key key, boolean longPress);

        void onPanelOpened();

        void onPanelClosed();
    }

    public interface HandlePositionListener {
        void onHandleCenterChanged(int centerDp);
    }

    private static final int ANIMATION_MS = 200;
    private static final int ROW_HEIGHT_DP = 36;
    private static final int ROW_GAP_DP = 4;
    private static final int PANEL_PADDING_DP = 4;
    private static final int PANEL_SIDE_PADDING_DP = 6;
    private static final int PANEL_MARGIN_DP = 8;
    private static final int HANDLE_WIDTH_DP = 40;
    private static final int HANDLE_HEIGHT_DP = 56;
    private static final int HANDLE_BAR_WIDTH_DP = 6;
    private static final int HANDLE_BAR_HEIGHT_DP = 36;
    private static final int CLOSE_GRIP_TOUCH_WIDTH_DP = 14;
    private static final int CLOSE_GRIP_VISIBLE_WIDTH_DP = 6;

    private static final int HANDLE_MODE_NONE = 0;
    private static final int HANDLE_MODE_VERTICAL = 1;
    private static final int HANDLE_MODE_HORIZONTAL = 2;
    private static final int HANDLE_MODE_REJECTED = 3;

    private final int touchSlop;
    private final int minimumFlingVelocity;
    private final int panelMargin;
    private final int rowHeight;
    private final int rowPitch;
    private final int panelPadding;
    private final int panelSidePadding;
    private final int panelHeight;
    private final int handleHeight;
    private final int closeGripTouchWidth;

    private final int colorTextPrimary;
    private final int colorTextSecondary;
    private final int colorAccent;
    private final int colorAccentSurface;

    private final FrameLayout handle;
    private final View handleBar;
    private final FrameLayout closeGrip;
    private final FrameLayout rightCloseGrip;
    private final FrameLayout panel;
    private final LinearLayout lettersLayer;
    private final LinearLayout fnLayer;
    private final List<KeyView> keyViews = new ArrayList<>();

    private Listener listener;
    private HandlePositionListener handlePositionListener;
    private FullKeyPanelState state = new FullKeyPanelState();
    private boolean available;
    private boolean open;
    private int panelWidth;
    private Integer savedHandleCenterDp;

    private VelocityTracker handleVelocityTracker;
    private int handleGestureMode = HANDLE_MODE_NONE;
    private float handleDownRawX;
    private float handleDownRawY;
    private int handleStartCenterY;
    private int handleCurrentCenterY;
    private VelocityTracker closeGripVelocityTracker;
    private float closeGripDownRawX;
    private float closeGripDownRawY;
    private boolean closeGripDragging;
    private boolean closeGripHorizontalDrag;
    private boolean closeGripVerticalDrag;
    private int closeGripStartTop;
    private float closeGripVerticalOffset;

    public FullKeyPanelOverlay(Context context) {
        this(context, null);
    }

    public FullKeyPanelOverlay(Context context, AttributeSet attrs) {
        super(context, attrs);
        setWillNotDraw(true);
        setBackground(null);
        setClickable(false);
        setFocusable(false);
        setFocusableInTouchMode(false);
        setDescendantFocusability(FOCUS_BLOCK_DESCENDANTS);
        setClipChildren(false);
        setClipToPadding(false);

        touchSlop = ViewConfiguration.get(context).getScaledTouchSlop();
        minimumFlingVelocity = ViewConfiguration.get(context).getScaledMinimumFlingVelocity();
        panelMargin = dp(PANEL_MARGIN_DP);
        rowHeight = dp(ROW_HEIGHT_DP);
        rowPitch = dp(ROW_HEIGHT_DP + ROW_GAP_DP);
        panelPadding = dp(PANEL_PADDING_DP);
        panelSidePadding = dp(PANEL_SIDE_PADDING_DP);
        panelHeight = 4 * rowPitch + 2 * panelPadding;
        handleHeight = dp(HANDLE_HEIGHT_DP);
        closeGripTouchWidth = dp(CLOSE_GRIP_TOUCH_WIDTH_DP);
        colorTextPrimary = resolveThemeColor(R.attr.mbColorTextPrimary, Color.WHITE);
        colorTextSecondary = resolveThemeColor(R.attr.mbColorTextSecondary, Color.GRAY);
        colorAccent = resolveThemeColor(R.attr.mbColorAccent, Color.WHITE);
        colorAccentSurface = resolveThemeColor(R.attr.mbColorAccentSurface, 0x1F2563EB);

        handle = new FrameLayout(context);
        handle.setBackground(null);
        handle.setClickable(true);
        handle.setFocusable(false);
        handle.setFocusableInTouchMode(false);
        handle.setContentDescription(context.getString(R.string.full_key_panel_handle));
        handle.setOnClickListener(v -> {
            if (open) {
                requestClose();
            } else {
                open(true);
            }
        });
        handle.setOnTouchListener(this::onHandleTouch);
        handle.addOnLayoutChangeListener((v, left, top, right, bottom, oldLeft, oldTop,
                oldRight, oldBottom) -> updateGestureExclusion());

        handleBar = new View(context);
        handleBar.setBackgroundResource(R.drawable.bg_full_key_handle);
        handleBar.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        FrameLayout.LayoutParams barParams = new FrameLayout.LayoutParams(
                dp(HANDLE_BAR_WIDTH_DP), dp(HANDLE_BAR_HEIGHT_DP),
                Gravity.END | Gravity.CENTER_VERTICAL);
        handle.addView(handleBar, barParams);

        FrameLayout.LayoutParams handleParams = new FrameLayout.LayoutParams(
                dp(HANDLE_WIDTH_DP), handleHeight, Gravity.END | Gravity.TOP);
        addView(handle, handleParams);

        panel = new FrameLayout(context);
        panel.setBackgroundResource(R.drawable.bg_key_panel);
        panel.setClipToOutline(true);
        panel.setElevation(dp(8));
        panel.setClickable(true);
        panel.setFocusable(false);
        panel.setFocusableInTouchMode(false);
        panel.setDescendantFocusability(FOCUS_BLOCK_DESCENDANTS);
        panel.setOnClickListener(v -> {
        });
        panel.addOnLayoutChangeListener((v, left, top, right, bottom, oldLeft, oldTop,
                oldRight, oldBottom) -> updateGestureExclusion());
        FrameLayout.LayoutParams panelParams = new FrameLayout.LayoutParams(
                0, panelHeight, Gravity.TOP | Gravity.END);
        panelParams.setMargins(0, panelMargin, panelMargin, 0);
        addView(panel, panelParams);

        lettersLayer = buildLayer(FullKeyPanelCatalog.Layer.LETTERS);
        fnLayer = buildLayer(FullKeyPanelCatalog.Layer.FN);
        addLayer(lettersLayer);
        addLayer(fnLayer);

        closeGrip = createCloseGrip(false);
        panel.addView(closeGrip, new FrameLayout.LayoutParams(
                closeGripTouchWidth,
                FrameLayout.LayoutParams.MATCH_PARENT,
                Gravity.START | Gravity.TOP));
        rightCloseGrip = createCloseGrip(true);
        panel.addView(rightCloseGrip, new FrameLayout.LayoutParams(
                closeGripTouchWidth,
                FrameLayout.LayoutParams.MATCH_PARENT,
                Gravity.END | Gravity.TOP));

        refreshState();
        setAvailable(false);
    }

    private void addLayer(LinearLayout layer) {
        FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, 4 * rowPitch,
                Gravity.TOP | Gravity.START);
        params.setMargins(panelSidePadding, panelPadding, panelSidePadding, panelPadding);
        panel.addView(layer, params);
    }

    private LinearLayout buildLayer(FullKeyPanelCatalog.Layer layer) {
        LinearLayout container = new LinearLayout(getContext());
        container.setOrientation(LinearLayout.VERTICAL);
        for (FullKeyPanelCatalog.Row row : FullKeyPanelCatalog.rows(layer)) {
            LinearLayout rowView = new LinearLayout(getContext());
            rowView.setOrientation(LinearLayout.HORIZONTAL);
            rowView.setGravity(Gravity.CENTER_VERTICAL);
            if (row.centered()) {
                addSpacer(rowView, 0.5f);
            }
            for (FullKeyPanelCatalog.Key key : row.keys()) {
                KeyView keyView = new KeyView(key);
                LinearLayout.LayoutParams keyParams = new LinearLayout.LayoutParams(
                        0, rowHeight, key.weight());
                keyParams.setMargins(dp(2), dp(2), dp(2), dp(2));
                rowView.addView(keyView, keyParams);
                keyViews.add(keyView);
            }
            if (row.centered()) {
                addSpacer(rowView, 0.5f);
            }
            container.addView(rowView, new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, rowPitch));
        }
        return container;
    }

    private void addSpacer(LinearLayout row, float weight) {
        View spacer = new View(getContext());
        spacer.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        row.addView(spacer, new LinearLayout.LayoutParams(0, rowHeight, weight));
    }

    private FrameLayout createCloseGrip(boolean onRight) {
        FrameLayout grip = new FrameLayout(getContext());
        grip.setBackground(null);
        grip.setClickable(true);
        grip.setContentDescription(getContext().getString(R.string.full_key_panel_close));
        grip.setOnClickListener(v -> requestClose());
        grip.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
        grip.setFocusable(false);
        grip.setFocusableInTouchMode(false);
        grip.setDescendantFocusability(FOCUS_BLOCK_DESCENDANTS);
        grip.setOnTouchListener((view, event) -> onCloseGripTouch(view, event, onRight));
        grip.addOnLayoutChangeListener((v, left, top, right, bottom, oldLeft, oldTop,
                oldRight, oldBottom) -> updateGestureExclusion());
        View gripBar = new View(getContext());
        gripBar.setBackgroundResource(R.drawable.bg_full_key_close_grip);
        gripBar.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        FrameLayout.LayoutParams gripBarParams = new FrameLayout.LayoutParams(
                dp(CLOSE_GRIP_VISIBLE_WIDTH_DP),
                FrameLayout.LayoutParams.MATCH_PARENT,
                (onRight ? Gravity.END : Gravity.START) | Gravity.TOP);
        grip.addView(gripBar, gripBarParams);
        return grip;
    }

    public void setListener(Listener listener) {
        this.listener = listener;
    }

    public void setHandlePositionListener(HandlePositionListener listener) {
        this.handlePositionListener = listener;
    }

    public void setHandleCenterDp(Integer savedHandleCenterDp) {
        this.savedHandleCenterDp = savedHandleCenterDp;
        if (getWidth() > 0 && getHeight() > 0) {
            updateHandlePosition();
            updatePanelLayout();
            updateGestureExclusion();
        }
    }

    public void setState(FullKeyPanelState state) {
        this.state = state == null ? new FullKeyPanelState() : state;
        refreshState();
    }

    public void setAvailable(boolean available) {
        this.available = available;
        panel.animate().cancel();
        handle.animate().cancel();
        cancelHandleGesture();
        cancelCloseGripGesture();
        open = false;
        if (!available) {
            panel.setVisibility(GONE);
            handle.setVisibility(GONE);
            setVisibility(GONE);
            updateGestureExclusion();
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
        cancelHandleGesture();
        cancelCloseGripGesture();
        panel.animate().cancel();
        handle.animate().cancel();
        open = false;
        if (panel.getVisibility() != VISIBLE || !animate) {
            finishClose();
            return;
        }
        panel.animate()
                .translationX(panelWidth)
                .setDuration(ANIMATION_MS)
                .setInterpolator(new AccelerateInterpolator())
                .withEndAction(this::finishClose)
                .start();
    }

    private void requestClose() {
        if (listener != null) {
            listener.onPanelClosed();
        } else {
            close(true);
        }
    }

    private void refreshState() {
        boolean fn = state.layer() == FullKeyPanelCatalog.Layer.FN;
        lettersLayer.setVisibility(fn ? GONE : VISIBLE);
        fnLayer.setVisibility(fn ? VISIBLE : GONE);
        for (KeyView keyView : keyViews) {
            keyView.applyState(state);
        }
    }

    private void dispatchKey(FullKeyPanelCatalog.Key key, boolean longPress) {
        if (listener == null) {
            return;
        }
        if (longPress) {
            listener.onKey(key, true);
        } else {
            listener.onKey(key, false);
        }
    }

    private void toggle() {
        if (!available) {
            return;
        }
        if (open) {
            requestClose();
        } else {
            open(true);
        }
    }

    private void open(boolean animate) {
        if (!available) {
            return;
        }
        boolean wasOpen = open;
        updatePanelMetrics();
        panel.animate().cancel();
        if (panel.getVisibility() != VISIBLE) {
            panel.setVisibility(VISIBLE);
            panel.setTranslationX(panelWidth);
        }
        open = true;
        if (!wasOpen) {
            notifyPanelOpened();
        }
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
        updateGestureExclusion();
    }

    private void notifyPanelOpened() {
        if (listener != null) {
            listener.onPanelOpened();
        }
    }

    private void finishClose() {
        panel.setTranslationX(panelWidth);
        panel.setTranslationY(0f);
        panel.setVisibility(GONE);
        if (available && !open) {
            updateHandlePosition();
            handle.setVisibility(VISIBLE);
        }
        updateGestureExclusion();
    }

    private void updatePanelMetrics() {
        int width = getWidth();
        int height = getHeight();
        if (width <= 0 || height <= 0) {
            return;
        }
        int newWidth = Math.max(0, width - 2 * panelMargin);
        boolean widthChanged = newWidth != panelWidth;
        panelWidth = newWidth;
        updateHandlePosition();
        updatePanelLayout();
        if (widthChanged) {
            panel.setTranslationX(open ? 0f : panelWidth);
        }
        updateGestureExclusion();
    }

    private void updateHandlePosition() {
        if (getHeight() <= 0) {
            return;
        }
        applyHandleCenter(effectiveHandleCenterPx());
    }

    private void applyHandleCenter(int centerPx) {
        FrameLayout.LayoutParams params = (FrameLayout.LayoutParams) handle.getLayoutParams();
        int top = centerPx - handleHeight / 2;
        if (params.gravity == (Gravity.END | Gravity.TOP) && params.topMargin == top) {
            return;
        }
        params.gravity = Gravity.END | Gravity.TOP;
        params.setMargins(0, top, 0, 0);
        handle.setLayoutParams(params);
    }

    private int effectiveHandleCenterPx() {
        int height = getHeight();
        if (height <= 0) {
            return 0;
        }
        int center = savedHandleCenterDp == null
                ? Math.round(height / 3f)
                : Math.round(savedHandleCenterDp
                * getResources().getDisplayMetrics().density);
        return clampHandleCenter(center);
    }

    private int clampHandleCenter(int centerPx) {
        return KeyPanelHandlePosition.effectiveCenter(
                centerPx, 0, getHeight(), handleHeight, panelMargin);
    }

    private void updatePanelLayout() {
        if (getWidth() <= 0 || getHeight() <= 0) {
            return;
        }
        FrameLayout.LayoutParams params = (FrameLayout.LayoutParams) panel.getLayoutParams();
        int top = KeyPanelHandlePosition.panelTop(
                effectiveHandleCenterPx(), panelHeight, 0, getHeight(), panelMargin);
        boolean changed = params.width != panelWidth
                || params.height != panelHeight
                || params.topMargin != top
                || params.rightMargin != panelMargin
                || params.leftMargin != 0
                || params.bottomMargin != 0
                || params.gravity != (Gravity.TOP | Gravity.END);
        if (!changed) {
            return;
        }
        params.width = panelWidth;
        params.height = panelHeight;
        params.gravity = Gravity.TOP | Gravity.END;
        params.setMargins(0, top, panelMargin, 0);
        panel.setLayoutParams(params);
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        updatePanelMetrics();
    }

    private boolean onHandleTouch(View view, MotionEvent event) {
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                if (open) {
                    return false;
                }
                recycleHandleVelocityTracker();
                handleVelocityTracker = VelocityTracker.obtain();
                handleVelocityTracker.addMovement(event);
                handleDownRawX = event.getRawX();
                handleDownRawY = event.getRawY();
                handleStartCenterY = effectiveHandleCenterPx();
                handleCurrentCenterY = handleStartCenterY;
                handleGestureMode = HANDLE_MODE_NONE;
                requestParentDisallowIntercept(view, true);
                return true;
            case MotionEvent.ACTION_MOVE:
                if (handleVelocityTracker != null) {
                    handleVelocityTracker.addMovement(event);
                }
                float dx = event.getRawX() - handleDownRawX;
                float dy = event.getRawY() - handleDownRawY;
                if (handleGestureMode == HANDLE_MODE_NONE
                        && (Math.abs(dx) > touchSlop || Math.abs(dy) > touchSlop)) {
                    if (Math.abs(dy) >= Math.abs(dx)) {
                        handleGestureMode = HANDLE_MODE_VERTICAL;
                    } else if (dx < -touchSlop) {
                        handleGestureMode = HANDLE_MODE_HORIZONTAL;
                        beginHandleDrag();
                    } else {
                        handleGestureMode = HANDLE_MODE_REJECTED;
                    }
                }
                if (handleGestureMode == HANDLE_MODE_VERTICAL) {
                    int desired = handleStartCenterY + Math.round(dy);
                    handleCurrentCenterY = clampHandleCenter(desired);
                    applyHandleCenter(handleCurrentCenterY);
                } else if (handleGestureMode == HANDLE_MODE_HORIZONTAL) {
                    float translation = Math.max(0f,
                            Math.min((float) panelWidth, panelWidth + dx));
                    panel.setTranslationX(translation);
                }
                return true;
            case MotionEvent.ACTION_UP:
                if (handleVelocityTracker != null) {
                    handleVelocityTracker.addMovement(event);
                    handleVelocityTracker.computeCurrentVelocity(1000);
                }
                float velocityX = handleVelocityTracker != null
                        ? handleVelocityTracker.getXVelocity() : 0f;
                float dxUp = event.getRawX() - handleDownRawX;
                float dyUp = event.getRawY() - handleDownRawY;
                int mode = handleGestureMode;
                handleGestureMode = HANDLE_MODE_NONE;
                recycleHandleVelocityTracker();
                requestParentDisallowIntercept(view, false);
                if (mode == HANDLE_MODE_VERTICAL) {
                    finishVerticalHandleDrag();
                } else if (mode == HANDLE_MODE_HORIZONTAL) {
                    boolean shouldOpen = velocityX < -minimumFlingVelocity
                            || (velocityX <= minimumFlingVelocity
                            && panel.getTranslationX() < panelWidth * 0.5f);
                    if (shouldOpen) {
                        open(true);
                    } else {
                        requestClose();
                    }
                } else if (mode == HANDLE_MODE_NONE
                        && Math.abs(dxUp) < touchSlop
                        && Math.abs(dyUp) < touchSlop) {
                    view.performClick();
                }
                return true;
            case MotionEvent.ACTION_CANCEL:
                int cancelMode = handleGestureMode;
                handleGestureMode = HANDLE_MODE_NONE;
                recycleHandleVelocityTracker();
                requestParentDisallowIntercept(view, false);
                if (cancelMode == HANDLE_MODE_VERTICAL) {
                    applyHandleCenter(handleStartCenterY);
                } else if (cancelMode == HANDLE_MODE_HORIZONTAL) {
                    requestClose();
                }
                return true;
            default:
                return true;
        }
    }

    private void beginHandleDrag() {
        boolean wasOpen = open;
        updatePanelMetrics();
        panel.animate().cancel();
        panel.setVisibility(VISIBLE);
        panel.setTranslationX(panelWidth);
        open = true;
        if (!wasOpen) {
            notifyPanelOpened();
        }
        updateGestureExclusion();
    }

    private void finishVerticalHandleDrag() {
        float density = getResources().getDisplayMetrics().density;
        int newDp = Math.round(handleCurrentCenterY / density);
        if (savedHandleCenterDp == null || savedHandleCenterDp != newDp) {
            savedHandleCenterDp = newDp;
            if (handlePositionListener != null) {
                handlePositionListener.onHandleCenterChanged(newDp);
            }
        }
        updateHandlePosition();
    }

    private boolean onCloseGripTouch(View view, MotionEvent event, boolean fromRight) {
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                if (!open) {
                    return false;
                }
                recycleCloseGripVelocityTracker();
                closeGripVelocityTracker = VelocityTracker.obtain();
                closeGripVelocityTracker.addMovement(event);
                closeGripDownRawX = event.getRawX();
                closeGripDownRawY = event.getRawY();
                closeGripDragging = true;
                closeGripHorizontalDrag = false;
                closeGripVerticalDrag = false;
                closeGripVerticalOffset = 0f;
                closeGripStartTop = panel.getTop();
                panel.animate().cancel();
                panel.setTranslationY(0f);
                requestParentDisallowIntercept(view, true);
                return true;
            case MotionEvent.ACTION_MOVE:
                if (closeGripVelocityTracker != null) {
                    closeGripVelocityTracker.addMovement(event);
                }
                if (closeGripDragging) {
                    float dx = event.getRawX() - closeGripDownRawX;
                    float dy = event.getRawY() - closeGripDownRawY;
                    if (!closeGripHorizontalDrag && !closeGripVerticalDrag
                            && (Math.abs(dx) > touchSlop || Math.abs(dy) > touchSlop)) {
                        closeGripVerticalDrag = Math.abs(dy) > Math.abs(dx);
                        closeGripHorizontalDrag = !closeGripVerticalDrag;
                    }
                    if (closeGripHorizontalDrag) {
                        float forwardDx = fromRight ? -dx : dx;
                        float translation = Math.max(0f,
                                Math.min((float) panelWidth, forwardDx));
                        panel.setTranslationX(translation);
                    } else if (closeGripVerticalDrag) {
                        int minTop = panelMargin;
                        int maxTop = Math.max(
                                minTop, getHeight() - panelMargin - panelHeight);
                        float minOffset = minTop - closeGripStartTop;
                        float maxOffset = maxTop - closeGripStartTop;
                        closeGripVerticalOffset = Math.max(
                                minOffset, Math.min(maxOffset, dy));
                        panel.setTranslationY(closeGripVerticalOffset);
                    }
                }
                return true;
            case MotionEvent.ACTION_UP:
                if (!closeGripDragging) {
                    recycleCloseGripVelocityTracker();
                    return true;
                }
                if (closeGripVelocityTracker != null) {
                    closeGripVelocityTracker.addMovement(event);
                    closeGripVelocityTracker.computeCurrentVelocity(1000);
                }
                float velocityX = closeGripVelocityTracker != null
                        ? closeGripVelocityTracker.getXVelocity() : 0f;
                float dxUp = event.getRawX() - closeGripDownRawX;
                float dyUp = event.getRawY() - closeGripDownRawY;
                boolean horizontalDrag = closeGripHorizontalDrag;
                boolean verticalDrag = closeGripVerticalDrag;
                closeGripDragging = false;
                closeGripHorizontalDrag = false;
                closeGripVerticalDrag = false;
                recycleCloseGripVelocityTracker();
                requestParentDisallowIntercept(view, false);
                if (!horizontalDrag && !verticalDrag
                        && Math.abs(dxUp) < touchSlop && Math.abs(dyUp) < touchSlop) {
                    view.performClick();
                    return true;
                }
                if (verticalDrag) {
                    finishCloseGripVerticalDrag();
                    return true;
                }
                if (!horizontalDrag) {
                    bouncePanelBack();
                    return true;
                }
                float closeVelocity = fromRight ? -velocityX : velocityX;
                boolean shouldClose = closeVelocity > minimumFlingVelocity
                        || panel.getTranslationX() > panelWidth * 0.5f;
                if (shouldClose) {
                    requestClose();
                } else {
                    bouncePanelBack();
                }
                return true;
            case MotionEvent.ACTION_CANCEL:
                closeGripDragging = false;
                closeGripHorizontalDrag = false;
                closeGripVerticalDrag = false;
                closeGripVerticalOffset = 0f;
                recycleCloseGripVelocityTracker();
                requestParentDisallowIntercept(view, false);
                bouncePanelBack();
                return true;
            default:
                return true;
        }
    }

    private void bouncePanelBack() {
        if (!open) {
            return;
        }
        panel.animate().cancel();
        panel.animate()
                .translationX(0f)
                .translationY(0f)
                .setDuration(ANIMATION_MS)
                .setInterpolator(new DecelerateInterpolator())
                .start();
    }

    private void finishCloseGripVerticalDrag() {
        int minTop = panelMargin;
        int maxTop = Math.max(minTop, getHeight() - panelMargin - panelHeight);
        int newTop = Math.round(closeGripStartTop + closeGripVerticalOffset);
        newTop = Math.max(minTop, Math.min(maxTop, newTop));
        int newCenter = clampHandleCenter(newTop + panelHeight / 2);
        float density = getResources().getDisplayMetrics().density;
        int newDp = Math.round(newCenter / density);
        if (savedHandleCenterDp == null || savedHandleCenterDp != newDp) {
            savedHandleCenterDp = newDp;
            if (handlePositionListener != null) {
                handlePositionListener.onHandleCenterChanged(newDp);
            }
        }
        closeGripVerticalOffset = 0f;
        panel.setTranslationY(0f);
        updateHandlePosition();
        updatePanelLayout();
    }

    private void cancelHandleGesture() {
        int mode = handleGestureMode;
        handleGestureMode = HANDLE_MODE_NONE;
        recycleHandleVelocityTracker();
        if (mode == HANDLE_MODE_VERTICAL) {
            applyHandleCenter(handleStartCenterY);
        }
    }

    private void cancelCloseGripGesture() {
        closeGripDragging = false;
        closeGripHorizontalDrag = false;
        closeGripVerticalDrag = false;
        closeGripVerticalOffset = 0f;
        panel.setTranslationY(0f);
        recycleCloseGripVelocityTracker();
    }

    private void recycleHandleVelocityTracker() {
        if (handleVelocityTracker != null) {
            handleVelocityTracker.recycle();
            handleVelocityTracker = null;
        }
    }

    private void recycleCloseGripVelocityTracker() {
        if (closeGripVelocityTracker != null) {
            closeGripVelocityTracker.recycle();
            closeGripVelocityTracker = null;
        }
    }

    private void requestParentDisallowIntercept(View view, boolean disallow) {
        if (view.getParent() != null) {
            view.getParent().requestDisallowInterceptTouchEvent(disallow);
        }
    }

    private void updateGestureExclusion() {
        boolean panelVisible = panel.getVisibility() == VISIBLE;
        excludeFromSystemGestures(handle, handle.getVisibility() == VISIBLE);
        excludeFromSystemGestures(closeGrip, panelVisible);
        excludeFromSystemGestures(rightCloseGrip, panelVisible);
    }

    private void excludeFromSystemGestures(View view, boolean visible) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            return;
        }
        if (visible && view.getWidth() > 0 && view.getHeight() > 0) {
            view.setSystemGestureExclusionRects(Collections.singletonList(
                    new Rect(0, 0, view.getWidth(), view.getHeight())));
        } else {
            view.setSystemGestureExclusionRects(Collections.<Rect>emptyList());
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        panel.animate().cancel();
        handle.animate().cancel();
        cancelHandleGesture();
        cancelCloseGripGesture();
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

    private String accessibleLabel(FullKeyPanelCatalog.Key key) {
        switch (key.id()) {
            case "ctrl":
            case "alt":
            case "shift":
                return getContext().getString(R.string.key_panel_key_modifier, key.label());
            case "cmd":
                return key.action() == FullKeyPanelCatalog.Action.CMD_TAP
                        ? key.label()
                        : getContext().getString(R.string.key_panel_key_modifier, key.label());
            case "esc":
                return getContext().getString(R.string.key_panel_key_esc);
            case "tab":
                return getContext().getString(R.string.key_panel_key_tab);
            case "enter":
                return getContext().getString(R.string.key_panel_key_enter);
            case "backspace":
                return getContext().getString(R.string.key_panel_key_backspace);
            case "space":
                return getContext().getString(R.string.key_panel_key_space);
            case "menu":
                return getContext().getString(R.string.key_panel_key_context_menu);
            case "left":
                return getContext().getString(R.string.key_panel_key_left);
            case "right":
                return getContext().getString(R.string.key_panel_key_right);
            case "up":
                return getContext().getString(R.string.key_panel_key_up);
            case "down":
                return getContext().getString(R.string.key_panel_key_down);
            case "del":
                return getContext().getString(R.string.key_panel_key_delete_forward);
            case "fn":
                return "Fn";
            default:
                return key.label();
        }
    }

    private final class KeyView extends FrameLayout {
        private final FullKeyPanelCatalog.Key key;
        private final TextView hintView;
        private final TextView labelView;
        private final ImageView iconView;

        KeyView(FullKeyPanelCatalog.Key key) {
            super(FullKeyPanelOverlay.this.getContext());
            this.key = key;
            setBackgroundResource(R.drawable.bg_key_cap);
            setClickable(true);
            setFocusable(false);
            setFocusableInTouchMode(false);
            setContentDescription(accessibleLabel(key));
            setOnClickListener(v -> dispatchKey(key, false));
            if (key.longPress() != FullKeyPanelCatalog.LongPress.NONE
                    || key.longPressChar() != 0) {
                setOnLongClickListener(v -> {
                    dispatchKey(key, true);
                    return true;
                });
            }

            LinearLayout content = new LinearLayout(getContext());
            content.setOrientation(LinearLayout.VERTICAL);
            content.setGravity(Gravity.CENTER);
            content.setClickable(false);
            content.setFocusable(false);

            hintView = createHintView(key);
            if (hintView != null) {
                content.addView(hintView, new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT));
            }

            String icon = key.icon();
            int iconRes = icon == null ? 0 : KeyPanelOverlay.keyIconResId(icon);
            if (iconRes != 0) {
                iconView = new ImageView(getContext());
                iconView.setImageResource(iconRes);
                iconView.setScaleType(ImageView.ScaleType.CENTER);
                iconView.setAdjustViewBounds(false);
                iconView.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
                LinearLayout.LayoutParams iconParams = new LinearLayout.LayoutParams(
                        dp(22), dp(22));
                iconParams.gravity = Gravity.CENTER_HORIZONTAL;
                content.addView(iconView, iconParams);
                labelView = null;
            } else {
                iconView = null;
                labelView = new TextView(getContext());
                labelView.setText(key.label());
                labelView.setGravity(Gravity.CENTER);
                labelView.setSingleLine(true);
                labelView.setIncludeFontPadding(false);
                labelView.setTypeface(Typeface.DEFAULT_BOLD);
                labelView.setTextSize(TypedValue.COMPLEX_UNIT_SP,
                        key.label().length() <= 1 ? 13 : 10);
                labelView.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
                content.addView(labelView, new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT));
            }

            addView(content, new FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.MATCH_PARENT));

            TextView badgeView = createBadgeView(key);
            if (badgeView != null) {
                FrameLayout.LayoutParams badgeParams = new FrameLayout.LayoutParams(
                        FrameLayout.LayoutParams.WRAP_CONTENT,
                        FrameLayout.LayoutParams.WRAP_CONTENT,
                        Gravity.END | Gravity.TOP);
                badgeParams.setMargins(0, dp(2), dp(2), 0);
                addView(badgeView, badgeParams);
            }
        }

        private TextView createHintView(FullKeyPanelCatalog.Key key) {
            if (key.hint().isEmpty()) {
                return null;
            }
            TextView hint = new TextView(getContext());
            hint.setText(key.hint());
            hint.setGravity(Gravity.CENTER);
            hint.setSingleLine(true);
            hint.setIncludeFontPadding(false);
            hint.setTextSize(TypedValue.COMPLEX_UNIT_SP, 8);
            hint.setTextColor(colorTextSecondary);
            hint.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            return hint;
        }

        private TextView createBadgeView(FullKeyPanelCatalog.Key key) {
            String badge = key.badge();
            if (badge == null || badge.isEmpty()) {
                return null;
            }
            String text = FullKeyPanelCatalog.BADGE_INSTANT.equals(badge)
                    ? getContext().getString(R.string.full_key_panel_badge_instant)
                    : badge;
            TextView badgeView = new TextView(getContext());
            badgeView.setText(text);
            badgeView.setSingleLine(true);
            badgeView.setIncludeFontPadding(false);
            badgeView.setTypeface(Typeface.DEFAULT_BOLD);
            badgeView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 7);
            badgeView.setTextColor(colorAccent);
            GradientDrawable background = new GradientDrawable();
            background.setColor(colorAccentSurface);
            background.setCornerRadius(dp(4));
            badgeView.setBackground(background);
            badgeView.setPadding(dp(2), 0, dp(2), 0);
            badgeView.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            return badgeView;
        }

        void applyState(FullKeyPanelState panelState) {
            boolean selected;
            switch (key.action()) {
                case CTRL:
                    selected = panelState.hasModifier(FullKeyPanelState.CTRL);
                    break;
                case ALT:
                    selected = panelState.hasModifier(FullKeyPanelState.ALT);
                    break;
                case SHIFT:
                    selected = panelState.hasModifier(FullKeyPanelState.SHIFT);
                    break;
                case CMD_TOGGLE:
                    selected = panelState.hasModifier(FullKeyPanelState.CMD);
                    break;
                case FN:
                    selected = panelState.layer() == FullKeyPanelCatalog.Layer.FN;
                    break;
                case CMD_TAP:
                case CHARACTER:
                default:
                    selected = false;
                    break;
            }
            setSelected(selected);
            int color = selected ? colorAccent : colorTextPrimary;
            if (labelView != null) {
                labelView.setTextColor(color);
            }
            if (iconView != null) {
                iconView.setImageTintList(ColorStateList.valueOf(color));
            }
        }
    }
}
