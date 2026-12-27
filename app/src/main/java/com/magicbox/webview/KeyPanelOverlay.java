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
import android.view.ViewGroup;
import android.view.animation.AccelerateInterpolator;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.viewpager2.widget.ViewPager2;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

public final class KeyPanelOverlay extends FrameLayout {
    public interface Listener {
        void onKey(KeyPanelCatalog.Key key);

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
    private static final int PANEL_SIDE_PADDING_DP = 8;
    private static final int PANEL_MARGIN_DP = 8;
    private static final int PAGE_INDICATOR_HEIGHT_DP = 10;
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
    private final int pageIndicatorHeight;
    private final int handleHeight;
    private final int closeGripTouchWidth;

    private final int colorTextPrimary;
    private final int colorTextSecondary;
    private final int colorAccent;

    private final FrameLayout handle;
    private final View handleBar;
    private final FrameLayout closeGrip;
    private final FrameLayout rightCloseGrip;
    private final FrameLayout panel;
    private final ViewPager2 groupPager;
    private final LinearLayout pageDots;
    private final OuterGroupAdapter outerAdapter;
    private final GroupPagerAdapter[] groupAdapters =
            new GroupPagerAdapter[KeyPanelCatalog.GROUP_COUNT];
    private final KeyPanelPageModel.GroupPages[] groupPagesModel =
            new KeyPanelPageModel.GroupPages[KeyPanelCatalog.GROUP_COUNT];
    private final int[] groupPages = new int[KeyPanelCatalog.GROUP_COUNT];
    private final ViewPager2[] groupPagers = new ViewPager2[KeyPanelCatalog.GROUP_COUNT];

    private Listener listener;
    private HandlePositionListener handlePositionListener;
    private boolean available;
    private boolean open;
    private int panelWidth;
    private int currentGroup;
    private int currentModifiers;
    private int lastAvailableRows = 1;
    private KeyPanelSettings settings = KeyPanelSettings.defaults();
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

        touchSlop = ViewConfiguration.get(context).getScaledTouchSlop();
        minimumFlingVelocity = ViewConfiguration.get(context).getScaledMinimumFlingVelocity();
        panelMargin = dp(PANEL_MARGIN_DP);
        rowHeight = dp(ROW_HEIGHT_DP);
        rowPitch = dp(ROW_HEIGHT_DP + ROW_GAP_DP);
        panelPadding = dp(PANEL_PADDING_DP);
        panelSidePadding = dp(PANEL_SIDE_PADDING_DP);
        pageIndicatorHeight = dp(PAGE_INDICATOR_HEIGHT_DP);
        handleHeight = dp(HANDLE_HEIGHT_DP);
        closeGripTouchWidth = dp(CLOSE_GRIP_TOUCH_WIDTH_DP);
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
                0, 0, Gravity.TOP | Gravity.START);
        panelParams.setMargins(panelMargin, panelMargin, panelMargin, 0);
        addView(panel, panelParams);

        for (int group = 0; group < KeyPanelCatalog.GROUP_COUNT; group++) {
            groupAdapters[group] = new GroupPagerAdapter(group);
        }
        outerAdapter = new OuterGroupAdapter();

        groupPager = new ViewPager2(context);
        groupPager.setOrientation(ViewPager2.ORIENTATION_VERTICAL);
        groupPager.setOffscreenPageLimit(KeyPanelCatalog.GROUP_COUNT - 1);
        groupPager.setFocusable(false);
        groupPager.setFocusableInTouchMode(false);
        groupPager.setDescendantFocusability(FOCUS_BLOCK_DESCENDANTS);
        groupPager.registerOnPageChangeCallback(new ViewPager2.OnPageChangeCallback() {
            @Override
            public void onPageSelected(int position) {
                if (position >= 0 && position < KeyPanelCatalog.GROUP_COUNT) {
                    currentGroup = position;
                }
            }

            @Override
            public void onPageScrollStateChanged(int state) {
                if (state == ViewPager2.SCROLL_STATE_IDLE) {
                    updateDots();
                    updatePanelHeight();
                }
            }
        });
        FrameLayout.LayoutParams groupPagerParams = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, 0, Gravity.TOP | Gravity.START);
        groupPagerParams.setMargins(
                panelSidePadding, panelPadding, panelSidePadding, 0);
        panel.addView(groupPager, groupPagerParams);
        groupPager.setAdapter(outerAdapter);

        pageDots = new LinearLayout(context);
        pageDots.setOrientation(LinearLayout.HORIZONTAL);
        pageDots.setGravity(Gravity.CENTER);
        pageDots.setClickable(false);
        pageDots.setFocusable(false);
        pageDots.setFocusableInTouchMode(false);
        pageDots.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        pageDots.setDescendantFocusability(FOCUS_BLOCK_DESCENDANTS);
        FrameLayout.LayoutParams dotsParams = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                pageIndicatorHeight, Gravity.BOTTOM | Gravity.START);
        dotsParams.setMargins(
                panelSidePadding, 0, panelSidePadding, panelPadding);
        panel.addView(pageDots, dotsParams);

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

        rebuildPages(lastAvailableRows);
        setAvailable(false);
    }

    private FrameLayout createCloseGrip(boolean onRight) {
        FrameLayout grip = new FrameLayout(getContext());
        grip.setBackground(null);
        grip.setClickable(true);
        grip.setContentDescription(getContext().getString(R.string.key_panel_close));
        grip.setOnClickListener(v -> requestClose());
        grip.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
        grip.setFocusable(false);
        grip.setFocusableInTouchMode(false);
        grip.setDescendantFocusability(FOCUS_BLOCK_DESCENDANTS);
        grip.setOnTouchListener((view, event) -> onCloseGripTouch(view, event, onRight));
        grip.addOnLayoutChangeListener((v, left, top, right, bottom, oldLeft, oldTop,
                oldRight, oldBottom) -> updateGestureExclusion());
        View gripBar = new View(getContext());
        gripBar.setBackgroundResource(R.drawable.bg_key_close_grip);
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

    public void setPanelSettings(KeyPanelSettings settings, Integer savedHandleCenterDp) {
        this.savedHandleCenterDp = savedHandleCenterDp;
        KeyPanelSettings newSettings = settings == null
                ? KeyPanelSettings.defaults() : settings;
        boolean changed = !this.settings.equals(newSettings);
        this.settings = newSettings;
        if (changed) {
            applyPanelOpacity();
            rebuildPages(lastAvailableRows);
        }
        if (getWidth() > 0 && getHeight() > 0) {
            updatePanelMetrics();
        }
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

    public void setModifiers(int modifiers) {
        currentModifiers = modifiers;
        refreshModifiers();
    }

    private void applyPanelOpacity() {
        Drawable background = panel.getBackground();
        if (background == null) {
            return;
        }
        background = background.mutate();
        background.setAlpha(Math.round((100 - settings.opacity()) / 100f * 255f));
        panel.setBackground(background);
    }

    private void rebuildPages(int availableRows) {
        for (int group = 0; group < KeyPanelCatalog.GROUP_COUNT; group++) {
            List<KeyPanelCatalog.Key> ordered = new ArrayList<>();
            for (String id : settings.order(group)) {
                KeyPanelCatalog.Key key = KeyPanelCatalog.findById(id);
                if (key != null) {
                    ordered.add(key);
                }
            }
            KeyPanelPageModel.GroupPages pages = KeyPanelPageModel.compute(
                    ordered, settings.columns(group), settings.rows(group), availableRows);
            groupPagesModel[group] = pages;
            int page = KeyPanelPageModel.clampPage(groupPages[group], pages.pages.size());
            groupPages[group] = page;
            groupAdapters[group].setPages(pages, settings.columns(group));
            ViewPager2 pager = groupPagers[group];
            if (pager != null && pager.getAdapter() == groupAdapters[group]
                    && pager.getCurrentItem() != page) {
                pager.setCurrentItem(page, false);
            }
        }
        updateDots();
        updatePanelHeight();
    }

    private void refreshModifiers() {
        for (int group = 0; group < KeyPanelCatalog.GROUP_COUNT; group++) {
            groupAdapters[group].refreshModifiers();
        }
    }

    private void applyKeyState(View view, KeyPanelCatalog.Key key) {
        boolean selected = key.kind == KeyPanelCatalog.Kind.MODIFIER
                && (currentModifiers & KeyPanelCatalog.modifierMask(key.id)) != 0;
        view.setSelected(selected);
        int color = selected ? colorAccent : colorTextPrimary;
        if (view instanceof TextView) {
            ((TextView) view).setTextColor(color);
        } else if (view instanceof ImageView) {
            ((ImageView) view).setImageTintList(ColorStateList.valueOf(color));
        }
    }

    static int keyIconResId(String id) {
        if (id == null) {
            return 0;
        }
        switch (id) {
            case "shift":
                return R.drawable.ic_key_shift;
            case "cmd":
                return R.drawable.ic_key_cmd;
            case "enter":
                return R.drawable.ic_key_enter;
            case "backspace":
                return R.drawable.ic_key_backspace;
            case "space":
                return R.drawable.ic_key_space;
            case "cm":
                return R.drawable.ic_key_cm;
            default:
                return 0;
        }
    }

    static String displayLabel(KeyPanelCatalog.Key key) {
        if ("insert".equals(key.id)) {
            return "IN3T";
        }
        return key.label.toUpperCase(Locale.ROOT);
    }

    private void dispatchKey(KeyPanelCatalog.Key key) {
        if (listener != null) {
            listener.onKey(key);
        }
    }

    private void updateDots() {
        pageDots.removeAllViews();
        KeyPanelPageModel.GroupPages pages = groupPagesModel[currentGroup];
        int pageCount = pages == null ? 0 : pages.pages.size();
        if (pageCount <= 1) {
            pageDots.setVisibility(GONE);
            return;
        }
        pageDots.setVisibility(VISIBLE);
        int current = KeyPanelPageModel.clampPage(groupPages[currentGroup], pageCount);
        for (int i = 0; i < pageCount; i++) {
            View dot = new View(getContext());
            GradientDrawable shape = new GradientDrawable();
            shape.setShape(GradientDrawable.OVAL);
            shape.setColor(i == current ? colorAccent : colorTextSecondary);
            if (i != current) {
                shape.setAlpha(90);
            }
            dot.setBackground(shape);
            dot.setClickable(false);
            dot.setFocusable(false);
            dot.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(dp(6), dp(6));
            params.setMargins(dp(2), 0, dp(2), 0);
            params.gravity = Gravity.CENTER_VERTICAL;
            pageDots.addView(dot, params);
        }
    }

    private void updatePanelHeight() {
        KeyPanelPageModel.GroupPages pages = groupPagesModel[currentGroup];
        int visibleRows = pages == null ? 1 : Math.max(1, pages.visibleRows);
        int pagerHeight = visibleRows * rowPitch;
        ViewGroup.LayoutParams pagerParams = groupPager.getLayoutParams();
        if (pagerParams != null && pagerParams.height != pagerHeight) {
            pagerParams.height = pagerHeight;
            groupPager.setLayoutParams(pagerParams);
        }
        int panelHeight = currentPanelHeight();
        ViewGroup.LayoutParams panelParams = panel.getLayoutParams();
        if (panelParams != null && panelParams.height != panelHeight) {
            panelParams.height = panelHeight;
            panel.setLayoutParams(panelParams);
        }
        updatePanelLayout();
        updateGestureExclusion();
    }

    private int currentPanelHeight() {
        KeyPanelPageModel.GroupPages pages = groupPagesModel[currentGroup];
        int visibleRows = pages == null ? 1 : Math.max(1, pages.visibleRows);
        int pageCount = pages == null ? 0 : pages.pages.size();
        return visibleRows * rowPitch + 2 * panelPadding
                + (pageCount > 1 ? pageIndicatorHeight : 0);
    }

    private int computeAvailableRows(int webAreaHeight) {
        int available = webAreaHeight - 2 * panelMargin - 2 * panelPadding
                - pageIndicatorHeight;
        return Math.max(1, available / rowPitch);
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
        boolean wasOpen = open;
        updatePanelMetrics();
        panel.animate().cancel();
        if (panel.getVisibility() != VISIBLE) {
            panel.setVisibility(VISIBLE);
            panel.setTranslationX(panelWidth);
        }
        if (!wasOpen) {
            resetPagesForOpen();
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

    private void resetPagesForOpen() {
        currentGroup = 0;
        for (int group = 0; group < KeyPanelCatalog.GROUP_COUNT; group++) {
            groupPages[group] = 0;
            ViewPager2 pager = groupPagers[group];
            if (pager != null) {
                pager.setCurrentItem(0, false);
            }
        }
        groupPager.setCurrentItem(0, false);
        updateDots();
        updatePanelHeight();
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
        int availableRows = computeAvailableRows(height);
        if (availableRows != lastAvailableRows) {
            lastAvailableRows = availableRows;
            rebuildPages(availableRows);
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
        Integer offsetPx = savedHandleCenterDp == null ? null
                : Math.round(savedHandleCenterDp * getResources().getDisplayMetrics().density);
        return KeyPanelHandlePosition.effectiveCenter(
                offsetPx, 0, getHeight(), handleHeight, panelMargin);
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
        int panelHeight = params.height > 0 ? params.height : currentPanelHeight();
        int panelTop = KeyPanelHandlePosition.panelTop(
                effectiveHandleCenterPx(), panelHeight, 0, getHeight(), panelMargin);
        boolean changed = params.width != panelWidth
                || params.leftMargin != panelMargin
                || params.rightMargin != panelMargin
                || params.topMargin != panelTop
                || params.bottomMargin != 0
                || params.height != panelHeight
                || params.gravity != (Gravity.TOP | Gravity.START);
        if (!changed) {
            return;
        }
        params.width = panelWidth;
        params.height = panelHeight;
        params.gravity = Gravity.TOP | Gravity.START;
        params.setMargins(panelMargin, panelTop, panelMargin, 0);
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
                    float translation = Math.max(0f, Math.min((float) panelWidth, panelWidth + dx));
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
                        close(true);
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
                    close(true);
                }
                return true;
            default:
                return true;
        }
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
                        float translation = Math.max(0f, Math.min((float) panelWidth, forwardDx));
                        panel.setTranslationX(translation);
                    } else if (closeGripVerticalDrag) {
                        int panelHeight = panel.getHeight() > 0
                                ? panel.getHeight() : currentPanelHeight();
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
        int panelHeight = panel.getHeight() > 0
                ? panel.getHeight() : currentPanelHeight();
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

    private void beginHandleDrag() {
        boolean wasOpen = open;
        updatePanelMetrics();
        panel.animate().cancel();
        panel.setVisibility(VISIBLE);
        panel.setTranslationX(panelWidth);
        open = true;
        if (!wasOpen) {
            resetPagesForOpen();
            notifyPanelOpened();
        }
        updateGestureExclusion();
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

    private String accessibleLabel(KeyPanelCatalog.Key key) {
        switch (key.id) {
            case "ctrl":
            case "alt":
            case "shift":
            case "cmd":
                return getContext().getString(R.string.key_panel_key_modifier, key.label);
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
            case "cm":
                return getContext().getString(R.string.key_panel_key_context_menu);
            case "home":
                return getContext().getString(R.string.key_panel_key_home);
            case "end":
                return getContext().getString(R.string.key_panel_key_end);
            case "left":
                return getContext().getString(R.string.key_panel_key_left);
            case "up":
                return getContext().getString(R.string.key_panel_key_up);
            case "down":
                return getContext().getString(R.string.key_panel_key_down);
            case "right":
                return getContext().getString(R.string.key_panel_key_right);
            case "del":
                return getContext().getString(R.string.key_panel_key_delete_forward);
            case "insert":
                return getContext().getString(R.string.key_panel_key_insert);
            case "pgup":
                return getContext().getString(R.string.key_panel_key_page_up);
            case "pgdn":
                return getContext().getString(R.string.key_panel_key_page_down);
            default:
                if (key.kind == KeyPanelCatalog.Kind.SYMBOL) {
                    return getContext().getString(R.string.key_panel_key_symbol, key.label);
                }
                if (key.kind == KeyPanelCatalog.Kind.FUNCTION) {
                    return getContext().getString(R.string.key_panel_key_function, key.label);
                }
                return key.label;
        }
    }

    private static final class GroupPagerHolder extends RecyclerView.ViewHolder {
        final ViewPager2 pager;
        int group = -1;

        GroupPagerHolder(ViewPager2 pager) {
            super(pager);
            this.pager = pager;
        }
    }

    private final class OuterGroupAdapter extends RecyclerView.Adapter<GroupPagerHolder> {
        @Override
        public int getItemCount() {
            return KeyPanelCatalog.GROUP_COUNT;
        }

        @Override
        public GroupPagerHolder onCreateViewHolder(ViewGroup parent, int viewType) {
            ViewPager2 pager = new ViewPager2(parent.getContext());
            pager.setOrientation(ViewPager2.ORIENTATION_HORIZONTAL);
            pager.setLayoutParams(new RecyclerView.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            pager.setFocusable(false);
            pager.setFocusableInTouchMode(false);
            pager.setDescendantFocusability(FOCUS_BLOCK_DESCENDANTS);
            GroupPagerHolder holder = new GroupPagerHolder(pager);
            pager.registerOnPageChangeCallback(new ViewPager2.OnPageChangeCallback() {
                @Override
                public void onPageSelected(int position) {
                    int group = holder.group;
                    if (group < 0 || group >= KeyPanelCatalog.GROUP_COUNT) {
                        return;
                    }
                    groupPages[group] = position;
                    if (group == currentGroup) {
                        updateDots();
                    }
                }
            });
            return holder;
        }

        @Override
        public void onBindViewHolder(GroupPagerHolder holder, int position) {
            int group = position;
            int previous = holder.group;
            if (previous >= 0 && previous != group && groupPagers[previous] == holder.pager) {
                groupPagers[previous] = null;
            }
            GroupPagerAdapter adapter = groupAdapters[group];
            int page = KeyPanelPageModel.clampPage(groupPages[group], adapter.getItemCount());
            holder.group = group;
            groupPages[group] = page;
            groupPagers[group] = holder.pager;
            if (holder.pager.getAdapter() != adapter) {
                holder.pager.setAdapter(adapter);
            }
            if (holder.pager.getCurrentItem() != page) {
                holder.pager.setCurrentItem(page, false);
            }
        }

        @Override
        public void onViewRecycled(GroupPagerHolder holder) {
            int group = holder.group;
            if (group >= 0 && group < KeyPanelCatalog.GROUP_COUNT
                    && groupPagers[group] == holder.pager) {
                groupPagers[group] = null;
            }
            holder.group = -1;
        }
    }

    private static final class GroupPageHolder extends RecyclerView.ViewHolder {
        final RecyclerView gridView;
        KeyGridAdapter gridAdapter;

        GroupPageHolder(RecyclerView gridView) {
            super(gridView);
            this.gridView = gridView;
        }
    }

    private final class GroupPagerAdapter extends RecyclerView.Adapter<GroupPageHolder> {
        private final int group;
        private final Set<KeyGridAdapter> liveGridAdapters = new LinkedHashSet<>();
        private KeyPanelPageModel.GroupPages pages;
        private int columns = 10;

        GroupPagerAdapter(int group) {
            this.group = group;
        }

        void setPages(KeyPanelPageModel.GroupPages pages, int columns) {
            this.pages = pages;
            this.columns = columns;
            liveGridAdapters.clear();
            notifyDataSetChanged();
        }

        @Override
        public int getItemCount() {
            return pages == null ? 0 : pages.pages.size();
        }

        @Override
        public GroupPageHolder onCreateViewHolder(ViewGroup parent, int viewType) {
            RecyclerView gridView = new RecyclerView(parent.getContext());
            gridView.setLayoutParams(new RecyclerView.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            gridView.setFocusable(false);
            gridView.setFocusableInTouchMode(false);
            gridView.setDescendantFocusability(FOCUS_BLOCK_DESCENDANTS);
            gridView.setClipToPadding(false);
            gridView.setOverScrollMode(OVER_SCROLL_NEVER);
            return new GroupPageHolder(gridView);
        }

        @Override
        public void onBindViewHolder(GroupPageHolder holder, int position) {
            if (pages == null || position < 0 || position >= pages.pages.size()) {
                return;
            }
            if (holder.gridAdapter != null) {
                liveGridAdapters.remove(holder.gridAdapter);
            }
            holder.gridView.setLayoutManager(
                    new GridLayoutManager(holder.gridView.getContext(), columns));
            KeyGridAdapter adapter = new KeyGridAdapter(pages.pages.get(position));
            holder.gridView.setAdapter(adapter);
            holder.gridAdapter = adapter;
            liveGridAdapters.add(adapter);
        }

        @Override
        public void onViewRecycled(GroupPageHolder holder) {
            if (holder.gridAdapter != null) {
                liveGridAdapters.remove(holder.gridAdapter);
                holder.gridAdapter = null;
            }
            holder.gridView.setAdapter(null);
        }

        void refreshModifiers() {
            for (KeyGridAdapter adapter : new ArrayList<>(liveGridAdapters)) {
                adapter.notifyDataSetChanged();
            }
        }
    }

    private static final class KeyViewHolder extends RecyclerView.ViewHolder {
        KeyViewHolder(View itemView) {
            super(itemView);
        }
    }

    private final class KeyGridAdapter extends RecyclerView.Adapter<KeyViewHolder> {
        private final List<KeyPanelCatalog.Key> keys;

        KeyGridAdapter(List<KeyPanelCatalog.Key> keys) {
            this.keys = keys;
        }

        @Override
        public int getItemCount() {
            return keys.size();
        }

        @Override
        public int getItemViewType(int position) {
            return keyIconResId(keys.get(position).id) != 0 ? 1 : 0;
        }

        @Override
        public KeyViewHolder onCreateViewHolder(ViewGroup parent, int viewType) {
            if (viewType == 1) {
                ImageView view = new ImageView(parent.getContext());
                RecyclerView.LayoutParams params = new RecyclerView.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, rowHeight);
                params.setMargins(dp(2), dp(ROW_GAP_DP / 2), dp(2), dp(ROW_GAP_DP / 2));
                view.setLayoutParams(params);
                view.setScaleType(ImageView.ScaleType.CENTER);
                view.setBackgroundResource(R.drawable.bg_key_cap);
                view.setClickable(true);
                view.setFocusable(false);
                view.setFocusableInTouchMode(false);
                return new KeyViewHolder(view);
            }
            TextView view = new TextView(parent.getContext());
            RecyclerView.LayoutParams params = new RecyclerView.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, rowHeight);
            params.setMargins(dp(2), dp(ROW_GAP_DP / 2), dp(2), dp(ROW_GAP_DP / 2));
            view.setLayoutParams(params);
            view.setTextColor(colorTextPrimary);
            view.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
            view.setTypeface(Typeface.DEFAULT_BOLD);
            view.setAutoSizeTextTypeUniformWithConfiguration(
                    6, 11, 1, TypedValue.COMPLEX_UNIT_SP);
            view.setGravity(Gravity.CENTER);
            view.setPadding(dp(2), 0, dp(2), 0);
            view.setBackgroundResource(R.drawable.bg_key_cap);
            view.setClickable(true);
            view.setFocusable(false);
            view.setFocusableInTouchMode(false);
            view.setSingleLine(true);
            view.setIncludeFontPadding(false);
            return new KeyViewHolder(view);
        }

        @Override
        public void onBindViewHolder(KeyViewHolder holder, int position) {
            KeyPanelCatalog.Key key = keys.get(position);
            int iconResId = keyIconResId(key.id);
            if (iconResId != 0) {
                ImageView view = (ImageView) holder.itemView;
                view.setImageResource(iconResId);
            } else {
                TextView view = (TextView) holder.itemView;
                view.setText(displayLabel(key));
            }
            holder.itemView.setContentDescription(accessibleLabel(key));
            holder.itemView.setOnClickListener(v -> dispatchKey(key));
            applyKeyState(holder.itemView, key);
        }
    }
}
