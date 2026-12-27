package com.magicbox.webview;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class ServerWebDataCheck {
    public static void main(String[] args) {
        checkProfileNames();
        checkGenerationLifecycle();
        checkNegativeAndOverflow();
        checkOrphanProfileNames();
        checkDefaultProfileClearedFlag();
        System.out.println("ServerWebDataCheck passed");
    }

    private static void checkProfileNames() {
        String[] ids = {
                "server-1",
                "server-2",
                "",
                "中文 服务/路径",
                repeat('a', 5000)
        };
        Set<String> baseNames = new HashSet<>();
        for (String id : ids) {
            String base = ServerWebData.profileBaseName(id);
            check(base.matches("mb-[0-9a-f]{32}"), "基名格式: " + id);
            check(base.length() == 35, "基名长度: " + id);
            check(base.equals(ServerWebData.profileBaseName(id)), "基名确定: " + id);
            check(baseNames.add(base), "不同 ID 基名不同: " + id);
            check(ServerWebData.profileName(id, 0).equals(base + "-g0"), "g0 名称: " + id);
            check(ServerWebData.profileName(id, 7).equals(base + "-g7"), "g7 名称: " + id);
        }
    }

    private static void checkGenerationLifecycle() {
        FakeStore store = new FakeStore();
        ServerWebData data = new ServerWebData(store);
        String id = "svc-1";
        String base = ServerWebData.profileBaseName(id);
        check(data.generation(id) == 0L, "新 ID 代次为 0");
        check(data.currentProfileName(id).equals(base + "-g0"), "新 ID 当前名为 g0");

        String oldName = data.rotateGeneration(id);
        check(oldName.equals(base + "-g0"), "轮换返回旧名");
        check(data.generation(id) == 1L, "轮换后代次为 1");
        check(data.currentProfileName(id).equals(base + "-g1"), "轮换后当前名为 g1");
        check(store.getGeneration(id) == 1L, "轮换写入 store");

        ServerWebData recreated = new ServerWebData(store);
        check(recreated.generation(id) == 1L, "重新创建后代次保留");
        check(recreated.currentProfileName(id).equals(base + "-g1"), "重新创建后当前名保留");
        check(recreated.rotateGeneration(id).equals(base + "-g1"), "再次轮换返回 g1");
        check(recreated.generation(id) == 2L, "再次轮换后代次为 2");
    }

    private static void checkNegativeAndOverflow() {
        FakeStore store = new FakeStore();
        store.putGeneration("negative", -5L);
        ServerWebData data = new ServerWebData(store);
        check(data.generation("negative") == 0L, "负代次按 0 处理");
        check(data.currentProfileName("negative")
                        .equals(ServerWebData.profileBaseName("negative") + "-g0"),
                "负代次当前名为 g0");

        boolean negativeNameRejected = false;
        try {
            ServerWebData.profileName("negative", -1L);
        } catch (IllegalArgumentException expected) {
            negativeNameRejected = true;
        }
        check(negativeNameRejected, "profileName 拒绝负代次");

        store.putGeneration("max", Long.MAX_VALUE);
        boolean overflowRejected = false;
        try {
            data.rotateGeneration("max");
        } catch (IllegalStateException expected) {
            overflowRejected = true;
        }
        check(overflowRejected, "Long.MAX_VALUE 轮换抛 IllegalStateException");
        check(store.getGeneration("max") == Long.MAX_VALUE, "溢出时未写回 store");
    }

    private static void checkOrphanProfileNames() {
        String activeBase = ServerWebData.profileBaseName("active");
        String otherBase = ServerWebData.profileBaseName("other");
        String ghostBase = ServerWebData.profileBaseName("ghost");
        String activeName = activeBase + "-g1";
        String oldActiveName = activeBase + "-g0";
        String otherOldName = otherBase + "-g2";
        String ghostG0 = ghostBase + "-g0";

        List<String> allNames = new ArrayList<>(Arrays.asList(
                "Default",
                "default",
                "mb-manual",
                activeName,
                oldActiveName,
                otherOldName,
                ghostG0));
        List<String> original = new ArrayList<>(allNames);
        Set<String> activeNames = new HashSet<>(Arrays.asList(
                "Default",
                "default",
                "mb-manual",
                activeName));

        List<String> orphans = ServerWebData.orphanProfileNames(allNames, activeNames);
        check(orphans.equals(Arrays.asList(oldActiveName, otherOldName, ghostG0)),
                "孤儿名单与顺序");
        check(!orphans.contains(activeName), "当前服务名不在孤儿中");
        check(!orphans.contains("Default"), "Default 不在孤儿中");
        check(!orphans.contains("default"), "default 不在孤儿中");
        check(!orphans.contains("mb-manual"), "mb-manual 不在孤儿中");
        check(allNames.equals(original), "不修改入参");
    }

    private static void checkDefaultProfileClearedFlag() {
        FakeStore store = new FakeStore();
        ServerWebData data = new ServerWebData(store);
        check(!data.isDefaultProfileCleared(), "默认清理标记初始为 false");
        data.markDefaultProfileCleared();
        check(data.isDefaultProfileCleared(), "标记后为 true");
        check(new ServerWebData(store).isDefaultProfileCleared(), "标记持久化到 store");
    }

    private static String repeat(char ch, int count) {
        StringBuilder builder = new StringBuilder(count);
        for (int i = 0; i < count; i++) {
            builder.append(ch);
        }
        return builder.toString();
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }

    private static final class FakeStore implements ServerWebData.Store {
        private final Map<String, Long> generations = new HashMap<>();
        private boolean defaultProfileCleared;

        @Override
        public long getGeneration(String serverId) {
            Long value = generations.get(serverId);
            return value == null ? 0L : value;
        }

        @Override
        public void putGeneration(String serverId, long generation) {
            generations.put(serverId, generation);
        }

        @Override
        public boolean isDefaultProfileCleared() {
            return defaultProfileCleared;
        }

        @Override
        public void markDefaultProfileCleared() {
            defaultProfileCleared = true;
        }
    }
}
