package com.magicbox.webview;

public final class KeyPanelHandlePosition {
    private KeyPanelHandlePosition() {
    }

    public static int effectiveCenter(
            Integer savedCenterOffsetPx, int webAreaTopPx, int webAreaBottomPx,
            int handleHeightPx, int marginPx) {
        int halfHandle = handleHeightPx / 2;
        int minCenter = webAreaTopPx + marginPx + halfHandle;
        int maxCenter = webAreaBottomPx - marginPx - halfHandle;
        if (maxCenter < minCenter) {
            return (webAreaTopPx + webAreaBottomPx) / 2;
        }
        if (savedCenterOffsetPx == null) {
            return (minCenter + maxCenter) / 2;
        }
        int rawCenter = webAreaTopPx + savedCenterOffsetPx;
        return Math.max(minCenter, Math.min(maxCenter, rawCenter));
    }

    public static int panelTop(
            int effectiveCenterPx, int panelHeightPx,
            int webAreaTopPx, int webAreaBottomPx, int marginPx) {
        int minTop = webAreaTopPx + marginPx;
        int maxTop = webAreaBottomPx - marginPx - panelHeightPx;
        if (maxTop < minTop) {
            return minTop;
        }
        int desired = effectiveCenterPx - panelHeightPx / 2;
        return Math.max(minTop, Math.min(maxTop, desired));
    }
}
