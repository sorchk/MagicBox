package com.magicbox.webview;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.LinkedHashMap;
import java.util.Map;

public class BackupConfigCheck {
    private static int checks;

    public static void main(String[] args) {
        Map<String, Object> prefs = new LinkedHashMap<>();
        prefs.put("server_profiles", "[{\"id\":\"a\",\"name\":\"n\",\"url\":\"https://a.test/\"}]");
        prefs.put("selected_server_id", "a");
        prefs.put("theme_mode", "dark");
        prefs.put("key_panel_opacity", 80);
        prefs.put("key_panel_handle_center_dp", 240);
        prefs.put("server_group_emojis", "{\"工作\":\"😀\"}");
        prefs.put("password_hash", "secret");
        prefs.put("fingerprint_enabled", true);
        prefs.put("unknown", "x");

        String text = BackupConfig.createBackup(prefs, 1798340000000L);
        JSONObject doc = new JSONObject(text);
        check("magicbox-backup".equals(doc.getString("format")), "format");
        check(doc.getInt("version") == 1, "version");
        check(doc.getLong("createdAt") == 1798340000000L, "createdAt");
        JSONObject savedPrefs = doc.getJSONObject("preferences");
        check(!savedPrefs.has("password_hash"), "app lock string key excluded");
        check(!savedPrefs.has("fingerprint_enabled"), "app lock bool key excluded");
        check(!savedPrefs.has("unknown"), "unknown key excluded");
        check(!savedPrefs.has("server_group_emojis"), "group emoji key excluded");

        Map<String, Object> parsed = BackupConfig.parseBackup(text);
        check(parsed.get("server_profiles").equals(prefs.get("server_profiles")), "roundtrip profiles");
        check(parsed.get("selected_server_id").equals("a"), "roundtrip selected");
        check(parsed.get("theme_mode").equals("dark"), "roundtrip theme");
        check(parsed.get("key_panel_opacity").equals(80), "roundtrip int");
        check(parsed.get("key_panel_handle_center_dp").equals(240), "roundtrip handle");
        check(BackupConfig.whitelistKeys().size() == 14, "whitelist size");
        check(!BackupConfig.whitelistKeys().contains("server_group_emojis"),
                "whitelist group emojis");
        check(BackupConfig.whitelistKeys().contains("key_panel_columns_2"), "whitelist columns 2");
        check(BackupConfig.whitelistKeys().contains("key_panel_rows_2"), "whitelist rows 2");
        check(BackupConfig.whitelistKeys().contains("key_panel_order_2"), "whitelist order 2");
        check(!BackupConfig.whitelistKeys().contains("key_panel_columns_3"), "whitelist bounded");
        check(Boolean.TRUE.equals(parsed.containsKey("key_panel_opacity")), "parsed has key");
        check(!parsed.containsKey("unknown"), "unknown key not returned");

        expectReject(null, "null text");
        expectReject("", "empty text");
        expectReject("{", "broken json");
        expectReject("{\"format\":\"other\",\"version\":1,\"preferences\":{}}", "bad format");
        expectReject("{\"format\":\"magicbox-backup\",\"version\":2,\"preferences\":{}}", "bad version");
        expectReject("{\"format\":\"magicbox-backup\",\"version\":\"1\",\"preferences\":{}}", "string version");
        expectReject("{\"format\":\"magicbox-backup\",\"version\":1.5,\"preferences\":{}}", "decimal version");
        expectReject("{\"format\":\"magicbox-backup\",\"version\":1,\"preferences\":[]}", "prefs not object");
        expectReject("{\"format\":\"magicbox-backup\",\"version\":1,\"preferences\":null}", "prefs null");
        expectReject("{\"format\":\"magicbox-backup\",\"version\":1,\"preferences\":{\"theme_mode\":3}}", "theme number");
        expectReject("{\"format\":\"magicbox-backup\",\"version\":1,\"preferences\":{\"key_panel_opacity\":\"80\"}}", "opacity string");
        expectReject("{\"format\":\"magicbox-backup\",\"version\":1,\"preferences\":{\"key_panel_opacity\":80.5}}", "opacity decimal");
        expectReject("{\"format\":\"magicbox-backup\",\"version\":1,\"preferences\":{\"key_panel_opacity\":99999999999}}", "opacity out of int");
        expectReject("{\"format\":\"magicbox-backup\",\"version\":1,\"preferences\":{\"server_profiles\":\"not json\"}}", "profiles non json");
        expectReject("{\"format\":\"magicbox-backup\",\"version\":1,\"preferences\":{\"server_profiles\":{}}}", "profiles non array");
        Map<String, Object> legacyBackup = BackupConfig.parseBackup(
                "{\"format\":\"magicbox-backup\",\"version\":1,\"preferences\":{"
                        + "\"server_group_emojis\":\"{\\\"工作\\\":\\\"😀\\\"}\","
                        + "\"theme_mode\":\"dark\"}}");
        check(!legacyBackup.containsKey("server_group_emojis"), "legacy emoji key ignored");
        check("dark".equals(legacyBackup.get("theme_mode")), "legacy backup keeps other prefs");
        Map<String, Object> invalidLegacyBackup = BackupConfig.parseBackup(
                "{\"format\":\"magicbox-backup\",\"version\":1,\"preferences\":{"
                        + "\"server_group_emojis\":\"not json\"}}");
        check(invalidLegacyBackup.isEmpty(), "legacy invalid emoji key ignored");

        Map<String, Object> emptyProfiles = new LinkedHashMap<>();
        emptyProfiles.put("server_profiles", "[]");
        String emptyText = BackupConfig.createBackup(emptyProfiles, 0L);
        check(BackupConfig.parseBackup(emptyText).get("server_profiles").equals("[]"), "empty profiles accepted");

        Map<String, Object> emptyPrefs = new LinkedHashMap<>();
        check(new JSONObject(BackupConfig.createBackup(emptyPrefs, 0L)).getJSONObject("preferences").length() == 0, "empty prefs allowed");
        expectIllegal(() -> BackupConfig.createBackup(null, 0L), "createBackup null prefs");

        Map<String, Object> wrongType = new LinkedHashMap<>();
        wrongType.put("theme_mode", 5);
        wrongType.put("key_panel_opacity", "80");
        Map<String, Object> filtered = BackupConfig.parseBackup(BackupConfig.createBackup(wrongType, 0L));
        check(filtered.isEmpty(), "wrong typed keys skipped on create");

        JSONObject oversizedDoc = new JSONObject();
        oversizedDoc.put("format", "magicbox-backup");
        oversizedDoc.put("version", 1);
        oversizedDoc.put("createdAt", 0L);
        JSONObject oversizedPrefs = new JSONObject();
        String chunk = "a".repeat(1024 * 1024);
        oversizedPrefs.put("pad", chunk);
        oversizedDoc.put("preferences", oversizedPrefs);
        expectReject(oversizedDoc.toString(), "oversized text");

        JSONArray ignored = new JSONArray();
        ignored.put("x");
        check(BackupConfig.suggestedFileName(0L).matches("^magicbox-backup-\\d{8}-\\d{6}\\.json$"), "suggested file name");

        System.out.println("BackupConfigCheck passed (" + checks + " checks)");
    }

    private static void expectReject(String text, String label) {
        expectIllegal(() -> BackupConfig.parseBackup(text), label);
    }

    private static void expectIllegal(Runnable r, String label) {
        try {
            r.run();
        } catch (IllegalArgumentException e) {
            checks++;
            return;
        }
        throw new AssertionError("expected IllegalArgumentException: " + label);
    }

    private static void check(boolean ok, String label) {
        if (!ok) {
            throw new AssertionError("check failed: " + label);
        }
        checks++;
    }
}
