package com.magicbox.webview;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.util.AttributeSet;
import android.view.View;
import android.view.animation.LinearInterpolator;

/** Draws the page-loading progress bar and spinner over the web area. */
public final class PageLoadingOverlay extends View {
    private static final int BAR_START_COLOR = 0xFF8B5CF6;
    private static final int BAR_END_COLOR = 0xFFF97316;
    private static final float BAR_HEIGHT_DP = 3f;
    private static final float SPINNER_RADIUS_DP = 22f;
    private static final float SPINNER_DOT_RADIUS_DP = 3f;
    private static final float SPINNER_DOT_ORBIT_DP = 10f;
    private static final float SPINNER_SHADOW_RADIUS_DP = 32f;
    private static final float SPINNER_SHADOW_OFFSET_DP = 3f;
    private static final int SPINNER_COLOR = 0xFFFFFFFF;
    private static final int SPINNER_DOT_COLOR = 0xFF111827;
    private static final long SPIN_MS = 900L;
    private static final long FADE_IN_MS = 120L;
    private static final long FADE_OUT_MS = 180L;

    private final Paint barPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint shadowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint spinnerPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dotPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float barHeight;
    private final float spinnerRadius;
    private final float dotRadius;
    private final float dotOrbit;
    private final float shadowRadius;
    private final float shadowOffset;
    private float centerX;
    private float centerY;
    private int progress;
    private float spinnerAngle;
    private ValueAnimator spinAnimator;

    public PageLoadingOverlay(Context context) {
        this(context, null);
    }

    public PageLoadingOverlay(Context context, AttributeSet attrs) {
        super(context, attrs);
        float density = getResources().getDisplayMetrics().density;
        barHeight = BAR_HEIGHT_DP * density;
        spinnerRadius = SPINNER_RADIUS_DP * density;
        dotRadius = SPINNER_DOT_RADIUS_DP * density;
        dotOrbit = SPINNER_DOT_ORBIT_DP * density;
        shadowRadius = SPINNER_SHADOW_RADIUS_DP * density;
        shadowOffset = SPINNER_SHADOW_OFFSET_DP * density;
        barPaint.setColor(BAR_START_COLOR);
        spinnerPaint.setColor(SPINNER_COLOR);
        dotPaint.setColor(SPINNER_DOT_COLOR);
        setWillNotDraw(false);
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        centerX = w / 2f;
        centerY = h / 2f;
        if (w > 0) {
            barPaint.setShader(new LinearGradient(
                    0f, 0f, w, 0f, BAR_START_COLOR, BAR_END_COLOR, Shader.TileMode.CLAMP));
        }
        if (shadowRadius > 0f) {
            shadowPaint.setShader(new RadialGradient(
                    centerX,
                    centerY + shadowOffset,
                    shadowRadius,
                    new int[] {0x30000000, 0x00000000},
                    new float[] {0f, 1f},
                    Shader.TileMode.CLAMP));
        }
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        int width = getWidth();
        if (progress > 0 && width > 0) {
            float barWidth = width * Math.min(progress, 100) / 100f;
            canvas.drawRect(0f, 0f, barWidth, barHeight, barPaint);
        }
        canvas.drawCircle(centerX, centerY + shadowOffset, shadowRadius, shadowPaint);
        canvas.drawCircle(centerX, centerY, spinnerRadius, spinnerPaint);
        double radians = Math.toRadians(spinnerAngle);
        float dotX = centerX + (float) Math.cos(radians) * dotOrbit;
        float dotY = centerY + (float) Math.sin(radians) * dotOrbit;
        canvas.drawCircle(dotX, dotY, dotRadius, dotPaint);
    }

    public void showLoading(int progress) {
        this.progress = clamp(progress);
        animate().cancel();
        if (getVisibility() != VISIBLE) {
            setVisibility(VISIBLE);
            setAlpha(0f);
            animate().alpha(1f).setDuration(FADE_IN_MS).start();
        } else {
            setAlpha(1f);
        }
        if (spinAnimator == null) {
            spinAnimator = ValueAnimator.ofFloat(0f, 360f);
            spinAnimator.setDuration(SPIN_MS);
            spinAnimator.setInterpolator(new LinearInterpolator());
            spinAnimator.setRepeatCount(ValueAnimator.INFINITE);
            spinAnimator.setRepeatMode(ValueAnimator.RESTART);
            spinAnimator.addUpdateListener(animation -> {
                spinnerAngle = (float) animation.getAnimatedValue();
                invalidate();
            });
        }
        if (!spinAnimator.isStarted()) {
            spinAnimator.start();
        }
        invalidate();
    }

    public void setProgress(int progress) {
        this.progress = clamp(progress);
        invalidate();
    }

    public void fadeOut() {
        if (getVisibility() != VISIBLE) {
            return;
        }
        animate().cancel();
        animate()
                .alpha(0f)
                .setDuration(FADE_OUT_MS)
                .withEndAction(() -> {
                    setVisibility(GONE);
                    setAlpha(1f);
                    progress = 0;
                    stopSpin();
                    invalidate();
                })
                .start();
    }

    public void hideImmediately() {
        animate().cancel();
        stopSpin();
        setVisibility(GONE);
        setAlpha(1f);
        progress = 0;
        spinnerAngle = 0f;
        invalidate();
    }

    @Override
    protected void onDetachedFromWindow() {
        animate().cancel();
        stopSpin();
        super.onDetachedFromWindow();
    }

    private void stopSpin() {
        if (spinAnimator != null) {
            spinAnimator.cancel();
        }
    }

    private static int clamp(int progress) {
        return Math.max(0, Math.min(100, progress));
    }
}
