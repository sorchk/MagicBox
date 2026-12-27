package com.magicbox.webview;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Arrays;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Codec for the settings backup JSON file. Pure Java so it can be checked on the host. */
final class BackupConfig {
    static final String FORMAT = "magicbox-backup";
    static final int VERSION = 1;
    static final int MAX_BYTES = 256 * 1024;

    private static final List<String> STRING_KEYS = Arrays.asList(
            "server_profiles",
            "selected_server_id",
            "theme_mode",
            "key_panel_order_0",
            "key_panel_order_1",
            "key_panel_order_2");

    private static final List<String> INT_KEYS = Arrays.asList(
            "key_panel_columns_0",
            "key_panel_columns_1",
            "key_panel_columns_2",
            "key_panel_rows_0",
            "key_panel_rows_1",
            "key_panel_rows_2",
            "key_panel_opacity",
            "key_panel_handle_center_dp");

    private static final List<String> WHITELIST_KEYS = Arrays.asList(
            "server_profiles",
            "selected_server_id",
            "theme_mode",
            "key_panel_columns_0",
            "key_panel_columns_1",
            "key_panel_columns_2",
            "key_panel_rows_0",
            "key_panel_rows_1",
            "key_panel_rows_2",
            "key_panel_order_0",
            "key_panel_order_1",
            "key_panel_order_2",
            "key_panel_opacity",
            "key_panel_handle_center_dp");

    private BackupConfig() {
    }

    static List<String> whitelistKeys() {
        return WHITELIST_KEYS;
    }

    static String createBackup(Map<String, ?> allPrefs, long createdAt) {
        if (allPrefs == null) {
            throw new IllegalArgumentException("preferences are missing");
        }
        try {
            JSONObject preferences = new JSONObject();
            for (String key : WHITELIST_KEYS) {
                Object value = allPrefs.get(key);
                if (value == null) {
                    continue;
                }
                if (STRING_KEYS.contains(key)) {
                    if (value instanceof String) {
                        preferences.put(key, value);
                    }
                } else if (INT_KEYS.contains(key)) {
                    if (value instanceof Integer) {
                        preferences.put(key, value);
                    }
                }
            }
            JSONObject doc = new JSONObject();
            doc.put("format", FORMAT);
            doc.put("version", VERSION);
            doc.put("createdAt", createdAt);
            doc.put("preferences", preferences);
            return doc.toString();
        } catch (JSONException e) {
            throw new IllegalArgumentException("unable to create backup", e);
        }
    }

    static Map<String, Object> parseBackup(String text) {
        if (text == null) {
            throw new IllegalArgumentException("backup is empty");
        }
        if (text.getBytes(StandardCharsets.UTF_8).length > MAX_BYTES) {
            throw new IllegalArgumentException("backup is too large");
        }
        try {
            JSONObject doc = new JSONObject(text);
            Object format = doc.opt("format");
            if (!(format instanceof String) || !FORMAT.equals(format)) {
                throw new IllegalArgumentException("unsupported backup format");
            }
            Integer version = exactInt(doc.opt("version"));
            if (version == null || version != VERSION) {
                throw new IllegalArgumentException("unsupported backup version");
            }
            Object prefsValue = doc.opt("preferences");
            if (!(prefsValue instanceof JSONObject)) {
                throw new IllegalArgumentException("backup preferences must be an object");
            }
            JSONObject preferences = (JSONObject) prefsValue;
            Map<String, Object> result = new LinkedHashMap<>();
            for (String key : WHITELIST_KEYS) {
                if (!preferences.has(key)) {
                    continue;
                }
                Object value = preferences.opt(key);
                if (STRING_KEYS.contains(key)) {
                    if (!(value instanceof String)) {
                        throw new IllegalArgumentException("invalid value for " + key);
                    }
                    if ("server_profiles".equals(key)) {
                        new JSONArray((String) value);
                    }
                    result.put(key, value);
                } else {
                    Integer intValue = exactInt(value);
                    if (intValue == null) {
                        throw new IllegalArgumentException("invalid value for " + key);
                    }
                    result.put(key, intValue);
                }
            }
            return result;
        } catch (JSONException e) {
            throw new IllegalArgumentException("invalid backup json", e);
        }
    }

    static String suggestedFileName(long epochMillis) {
        SimpleDateFormat format = new SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US);
        return "magicbox-backup-" + format.format(new Date(epochMillis)) + ".json";
    }

    private static Integer exactInt(Object value) {
        if (value instanceof Integer) {
            return (Integer) value;
        }
        return null;
    }
}
