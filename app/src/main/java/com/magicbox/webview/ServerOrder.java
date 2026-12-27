package com.magicbox.webview;

import java.util.List;

final class ServerOrder {
    private ServerOrder() {
    }

    static <T> boolean move(List<T> list, int from, int to) {
        if (list == null || from == to || from < 0 || to < 0
                || from >= list.size() || to >= list.size()) {
            return false;
        }
        T item = list.remove(from);
        list.add(to, item);
        return true;
    }

    static boolean canDrag(String query, boolean allFilter, int visibleCount) {
        boolean unfiltered = query == null || query.trim().isEmpty();
        return allFilter && unfiltered && visibleCount > 1;
    }
}
