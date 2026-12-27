package com.magicbox.webview;

import java.util.ArrayList;
import java.util.List;

import org.json.JSONException;
import org.json.JSONObject;

final class ServerProfile {
    final String id;
    String name;
    String url;
    boolean keepSession;
    boolean trustSelfSigned;
    long keepSessionTimeoutMinutes;
    int pageScrollMode;
    boolean favorite;
    final List<String> groups = new ArrayList<>();
    long lastOpenedAt;
    int openCount;

    ServerProfile(
            String id,
            String name,
            String url,
            boolean keepSession,
            long keepSessionTimeoutMinutes,
            int pageScrollMode) {
        this.id = id;
        this.name = name;
        this.url = url;
        this.keepSession = keepSession;
        this.keepSessionTimeoutMinutes = keepSessionTimeoutMinutes;
        this.pageScrollMode = pageScrollMode;
    }

    /** 读取自签名证书信任开关；缺失或坏数据按关闭处理。 */
    static boolean readTrustSelfSigned(JSONObject item) {
        return item != null && item.optBoolean("trustSelfSigned", false);
    }

    /** 总是写入自签名证书信任开关，便于随 server_profiles 一起备份。 */
    static void writeTrustSelfSigned(JSONObject item, boolean trustSelfSigned)
            throws JSONException {
        item.put("trustSelfSigned", trustSelfSigned);
    }
}
