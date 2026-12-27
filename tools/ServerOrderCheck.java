package com.magicbox.webview;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public final class ServerOrderCheck {
    public static void main(String[] args) {
        List<String> order = new ArrayList<>(Arrays.asList("a", "b", "c", "d"));
        check(ServerOrder.move(order, 0, 2) && order.equals(Arrays.asList("b", "c", "a", "d")), "move down");
        check(ServerOrder.move(order, 3, 1) && order.equals(Arrays.asList("b", "d", "c", "a")), "move up");
        check(!ServerOrder.move(order, 1, 1), "same index");
        check(!ServerOrder.move(order, -1, 0), "negative from");
        check(!ServerOrder.move(order, 0, -1), "negative to");
        check(!ServerOrder.move(order, 0, order.size()), "to out of bounds");
        check(order.equals(Arrays.asList("b", "d", "c", "a")), "failed moves leave list unchanged");
        List<String> nullList = null;
        check(!ServerOrder.move(nullList, 0, 1), "null list");
        check(ServerOrder.canDrag("", true, 2), "empty query, two rows");
        check(ServerOrder.canDrag(null, true, 2), "null query, two rows");
        check(ServerOrder.canDrag("   ", true, 2), "blank query, two rows");
        check(!ServerOrder.canDrag("", false, 2), "CRITICAL: non-ALL filter blocks drag even with empty query");
        check(!ServerOrder.canDrag(null, false, 2), "non-ALL filter blocks drag with null query");
        check(!ServerOrder.canDrag("web", true, 2), "active filter blocks drag");
        check(!ServerOrder.canDrag("web", true, 1), "active filter with one row blocks drag");
        check(!ServerOrder.canDrag("", true, 1), "single row cannot drag");
        check(!ServerOrder.canDrag("", true, 0), "empty list cannot drag");
        check(!ServerOrder.canDrag("   ", true, 0), "blank query, empty list cannot drag");
        System.out.println("ServerOrderCheck passed");
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
