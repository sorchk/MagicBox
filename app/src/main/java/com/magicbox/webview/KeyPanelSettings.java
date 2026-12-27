package com.magicbox.webview;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public final class KeyPanelSettings {
    public static final int MIN_COLUMNS = 4;
    public static final int MAX_COLUMNS = 10;
    public static final int MIN_ROWS = 1;
    public static final int MAX_ROWS = 4;
    public static final int MIN_OPACITY = 0;
    public static final int MAX_OPACITY = 100;
    public static final int DEFAULT_OPACITY = 0;

    // Per-group defaults: function 8x2, symbols 10x4, F1-F12 6x2.
    private static final int[] DEFAULT_COLUMNS = {8, 10, 6};
    private static final int[] DEFAULT_ROWS = {2, 4, 2};

    private static final List<List<String>> DEFAULT_ORDERS = buildDefaultOrders();

    private final int[] columns;
    private final int[] rows;
    private final int opacity;
    private final List<List<String>> orders;

    private KeyPanelSettings(
            int[] columns, int[] rows, int opacity, List<List<String>> orders) {
        this.columns = columns.clone();
        this.rows = rows.clone();
        this.opacity = opacity;
        List<List<String>> copiedOrders = new ArrayList<>(orders.size());
        for (List<String> order : orders) {
            copiedOrders.add(Collections.unmodifiableList(new ArrayList<>(order)));
        }
        this.orders = Collections.unmodifiableList(copiedOrders);
    }

    public static KeyPanelSettings defaults() {
        int[] columns = DEFAULT_COLUMNS.clone();
        int[] rows = DEFAULT_ROWS.clone();
        return new KeyPanelSettings(columns, rows, DEFAULT_OPACITY, DEFAULT_ORDERS);
    }

    public static int defaultColumns(int group) {
        checkGroup(group);
        return DEFAULT_COLUMNS[group];
    }

    public static int defaultRows(int group) {
        checkGroup(group);
        return DEFAULT_ROWS[group];
    }

    public static KeyPanelSettings from(
            int[] columns, int[] rows, int opacity, List<List<String>> orders) {
        if (columns == null) {
            throw new IllegalArgumentException("columns must not be null");
        }
        if (rows == null) {
            throw new IllegalArgumentException("rows must not be null");
        }
        if (orders == null) {
            throw new IllegalArgumentException("orders must not be null");
        }
        int[] normalizedColumns = new int[KeyPanelCatalog.GROUP_COUNT];
        int[] normalizedRows = new int[KeyPanelCatalog.GROUP_COUNT];
        for (int group = 0; group < KeyPanelCatalog.GROUP_COUNT; group++) {
            normalizedColumns[group] = clampColumns(
                    group < columns.length ? columns[group] : DEFAULT_COLUMNS[group]);
            normalizedRows[group] = clampRows(
                    group < rows.length ? rows[group] : DEFAULT_ROWS[group]);
        }
        List<List<String>> normalizedOrders = new ArrayList<>(KeyPanelCatalog.GROUP_COUNT);
        for (int group = 0; group < KeyPanelCatalog.GROUP_COUNT; group++) {
            List<String> order = group < orders.size() ? orders.get(group) : null;
            normalizedOrders.add(normalizeOrder(
                    group, order == null ? DEFAULT_ORDERS.get(group) : order));
        }
        return new KeyPanelSettings(
                normalizedColumns, normalizedRows, clampOpacity(opacity), normalizedOrders);
    }

    public int columns(int group) {
        checkGroup(group);
        return columns[group];
    }

    public int rows(int group) {
        checkGroup(group);
        return rows[group];
    }

    public int opacity() {
        return opacity;
    }

    public List<String> order(int group) {
        checkGroup(group);
        return orders.get(group);
    }

    public KeyPanelSettings withColumns(int group, int columns) {
        checkGroup(group);
        int[] newColumns = this.columns.clone();
        newColumns[group] = clampColumns(columns);
        return new KeyPanelSettings(newColumns, rows, opacity, orders);
    }

    public KeyPanelSettings withRows(int group, int rows) {
        checkGroup(group);
        int[] newRows = this.rows.clone();
        newRows[group] = clampRows(rows);
        return new KeyPanelSettings(columns, newRows, opacity, orders);
    }

    public KeyPanelSettings withOpacity(int opacity) {
        return new KeyPanelSettings(columns, rows, clampOpacity(opacity), orders);
    }

    public KeyPanelSettings withOrder(int group, List<String> ids) {
        checkGroup(group);
        List<List<String>> newOrders = new ArrayList<>(orders);
        newOrders.set(group, normalizeOrder(group, ids));
        return new KeyPanelSettings(columns, rows, opacity, newOrders);
    }

    public static int clampColumns(int value) {
        return Math.max(MIN_COLUMNS, Math.min(MAX_COLUMNS, value));
    }

    public static int clampRows(int value) {
        return Math.max(MIN_ROWS, Math.min(MAX_ROWS, value));
    }

    public static int clampOpacity(int value) {
        return Math.max(MIN_OPACITY, Math.min(MAX_OPACITY, value));
    }

    public static List<String> normalizeOrder(int group, List<String> ids) {
        List<KeyPanelCatalog.Key> groupKeys = KeyPanelCatalog.groupKeys(group);
        if (ids == null) {
            throw new IllegalArgumentException("order ids must not be null");
        }
        Set<String> knownIds = new HashSet<>();
        for (KeyPanelCatalog.Key key : groupKeys) {
            knownIds.add(key.id);
        }
        List<String> normalized = new ArrayList<>(groupKeys.size());
        Set<String> seen = new HashSet<>();
        for (String id : ids) {
            if (id != null && knownIds.contains(id) && seen.add(id)) {
                normalized.add(id);
            }
        }
        for (KeyPanelCatalog.Key key : groupKeys) {
            if (seen.add(key.id)) {
                normalized.add(key.id);
            }
        }
        return Collections.unmodifiableList(normalized);
    }

    public static String serializeOrder(List<String> ids) {
        if (ids == null) {
            throw new IllegalArgumentException("order ids must not be null");
        }
        StringBuilder builder = new StringBuilder();
        for (int i = 0; i < ids.size(); i++) {
            String id = ids.get(i);
            if (id == null) {
                throw new IllegalArgumentException("order id must not be null");
            }
            if (i > 0) {
                builder.append('\n');
            }
            builder.append(id);
        }
        return builder.toString();
    }

    public static List<String> parseOrder(String raw) {
        if (raw == null) {
            throw new IllegalArgumentException("raw order must not be null");
        }
        if (raw.isEmpty()) {
            return Collections.emptyList();
        }
        List<String> ids = new ArrayList<>();
        String[] parts = raw.split("\n", -1);
        for (String part : parts) {
            if (!part.isEmpty()) {
                ids.add(part);
            }
        }
        return Collections.unmodifiableList(ids);
    }

    private static List<List<String>> buildDefaultOrders() {
        List<List<String>> orders = new ArrayList<>(KeyPanelCatalog.GROUP_COUNT);
        orders.add(Collections.unmodifiableList(Arrays.asList(
                "ctrl", "alt", "left", "up", "down", "right", "tab", "esc",
                "shift", "cmd", "home", "pgup", "pgdn", "end", "insert", "del",
                "enter", "cm", "backspace", "space")));
        orders.add(Collections.unmodifiableList(Arrays.asList(
                "sym_/", "sym_:", "sym_.", "sym_,", "sym_;", "sym_|", "sym__",
                "sym_\"", "sym_'", "sym_`", "sym_~", "sym_!", "sym_@", "sym_#",
                "sym_$", "sym_%", "sym_^", "sym_&", "sym_*", "sym_?", "sym_(",
                "sym_)", "sym_[", "sym_]", "sym_{", "sym_}", "sym_<", "sym_>",
                "sym_+", "sym_-", "sym_=", "sym_\\")));
        List<String> fkeys = new ArrayList<>();
        for (KeyPanelCatalog.Key key : KeyPanelCatalog.groupKeys(KeyPanelCatalog.GROUP_FUNCTION_KEYS)) {
            fkeys.add(key.id);
        }
        orders.add(Collections.unmodifiableList(fkeys));
        return Collections.unmodifiableList(orders);
    }

    private static void checkGroup(int group) {
        if (group < 0 || group >= KeyPanelCatalog.GROUP_COUNT) {
            throw new IllegalArgumentException("unknown key group: " + group);
        }
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) {
            return true;
        }
        if (!(other instanceof KeyPanelSettings)) {
            return false;
        }
        KeyPanelSettings that = (KeyPanelSettings) other;
        return opacity == that.opacity
                && Arrays.equals(columns, that.columns)
                && Arrays.equals(rows, that.rows)
                && orders.equals(that.orders);
    }

    @Override
    public int hashCode() {
        int result = Arrays.hashCode(columns);
        result = 31 * result + Arrays.hashCode(rows);
        result = 31 * result + opacity;
        result = 31 * result + orders.hashCode();
        return result;
    }
}
