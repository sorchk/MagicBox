package com.magicbox.webview;

/** 快速切换面板列表的可见行数与高度计算。 */
final class ServerSwitcherLayout {
    static final int COLUMNS = 2;
    static final int MAX_ROWS = 5;

    private ServerSwitcherLayout() {
    }

    static int visibleRows(int itemCount, int columns, int maxRows) {
        if (itemCount <= 0 || columns <= 0 || maxRows <= 0) {
            return 0;
        }
        int rows = (itemCount + columns - 1) / columns;
        return Math.min(rows, maxRows);
    }

    static int preferredListHeight(int itemCount, int columns, int maxRows, int rowHeight) {
        if (rowHeight <= 0) {
            return 0;
        }
        return visibleRows(itemCount, columns, maxRows) * rowHeight;
    }

    static int fitListHeight(int preferredHeight, int availableHeight) {
        if (preferredHeight <= 0 || availableHeight <= 0) {
            return 0;
        }
        return Math.min(preferredHeight, availableHeight);
    }
}
