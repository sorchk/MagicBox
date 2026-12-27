package com.magicbox.webview;

public final class ServerSwitcherLayoutCheck {
    public static void main(String[] args) {
        check(ServerSwitcherLayout.visibleRows(0, 2, 5) == 0, "empty list");
        check(ServerSwitcherLayout.visibleRows(1, 2, 5) == 1, "one item one row");
        check(ServerSwitcherLayout.visibleRows(2, 2, 5) == 1, "two items one row");
        check(ServerSwitcherLayout.visibleRows(3, 2, 5) == 2, "three items two rows");
        check(ServerSwitcherLayout.visibleRows(10, 2, 5) == 5, "ten items five rows");
        check(ServerSwitcherLayout.visibleRows(11, 2, 5) == 5, "eleven items capped five rows");
        check(ServerSwitcherLayout.visibleRows(50, 2, 5) == 5, "fifty items capped five rows");
        check(ServerSwitcherLayout.visibleRows(10, 0, 5) == 0, "zero columns");
        check(ServerSwitcherLayout.preferredListHeight(0, 2, 5, 70) == 0, "empty height");
        check(ServerSwitcherLayout.preferredListHeight(3, 2, 5, 70) == 140, "two rows height");
        check(ServerSwitcherLayout.preferredListHeight(12, 2, 5, 70) == 350, "five rows height");
        check(ServerSwitcherLayout.preferredListHeight(10, 2, 5, 0) == 0, "zero row height");
        check(ServerSwitcherLayout.fitListHeight(350, 200) == 200, "clamped to available");
        check(ServerSwitcherLayout.fitListHeight(350, 500) == 350, "keeps preferred");
        check(ServerSwitcherLayout.fitListHeight(350, 0) == 0, "no available space");
        check(ServerSwitcherLayout.fitListHeight(350, -20) == 0, "negative available");
        check(ServerSwitcherLayout.fitListHeight(0, 500) == 0, "no preferred height");
        System.out.println("ServerSwitcherLayoutCheck passed");
    }

    private static void check(boolean condition, String label) {
        if (!condition) {
            throw new AssertionError("FAILED: " + label);
        }
    }
}
