package com.magicbox.webview;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Objects;

/**
 * 服务级 WebView 数据隔离的纯 Java 逻辑：名称生成、代次管理和孤儿名单过滤。
 * 不依赖 Android API，便于用 tools/ServerWebDataCheck.java 做自动检查。
 */
final class ServerWebData {
    private static final String PROFILE_PREFIX = "mb-";
    private static final int HASH_BYTES = 16;

    interface Store {
        long getGeneration(String serverId);

        void putGeneration(String serverId, long generation);

        boolean isDefaultProfileCleared();

        void markDefaultProfileCleared();
    }

    private final Store store;

    ServerWebData(Store store) {
        this.store = Objects.requireNonNull(store, "store");
    }

    /**
     * 返回服务 ID 的 Profile 基名：mb- + SHA-256 前 16 字节的小写十六进制，总长 35。
     */
    static String profileBaseName(String serverId) {
        String id = serverId == null ? "" : serverId;
        byte[] digest;
        try {
            digest = MessageDigest.getInstance("SHA-256")
                    .digest(id.getBytes(StandardCharsets.UTF_8));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 不可用", e);
        }
        StringBuilder builder = new StringBuilder(PROFILE_PREFIX.length() + HASH_BYTES * 2);
        builder.append(PROFILE_PREFIX);
        for (int i = 0; i < HASH_BYTES; i++) {
            builder.append(String.format("%02x", digest[i] & 0xff));
        }
        return builder.toString();
    }

    /**
     * 返回指定代次对应的完整 Profile 名：基名 + -g + 十进制代次。
     */
    static String profileName(String serverId, long generation) {
        if (generation < 0) {
            throw new IllegalArgumentException("代次不能为负: " + generation);
        }
        return profileBaseName(serverId) + "-g" + generation;
    }

    /**
     * 从输入中筛出以 mb- 开头且不在当前活跃集合里的 Profile 名，保持输入顺序。
     */
    static List<String> orphanProfileNames(
            List<String> allProfileNames, Collection<String> activeProfileNames) {
        List<String> orphans = new ArrayList<>();
        for (String name : allProfileNames) {
            if (name != null && name.startsWith(PROFILE_PREFIX)
                    && !activeProfileNames.contains(name)) {
                orphans.add(name);
            }
        }
        return orphans;
    }

    /**
     * 读取服务代次，负数按 0 处理。
     */
    long generation(String serverId) {
        long generation = store.getGeneration(serverId);
        return generation < 0 ? 0L : generation;
    }

    String currentProfileName(String serverId) {
        return profileName(serverId, generation(serverId));
    }

    /**
     * 将代次 +1 并写入 store，返回轮换前的 Profile 名。
     */
    String rotateGeneration(String serverId) {
        long oldGeneration = generation(serverId);
        if (oldGeneration == Long.MAX_VALUE) {
            throw new IllegalStateException("服务代次已达上限: " + serverId);
        }
        String oldName = profileName(serverId, oldGeneration);
        store.putGeneration(serverId, oldGeneration + 1);
        return oldName;
    }

    boolean isDefaultProfileCleared() {
        return store.isDefaultProfileCleared();
    }

    void markDefaultProfileCleared() {
        store.markDefaultProfileCleared();
    }
}
