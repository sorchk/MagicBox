package com.magicbox.webview;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.util.AttributeSet;
import android.util.TypedValue;
import android.view.MotionEvent;
import android.view.View;
import java.util.ArrayList;
import java.util.List;

/**
 * A compact 3x3 pattern lock input with a pure-Android canvas implementation.
 */
public class PatternLockView extends View {
    public interface OnPatternListener {
        void onPatternStart();

        void onPatternProgress(String pattern);

        void onPatternComplete(String pattern);
    }

    private static final int COLUMNS = 3;
    private static final int ROWS = 3;
    private static final int DOT_COUNT = COLUMNS * ROWS;

    private final Paint normalDotPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint normalRingPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint activeDotPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint activeRingPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint linePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final List<Integer> pattern = new ArrayList<>();
    private final Path linePath = new Path();

    private OnPatternListener listener;
    private float cellSize;
    private float offsetX;
    private float offsetY;
    private float fingerX;
    private float fingerY;
    private boolean tracking;

    public PatternLockView(Context context) {
        super(context);
        init();
    }

    public PatternLockView(Context context, AttributeSet attrs) {
        super(context, attrs);
        init();
    }

    public PatternLockView(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        init();
    }

    private void init() {
        normalDotPaint.setStyle(Paint.Style.FILL);
        normalDotPaint.setColor(resolveColor(R.attr.mbColorTextTertiary));
        normalRingPaint.setStyle(Paint.Style.STROKE);
        normalRingPaint.setStrokeWidth(dp(1.5f));
        normalRingPaint.setColor(resolveColor(R.attr.mbColorBorder));
        activeDotPaint.setStyle(Paint.Style.FILL);
        activeDotPaint.setColor(resolveColor(R.attr.mbColorAccent));
        activeRingPaint.setStyle(Paint.Style.STROKE);
        activeRingPaint.setStrokeWidth(dp(2f));
        activeRingPaint.setColor(resolveColor(R.attr.mbColorAccent));
        linePaint.setStyle(Paint.Style.STROKE);
        linePaint.setStrokeCap(Paint.Cap.ROUND);
        linePaint.setStrokeJoin(Paint.Join.ROUND);
        linePaint.setStrokeWidth(dp(5f));
        linePaint.setColor(resolveColor(R.attr.mbColorAccent));
        linePaint.setAlpha(200);
    }

    public void setOnPatternListener(OnPatternListener listener) {
        this.listener = listener;
    }

    public void clearPattern() {
        pattern.clear();
        linePath.reset();
        tracking = false;
        invalidate();
    }

    @Override
    protected void onSizeChanged(int width, int height, int oldWidth, int oldHeight) {
        super.onSizeChanged(width, height, oldWidth, oldHeight);
        cellSize = Math.min(width, height) / 3f;
        offsetX = (width - cellSize * COLUMNS) / 2f;
        offsetY = (height - cellSize * ROWS) / 2f;
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override
    public boolean onTouchEvent(MotionEvent event) {
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                requestParentDisallowIntercept(true);
                pattern.clear();
                linePath.reset();
                tracking = true;
                fingerX = event.getX();
                fingerY = event.getY();
                if (listener != null) {
                    listener.onPatternStart();
                }
                int downDot = findDot(fingerX, fingerY);
                if (downDot >= 0) {
                    addDot(downDot);
                }
                invalidate();
                return true;
            case MotionEvent.ACTION_MOVE:
                if (!tracking) {
                    break;
                }
                fingerX = event.getX();
                fingerY = event.getY();
                int moveDot = findDot(fingerX, fingerY);
                if (moveDot >= 0 && !pattern.contains(moveDot)) {
                    addDot(moveDot);
                }
                invalidate();
                return true;
            case MotionEvent.ACTION_UP:
                if (tracking) {
                    tracking = false;
                    if (!pattern.isEmpty() && listener != null) {
                        listener.onPatternComplete(patternString());
                    }
                    requestParentDisallowIntercept(false);
                }
                invalidate();
                return true;
            case MotionEvent.ACTION_CANCEL:
                tracking = false;
                requestParentDisallowIntercept(false);
                invalidate();
                return true;
            default:
                break;
        }
        return super.onTouchEvent(event);
    }

    private void requestParentDisallowIntercept(boolean disallow) {
        if (getParent() != null) {
            getParent().requestDisallowInterceptTouchEvent(disallow);
        }
    }

    private void addDot(int index) {
        if (pattern.contains(index)) {
            return;
        }
        if (!pattern.isEmpty()) {
            int last = pattern.get(pattern.size() - 1);
            int middle = midpoint(last, index);
            if (middle >= 0 && !pattern.contains(middle)) {
                pattern.add(middle);
                notifyProgress();
            }
        }
        pattern.add(index);
        notifyProgress();
    }

    private void notifyProgress() {
        if (listener != null) {
            listener.onPatternProgress(patternString());
        }
    }

    private int midpoint(int first, int second) {
        int firstRow = first / COLUMNS;
        int firstColumn = first % COLUMNS;
        int secondRow = second / COLUMNS;
        int secondColumn = second % COLUMNS;
        if ((firstRow + secondRow) % 2 != 0 || (firstColumn + secondColumn) % 2 != 0) {
            return -1;
        }
        int row = (firstRow + secondRow) / 2;
        int column = (firstColumn + secondColumn) / 2;
        return row * COLUMNS + column;
    }

    private int findDot(float x, float y) {
        if (cellSize <= 0f) {
            return -1;
        }
        float hitRadius = cellSize * 0.28f;
        float bestDistance = hitRadius * hitRadius;
        int best = -1;
        for (int index = 0; index < DOT_COUNT; index += 1) {
            float dx = x - dotX(index);
            float dy = y - dotY(index);
            float distance = dx * dx + dy * dy;
            if (distance <= bestDistance) {
                bestDistance = distance;
                best = index;
            }
        }
        return best;
    }

    private String patternString() {
        StringBuilder builder = new StringBuilder(pattern.size());
        for (int index : pattern) {
            builder.append((char) ('1' + index));
        }
        return builder.toString();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (cellSize <= 0f) {
            return;
        }
        drawLine(canvas);
        float dotRadius = Math.max(dp(3.5f), cellSize * 0.085f);
        for (int index = 0; index < DOT_COUNT; index += 1) {
            float x = dotX(index);
            float y = dotY(index);
            boolean selected = pattern.contains(index);
            canvas.drawCircle(x, y, dotRadius, selected ? activeDotPaint : normalDotPaint);
            canvas.drawCircle(
                    x,
                    y,
                    dotRadius * (selected ? 1.9f : 1.55f),
                    selected ? activeRingPaint : normalRingPaint);
        }
    }

    private void drawLine(Canvas canvas) {
        if (pattern.isEmpty()) {
            return;
        }
        linePath.reset();
        int first = pattern.get(0);
        linePath.moveTo(dotX(first), dotY(first));
        for (int position = 1; position < pattern.size(); position += 1) {
            int dot = pattern.get(position);
            linePath.lineTo(dotX(dot), dotY(dot));
        }
        if (tracking) {
            linePath.lineTo(fingerX, fingerY);
        }
        canvas.drawPath(linePath, linePaint);
    }

    private float dotX(int index) {
        return offsetX + cellSize * (index % COLUMNS + 0.5f);
    }

    private float dotY(int index) {
        return offsetY + cellSize * (index / COLUMNS + 0.5f);
    }

    private int resolveColor(int attr) {
        TypedValue value = new TypedValue();
        if (getContext().getTheme().resolveAttribute(attr, value, true)) {
            return value.data;
        }
        return Color.GRAY;
    }

    private float dp(float value) {
        return TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP,
                value,
                getResources().getDisplayMetrics());
    }
}
