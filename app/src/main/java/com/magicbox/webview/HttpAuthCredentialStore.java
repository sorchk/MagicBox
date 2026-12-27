package com.magicbox.webview;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.Locale;

import org.json.JSONException;
import org.json.JSONObject;

/** HTTP Basic 认证凭据的纯 Java JSON 读写逻辑，实际存储由调用方写入 SharedPreferences。 */
final class HttpAuthCredentialStore {
    static final String PREFS_KEY = "http_auth_credentials";

    private HttpAuthCredentialStore() {
    }

    static final class Credentials {
        final String username;
        final String password;

        Credentials(String username, String password) {
            this.username = username;
            this.password = password;
        }
    }

    /** 将地址归一化为 scheme://host[:port]，默认端口省略；无法解析时返回空串。 */
    static String originOf(String url) {
        if (url == null) {
            return "";
        }
        try {
            URI uri = new URI(url.trim());
            String scheme = uri.getScheme();
            String host = uri.getHost();
            if (scheme == null || host == null || host.isEmpty()) {
                return "";
            }
            scheme = scheme.toLowerCase(Locale.ROOT);
            if (!"http".equals(scheme) && !"https".equals(scheme)) {
                return "";
            }
            host = host.toLowerCase(Locale.ROOT);
            int port = uri.getPort();
            int defaultPort = "http".equals(scheme) ? 80 : 443;
            if (port == -1 || port == defaultPort) {
                return scheme + "://" + host;
            }
            return scheme + "://" + host + ":" + port;
        } catch (URISyntaxException | RuntimeException error) {
            return "";
        }
    }

    static String keyOf(String origin, String realm) {
        return (origin == null ? "" : origin) + "\u0000" + (realm == null ? "" : realm);
    }

    static Credentials get(String json, String origin, String realm) {
        if (json == null || origin == null || origin.isEmpty()) {
            return null;
        }
        try {
            JSONObject root = new JSONObject(json);
            JSONObject realms = root.optJSONObject(origin);
            if (realms == null) {
                return null;
            }
            JSONObject entry = realms.optJSONObject(realm == null ? "" : realm);
            if (entry == null) {
                return null;
            }
            Object username = entry.opt("username");
            Object password = entry.opt("password");
            if (!(username instanceof String) || !(password instanceof String)) {
                return null;
            }
            return new Credentials((String) username, (String) password);
        } catch (Exception error) {
            return null;
        }
    }

    static String put(
            String json, String origin, String realm, String username, String password) {
        if (origin == null || origin.isEmpty()) {
            return json == null ? "" : json;
        }
        JSONObject root = parseRoot(json);
        try {
            JSONObject realms = root.optJSONObject(origin);
            if (realms == null) {
                realms = new JSONObject();
                root.put(origin, realms);
            }
            JSONObject entry = new JSONObject();
            entry.put("username", username == null ? "" : username);
            entry.put("password", password == null ? "" : password);
            realms.put(realm == null ? "" : realm, entry);
        } catch (JSONException ignored) {
            // JSONObject 只会在非法键或非有限数值时抛出，这里不会发生。
        }
        return root.toString();
    }

    static String remove(String json, String origin, String realm) {
        if (json == null || json.isEmpty() || origin == null || origin.isEmpty()) {
            return json == null ? "" : json;
        }
        JSONObject root = parseRoot(json);
        JSONObject realms = root.optJSONObject(origin);
        if (realms != null) {
            realms.remove(realm == null ? "" : realm);
        }
        return root.toString();
    }

    private static JSONObject parseRoot(String json) {
        if (json != null && !json.isEmpty()) {
            try {
                return new JSONObject(json);
            } catch (JSONException ignored) {
                // 损坏的数据按空凭据表处理。
            }
        }
        return new JSONObject();
    }
}
