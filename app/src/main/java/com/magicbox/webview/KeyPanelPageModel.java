package com.magicbox.webview;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public final class KeyPanelPageModel {
    public static final class GroupPages {
        public final List<List<KeyPanelCatalog.Key>> pages;
        public final int pageCapacity;
        public final int visibleRows;

        private GroupPages(
                List<List<KeyPanelCatalog.Key>> pages, int pageCapacity, int visibleRows) {
            this.pages = pages;
            this.pageCapacity = pageCapacity;
            this.visibleRows = visibleRows;
        }
    }

    private KeyPanelPageModel() {
    }

    public static GroupPages compute(
            List<KeyPanelCatalog.Key> orderedKeys, int columns, int maxRows, int availableRows) {
        if (orderedKeys == null) {
            throw new IllegalArgumentException("orderedKeys must not be null");
        }
        if (columns <= 0) {
            throw new IllegalArgumentException("columns must be positive: " + columns);
        }
        int capacityRows = Math.max(1, Math.min(maxRows, availableRows));
        int pageCapacity = columns * capacityRows;
        List<List<KeyPanelCatalog.Key>> pages = new ArrayList<>();
        int total = orderedKeys.size();
        for (int start = 0; start < total; start += pageCapacity) {
            int end = Math.min(total, start + pageCapacity);
            pages.add(Collections.unmodifiableList(
                    new ArrayList<>(orderedKeys.subList(start, end))));
        }
        int contentRows = total == 0 ? 0 : (total + columns - 1) / columns;
        int visibleRows = Math.min(capacityRows, contentRows);
        return new GroupPages(
                Collections.unmodifiableList(pages), pageCapacity, visibleRows);
    }

    public static int clampPage(int page, int pageCount) {
        if (pageCount <= 0) {
            return 0;
        }
        if (page < 0) {
            return 0;
        }
        return Math.min(page, pageCount - 1);
    }
}
