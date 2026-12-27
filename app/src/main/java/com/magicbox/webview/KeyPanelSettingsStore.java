package com.magicbox.webview;

import android.content.SharedPreferences;

import java.util.ArrayList;
import java.util.List;

/**
 * Persists key panel settings in the shared {@code magicbox_shell} preferences.
 */
public final class KeyPanelSettingsStore {
    private static final String KEY_COLUMNS_PREFIX = "key_panel_columns_";
    private static final String KEY_ROWS_PREFIX = "key_panel_rows_";
    private static final String KEY_ORDER_PREFIX = "key_panel_order_";
    private static final String KEY_OPACITY = "key_panel_opacity";
    private static final String KEY_HANDLE_CENTER_DP = "key_panel_handle_center_dp";
    private static final String KEY_FULL_HANDLE_CENTER_DP =
            "key_panel_full_handle_center_dp";
    private static final String KEY_FUNCTION_KEYBOARD_ENABLED =
            "key_panel_function_keyboard_enabled";
    private static final String KEY_FULL_KEYBOARD_ENABLED =
            "key_panel_full_keyboard_enabled";

    private final SharedPreferences prefs;

    public KeyPanelSettingsStore(SharedPreferences prefs) {
        if (prefs == null) {
            throw new IllegalArgumentException("prefs must not be null");
        }
        this.prefs = prefs;
    }

    public KeyPanelSettings load() {
        int groups = KeyPanelCatalog.GROUP_COUNT;
        int[] columns = new int[groups];
        int[] rows = new int[groups];
        List<List<String>> orders = new ArrayList<>(groups);
        for (int group = 0; group < groups; group++) {
            columns[group] = prefs.getInt(
                    KEY_COLUMNS_PREFIX + group, KeyPanelSettings.defaultColumns(group));
            rows[group] = prefs.getInt(
                    KEY_ROWS_PREFIX + group, KeyPanelSettings.defaultRows(group));
            String rawOrder = prefs.getString(KEY_ORDER_PREFIX + group, null);
            orders.add(rawOrder == null ? null : KeyPanelSettings.parseOrder(rawOrder));
        }
        int opacity = prefs.getInt(KEY_OPACITY, KeyPanelSettings.DEFAULT_OPACITY);
        return KeyPanelSettings.from(columns, rows, opacity, orders);
    }

    public void setColumns(int group, int columns) {
        KeyPanelSettings settings = load().withColumns(group, columns);
        writeSettings(settings);
    }

    public void setRows(int group, int rows) {
        KeyPanelSettings settings = load().withRows(group, rows);
        writeSettings(settings);
    }

    public void setOpacity(int opacity) {
        KeyPanelSettings settings = load().withOpacity(opacity);
        writeSettings(settings);
    }

    public void setOrder(int group, List<String> ids) {
        KeyPanelSettings settings = load().withOrder(group, ids);
        writeSettings(settings);
    }

    public Integer getHandleCenterDp() {
        if (!prefs.contains(KEY_HANDLE_CENTER_DP)) {
            return null;
        }
        return prefs.getInt(KEY_HANDLE_CENTER_DP, 0);
    }

    public void setHandleCenterDp(int centerDp) {
        prefs.edit()
                .putInt(KEY_HANDLE_CENTER_DP, centerDp)
                .apply();
    }

    /** 独立全键盘使用自己的手柄位置，不覆盖旧面板的位置。 */
    public Integer getFullKeyPanelHandleCenterDp() {
        if (!prefs.contains(KEY_FULL_HANDLE_CENTER_DP)) {
            return null;
        }
        return prefs.getInt(KEY_FULL_HANDLE_CENTER_DP, 0);
    }

    public void setFullKeyPanelHandleCenterDp(int centerDp) {
        prefs.edit()
                .putInt(KEY_FULL_HANDLE_CENTER_DP, centerDp)
                .apply();
    }

    /** 功能键盘（旧按键面板）是否启用；关闭后隐藏其呼出手柄且不可打开。 */
    public boolean isFunctionKeyboardEnabled() {
        return prefs.getBoolean(KEY_FUNCTION_KEYBOARD_ENABLED, true);
    }

    public void setFunctionKeyboardEnabled(boolean enabled) {
        prefs.edit()
                .putBoolean(KEY_FUNCTION_KEYBOARD_ENABLED, enabled)
                .apply();
    }

    /** 全键盘是否启用；关闭后隐藏其呼出手柄且不可打开。 */
    public boolean isFullKeyboardEnabled() {
        return prefs.getBoolean(KEY_FULL_KEYBOARD_ENABLED, true);
    }

    public void setFullKeyboardEnabled(boolean enabled) {
        prefs.edit()
                .putBoolean(KEY_FULL_KEYBOARD_ENABLED, enabled)
                .apply();
    }

    private void writeSettings(KeyPanelSettings settings) {
        SharedPreferences.Editor editor = prefs.edit();
        for (int group = 0; group < KeyPanelCatalog.GROUP_COUNT; group++) {
            editor.putInt(KEY_COLUMNS_PREFIX + group, settings.columns(group));
            editor.putInt(KEY_ROWS_PREFIX + group, settings.rows(group));
            editor.putString(
                    KEY_ORDER_PREFIX + group,
                    KeyPanelSettings.serializeOrder(settings.order(group)));
        }
        editor.putInt(KEY_OPACITY, settings.opacity());
        editor.apply();
    }
}
