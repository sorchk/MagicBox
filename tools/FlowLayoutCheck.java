package com.magicbox.webview;

import java.util.List;

public final class FlowLayoutCheck {
    public static void main(String[] args) {
        List<FlowLayoutMetrics.Row> rows = FlowLayoutMetrics.rows(
                new int[] {40, 40, 40}, new int[] {20, 30, 25}, 100, 10);
        check(rows.size() == 2, "three tags wrap to two rows");
        check(rows.get(0).start == 0 && rows.get(0).end == 2
                && rows.get(0).width == 90 && rows.get(0).height == 30, "first row metrics");
        check(rows.get(1).start == 2 && rows.get(1).end == 3
                && rows.get(1).width == 40 && rows.get(1).height == 25, "second row metrics");

        List<FlowLayoutMetrics.Row> fullRow = FlowLayoutMetrics.rows(
                new int[] {100, 5}, new int[] {10, 20}, 100, 10);
        check(fullRow.size() == 2 && fullRow.get(0).width == 100
                && fullRow.get(1).width == 5, "full row forces wrap");

        List<FlowLayoutMetrics.Row> single = FlowLayoutMetrics.rows(
                new int[] {30}, new int[] {20}, 100, 8);
        check(single.size() == 1 && single.get(0).start == 0
                && single.get(0).end == 1 && single.get(0).width == 30, "single tag");

        check(FlowLayoutMetrics.rows(new int[0], new int[0], 100, 8).isEmpty(),
                "empty children produce no rows");

        List<FlowLayoutMetrics.Row> oversize = FlowLayoutMetrics.rows(
                new int[] {60, 10}, new int[] {15, 12}, 50, 5);
        check(oversize.size() == 2 && oversize.get(0).width == 60
                && oversize.get(1).width == 10, "oversize tag stays alone");

        List<FlowLayoutMetrics.Row> zeroSpacing = FlowLayoutMetrics.rows(
                new int[] {30, 20, 50}, new int[] {10, 10, 10}, 50, 0);
        check(zeroSpacing.size() == 2 && zeroSpacing.get(0).width == 50,
                "zero spacing wraps exactly at available width");

        List<FlowLayoutMetrics.Row> clamped = FlowLayoutMetrics.rows(
                new int[] {1, 2}, new int[] {5, 6}, -5, 0);
        check(clamped.size() == 2, "negative width clamps to zero");

        System.out.println("FlowLayoutCheck passed");
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
