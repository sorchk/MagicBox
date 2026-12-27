package com.magicbox.webview;

final class ServerProfile {
    final String id;
    String name;
    String url;
    boolean keepSession;
    long keepSessionTimeoutMinutes;
    int pageScrollMode;
    boolean favorite;
    String group = "";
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
}
