package com.magicbox.webview;

public final class KeyPanelHandlePositionCheck {
    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }

    private static void checkCenter(
            Integer saved, int top, int bottom, int handleHeight, int margin,
            int expected, String message) {
        int actual = KeyPanelHandlePosition.effectiveCenter(
                saved, top, bottom, handleHeight, margin);
        check(actual == expected, message + ": expected " + expected + " but was " + actual);
    }

    private static void checkPanelTop(
            int center, int panelHeight, int top, int bottom, int margin,
            int expected, String message) {
        int actual = KeyPanelHandlePosition.panelTop(
                center, panelHeight, top, bottom, margin);
        check(actual == expected, message + ": expected " + expected + " but was " + actual);
    }

    public static void main(String[] args) {
        // Base web area: top=100, bottom=1100, handleHeight=100, margin=20.
        // minCenter = 100 + 20 + 50 = 170
        // maxCenter = 1100 - 20 - 50 = 1030
        // midpoint = (170 + 1030) / 2 = 600
        final int top = 100;
        final int bottom = 1100;
        final int handleHeight = 100;
        final int margin = 20;

        // Null saved offset uses the usable midpoint.
        checkCenter(null, top, bottom, handleHeight, margin,
                600, "null saved offset returns usable midpoint");

        // Saved offsets inside the usable range keep their absolute center (top + offset).
        checkCenter(500, top, bottom, handleHeight, margin,
                600, "in-range saved offset returns top + offset");
        checkCenter(300, top, bottom, handleHeight, margin,
                400, "lower in-range saved offset returns top + offset");
        checkCenter(70, top, bottom, handleHeight, margin,
                170, "offset at minimum center stays unchanged");
        checkCenter(930, top, bottom, handleHeight, margin,
                1030, "offset at maximum center stays unchanged");

        // Saved offsets below/above the range clamp to min/max center.
        checkCenter(-100, top, bottom, handleHeight, margin,
                170, "negative offset clamps to minimum center");
        checkCenter(0, top, bottom, handleHeight, margin,
                170, "offset at webArea top clamps to minimum center");
        checkCenter(2000, top, bottom, handleHeight, margin,
                1030, "large offset clamps to maximum center");
        checkCenter(930 + 1, top, bottom, handleHeight, margin,
                1030, "offset just above maximum clamps to maximum center");

        // Midpoint under the same top/bottom/margin/handleHeight for various shapes.
        checkCenter(null, 0, 1000, 100, 20, 500, "midpoint with top 0");
        checkCenter(null, 100, 1100, 100, 20, 600, "midpoint with top 100");
        checkCenter(null, 100, 1001, 101, 21, 550, "midpoint with odd sizes");
        checkCenter(null, 50, 950, 120, 16, 500, "midpoint with taller handle");
        checkCenter(null, 0, 1000, 56, 54, 500, "midpoint with handle 56 and margin 54");
        // Null and an in-range saved offset that resolves to the same point agree.
        checkCenter(null, top, bottom, handleHeight, margin,
                KeyPanelHandlePosition.effectiveCenter(
                        500, top, bottom, handleHeight, margin),
                "null midpoint matches the in-range offset at the midpoint");

        // No usable height falls back to (webAreaTop + webAreaBottom) / 2.
        // minCenter = 0 + 20 + 50 = 70, maxCenter = 100 - 20 - 50 = 30 -> no room.
        checkCenter(null, 0, 100, 100, 20, 50, "no usable height fallback midpoint");
        checkCenter(40, 0, 100, 100, 20, 50, "no usable height fallback ignores saved offset");
        checkCenter(-999, 0, 100, 100, 20, 50, "no usable height fallback clamps nothing");
        // Exactly zero usable height (minCenter == maxCenter) stays at that single center.
        // minCenter = 0 + 20 + 50 = 70, maxCenter = 140 - 20 - 50 = 70.
        checkCenter(null, 0, 140, 100, 20, 70, "zero usable height returns single center");
        checkCenter(0, 0, 140, 100, 20, 70, "zero usable height clamps low offset");
        checkCenter(500, 0, 140, 100, 20, 70, "zero usable height clamps high offset");

        // Value semantics: the passed Integer/ints are not modified and calls are repeatable.
        Integer saved = Integer.valueOf(500);
        int savedValueBefore = saved.intValue();
        int first = KeyPanelHandlePosition.effectiveCenter(
                saved, top, bottom, handleHeight, margin);
        int second = KeyPanelHandlePosition.effectiveCenter(
                saved, top, bottom, handleHeight, margin);
        check(first == 600 && second == 600, "effectiveCenter calls are repeatable");
        check(saved.intValue() == savedValueBefore, "saved Integer is not modified");
        check(saved.equals(Integer.valueOf(500)), "saved Integer keeps its value");

        // panelTop: top=100, bottom=1100, margin=20, panelHeight=300.
        // minTop = 120, maxTop = 1100 - 20 - 300 = 780.
        final int panelHeight = 300;
        checkPanelTop(600, panelHeight, top, bottom, margin,
                450, "normal centered panel top");
        checkPanelTop(700, panelHeight, top, bottom, margin,
                550, "panel top follows center below midpoint");
        checkPanelTop(500, panelHeight, top, bottom, margin,
                350, "panel top follows center above midpoint");
        checkPanelTop(270, panelHeight, top, bottom, margin,
                120, "center near top clamps panel to top+margin");
        checkPanelTop(100, panelHeight, top, bottom, margin,
                120, "center above top clamps panel to top+margin");
        checkPanelTop(0, panelHeight, top, bottom, margin,
                120, "center at zero clamps panel to top+margin");
        checkPanelTop(930, panelHeight, top, bottom, margin,
                780, "center near bottom clamps panel to bottom-margin-height");
        checkPanelTop(1100, panelHeight, top, bottom, margin,
                780, "center at bottom clamps panel to bottom-margin-height");
        checkPanelTop(600, panelHeight, top, bottom, margin,
                KeyPanelHandlePosition.panelTop(600, panelHeight, top, bottom, margin),
                "panelTop calls are repeatable");

        // Panel too tall for the available space returns top + margin.
        // panelHeight=1000 -> maxTop = 1100 - 20 - 1000 = 80 < minTop=120.
        checkPanelTop(600, 1000, top, bottom, margin,
                120, "panel taller than web area returns top+margin");
        // One pixel too tall: panelHeight=961 -> maxTop = 119 < 120.
        checkPanelTop(600, 961, top, bottom, margin,
                120, "panel one pixel too tall returns top+margin");
        checkPanelTop(0, 1000, top, bottom, margin,
                120, "too-tall panel ignores low center");
        checkPanelTop(1100, 1000, top, bottom, margin,
                120, "too-tall panel ignores high center");

        // Panel exactly fits: panelHeight=960 -> maxTop = minTop = 120.
        checkPanelTop(600, 960, top, bottom, margin,
                120, "panel exactly fitting uses the single valid top");
        checkPanelTop(1000, 960, top, bottom, margin,
                120, "exactly fitting panel ignores high center");
        checkPanelTop(0, 960, top, bottom, margin,
                120, "exactly fitting panel ignores low center");

        System.out.println("KeyPanelHandlePositionCheck passed");
    }
}
