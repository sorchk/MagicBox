package com.magicbox.webview;

import android.content.Context;
import android.util.AttributeSet;
import android.view.View;
import android.view.ViewGroup;

import java.util.ArrayList;
import java.util.List;

/** 按可用宽度自动换行的标签容器。 */
public final class FlowLayout extends ViewGroup {
    private int horizontalSpacing;
    private int verticalSpacing;

    public FlowLayout(Context context) {
        this(context, null);
    }

    public FlowLayout(Context context, AttributeSet attrs) {
        this(context, attrs, 0);
    }

    public FlowLayout(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        int spacing = Math.round(8 * getResources().getDisplayMetrics().density);
        horizontalSpacing = spacing;
        verticalSpacing = spacing;
    }

    public void setSpacing(int horizontalSpacing, int verticalSpacing) {
        int horizontal = Math.max(0, horizontalSpacing);
        int vertical = Math.max(0, verticalSpacing);
        if (horizontal == this.horizontalSpacing && vertical == this.verticalSpacing) {
            return;
        }
        this.horizontalSpacing = horizontal;
        this.verticalSpacing = vertical;
        requestLayout();
    }

    @Override
    protected LayoutParams generateDefaultLayoutParams() {
        return new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
    }

    @Override
    public LayoutParams generateLayoutParams(AttributeSet attrs) {
        return new LayoutParams(getContext(), attrs);
    }

    @Override
    protected LayoutParams generateLayoutParams(LayoutParams p) {
        return new LayoutParams(p.width, p.height);
    }

    @Override
    protected boolean checkLayoutParams(LayoutParams p) {
        return p instanceof LayoutParams;
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int widthMode = MeasureSpec.getMode(widthMeasureSpec);
        int widthSize = MeasureSpec.getSize(widthMeasureSpec);
        int availableWidth = widthMode == MeasureSpec.UNSPECIFIED
                ? Integer.MAX_VALUE
                : Math.max(0, widthSize - getPaddingLeft() - getPaddingRight());

        List<View> visible = collectVisibleChildren(true, widthMeasureSpec, heightMeasureSpec);
        int count = visible.size();
        int[] widths = new int[count];
        int[] heights = new int[count];
        for (int i = 0; i < count; i++) {
            View child = visible.get(i);
            widths[i] = child.getMeasuredWidth();
            heights[i] = child.getMeasuredHeight();
        }
        List<FlowLayoutMetrics.Row> rows = FlowLayoutMetrics.rows(
                widths, heights, availableWidth, horizontalSpacing);
        int maxRowWidth = 0;
        int totalHeight = 0;
        for (FlowLayoutMetrics.Row row : rows) {
            maxRowWidth = Math.max(maxRowWidth, row.width);
            totalHeight += row.height;
        }
        if (rows.size() > 1) {
            totalHeight += verticalSpacing * (rows.size() - 1);
        }
        setMeasuredDimension(
                resolveSizeAndState(maxRowWidth + getPaddingLeft() + getPaddingRight(),
                        widthMeasureSpec, 0),
                resolveSizeAndState(totalHeight + getPaddingTop() + getPaddingBottom(),
                        heightMeasureSpec, 0));
    }

    @Override
    protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
        int availableWidth = Math.max(0,
                right - left - getPaddingLeft() - getPaddingRight());
        List<View> visible = collectVisibleChildren(false, 0, 0);
        int count = visible.size();
        int[] widths = new int[count];
        int[] heights = new int[count];
        for (int i = 0; i < count; i++) {
            View child = visible.get(i);
            widths[i] = child.getMeasuredWidth();
            heights[i] = child.getMeasuredHeight();
        }
        List<FlowLayoutMetrics.Row> rows = FlowLayoutMetrics.rows(
                widths, heights, availableWidth, horizontalSpacing);
        int y = getPaddingTop();
        for (FlowLayoutMetrics.Row row : rows) {
            int x = getPaddingLeft();
            for (int i = row.start; i < row.end && i < count; i++) {
                View child = visible.get(i);
                child.layout(x, y, x + child.getMeasuredWidth(),
                        y + child.getMeasuredHeight());
                x += child.getMeasuredWidth() + horizontalSpacing;
            }
            y += row.height + verticalSpacing;
        }
    }

    private List<View> collectVisibleChildren(boolean measure, int widthMeasureSpec,
                                               int heightMeasureSpec) {
        List<View> visible = new ArrayList<>();
        for (int i = 0; i < getChildCount(); i++) {
            View child = getChildAt(i);
            if (child.getVisibility() == GONE) {
                continue;
            }
            if (measure) {
                measureChild(child, widthMeasureSpec, heightMeasureSpec);
            }
            visible.add(child);
        }
        return visible;
    }
}
