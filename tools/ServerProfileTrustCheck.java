package com.magicbox.webview;

import org.json.JSONObject;

/** ServerProfile 自签名证书信任字段与备份白名单的纯 Java 校验。 */
public final class ServerProfileTrustCheck {
    private ServerProfileTrustCheck() {
    }

    private static void check(boolean condition, String label) {
        if (!condition) {
            throw new AssertionError(label);
        }
    }

    public static void main(String[] args) throws Exception {
        check(!ServerProfile.readTrustSelfSigned(new JSONObject()),
                "missing field defaults to false");
        check(ServerProfile.readTrustSelfSigned(
                new JSONObject("{\"trustSelfSigned\":true}")), "read true");
        check(!ServerProfile.readTrustSelfSigned(null), "null object defaults to false");

        JSONObject item = new JSONObject();
        ServerProfile.writeTrustSelfSigned(item, false);
        check(item.has("trustSelfSigned"), "write false always writes field");
        check(!item.getBoolean("trustSelfSigned"), "write false value");
        ServerProfile.writeTrustSelfSigned(item, true);
        check(ServerProfile.readTrustSelfSigned(item), "write true round trip");

        ServerProfile profile = new ServerProfile(
                "id", "name", "https://example.com", false, 30, 0);
        check(!profile.trustSelfSigned, "new profile defaults to false");

        check(BackupConfig.whitelistKeys().contains("server_profiles"),
                "profiles are in backup whitelist");
        check(!BackupConfig.whitelistKeys().contains(HttpAuthCredentialStore.PREFS_KEY),
                "http auth credentials are excluded from backup");

        System.out.println("ServerProfileTrustCheck passed");
    }
}
