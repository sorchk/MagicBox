package com.magicbox.webview;

import java.util.ArrayList;
import java.util.List;

/** 流式标签布局的行拆分计算，保持纯 Java 以便宿主校验。 */
final class FlowLayoutMetrics {
    static final class Row {
        final int start;
        final int end;
        final int width;
        final int height;

        Row(int start, int end, int width, int height) {
            this.start = start;
            this.end = end;
            this.width = width;
            this.height = height;
        }
    }

    private FlowLayoutMetrics() {
    }

    static List<Row> rows(int[] widths, int[] heights, int availableWidth, int horizontalSpacing) {
        if (widths == null || heights == null || widths.length != heights.length) {
            throw new IllegalArgumentException("widths and heights must match");
        }
        List<Row> rows = new ArrayList<>();
        int available = Math.max(0, availableWidth);
        int spacing = Math.max(0, horizontalSpacing);
        int start = 0;
        int rowWidth = 0;
        int rowHeight = 0;
        boolean hasChildren = false;
        for (int i = 0; i < widths.length; i++) {
            int width = Math.max(0, widths[i]);
            int height = Math.max(0, heights[i]);
            if (hasChildren && (long) rowWidth + spacing + width > available) {
                rows.add(new Row(start, i, rowWidth, rowHeight));
                start = i;
                rowWidth = width;
                rowHeight = height;
            } else {
                if (hasChildren) {
                    rowWidth += spacing;
                }
                rowWidth += width;
                rowHeight = Math.max(rowHeight, height);
            }
            hasChildren = true;
        }
        if (hasChildren) {
            rows.add(new Row(start, widths.length, rowWidth, rowHeight));
        }
        return rows;
    }
}
