package com.magicbox.webview;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** 服务多分组的数据清洗、迁移和写入辅助。 */
final class ServerGroupStore {
    private ServerGroupStore() {
    }

    /** 清洗分组列表：去空白、去空串、按首次出现去重。 */
    static List<String> normalizeGroups(List<String> groups) {
        List<String> result = new ArrayList<>();
        if (groups == null) {
            return result;
        }
        LinkedHashSet<String> seen = new LinkedHashSet<>();
        for (String raw : groups) {
            String cleaned = ServerCatalog.cleanGroup(raw);
            if (!cleaned.isEmpty()) {
                seen.add(cleaned);
            }
        }
        result.addAll(seen);
        return result;
    }

    /** 读取服务条目的分组；兼容只有旧单分组字段的数据。 */
    static List<String> readGroups(JSONObject item) {
        if (item == null) {
            return new ArrayList<>();
        }
        JSONArray array = item.optJSONArray("groups");
        if (array != null) {
            List<String> groups = new ArrayList<>();
            for (int i = 0; i < array.length(); i++) {
                Object value = array.opt(i);
                if (value instanceof String) {
                    groups.add((String) value);
                }
            }
            return normalizeGroups(groups);
        }
        String legacy = item.optString("group", "");
        return normalizeGroups(Arrays.asList(legacy));
    }

    /** 写入分组数组，并镜像旧单分组字段为第一个分组。 */
    static void writeGroups(JSONObject item, List<String> groups) throws JSONException {
        if (item == null) {
            return;
        }
        List<String> normalized = normalizeGroups(groups);
        JSONArray array = new JSONArray();
        for (String group : normalized) {
            array.put(group);
        }
        item.put("groups", array);
        item.put("group", normalized.isEmpty() ? "" : normalized.get(0));
    }
}
