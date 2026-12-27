package com.magicbox.webview;

import android.content.SharedPreferences;
import android.util.Log;
import java.util.Objects;

/**
 * 服务级 WebView 数据隔离状态的 SharedPreferences 实现。
 * 代次必须同步落盘，默认 Profile 清理标记用异步写入即可。
 */
final class ServerWebDataStore implements ServerWebData.Store {
    static final String PREFS_NAME = "server_web_data";
    private static final String KEY_GENERATION_PREFIX = "generation:";
    private static final String KEY_DEFAULT_PROFILE_CLEARED = "default_profile_cleared";
    private static final String TAG = "ServerWebDataStore";

    private final SharedPreferences prefs;

    ServerWebDataStore(SharedPreferences prefs) {
        this.prefs = Objects.requireNonNull(prefs, "prefs");
    }

    @Override
    public long getGeneration(String serverId) {
        return prefs.getLong(KEY_GENERATION_PREFIX + serverId, 0L);
    }

    @Override
    public void putGeneration(String serverId, long generation) {
        boolean committed = prefs.edit()
                .putLong(KEY_GENERATION_PREFIX + serverId, generation)
                .commit();
        if (!committed) {
            Log.w(TAG, "保存服务代次失败: " + serverId + " -> " + generation);
        }
    }

    @Override
    public boolean isDefaultProfileCleared() {
        return prefs.getBoolean(KEY_DEFAULT_PROFILE_CLEARED, false);
    }

    @Override
    public void markDefaultProfileCleared() {
        prefs.edit().putBoolean(KEY_DEFAULT_PROFILE_CLEARED, true).apply();
    }
}
