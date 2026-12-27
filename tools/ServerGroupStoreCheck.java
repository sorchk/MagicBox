package com.magicbox.webview;

import java.util.Arrays;
import java.util.Collections;

import org.json.JSONObject;

public final class ServerGroupStoreCheck {
    public static void main(String[] args) throws Exception {
        JSONObject legacy = new JSONObject("{\"group\":\" 工作 \"}");
        check(ServerGroupStore.readGroups(legacy).equals(Arrays.asList("工作")), "legacy group");

        JSONObject multi = new JSONObject(
                "{\"group\":\"旧\",\"groups\":[\" 工作 \",\"Home\",\"工作\",\"\",null]}");
        check(ServerGroupStore.readGroups(multi).equals(Arrays.asList("工作", "Home")),
                "groups cleaned and null skipped");

        JSONObject out = new JSONObject();
        ServerGroupStore.writeGroups(out, Arrays.asList("工作", "运维"));
        check(out.getJSONArray("groups").length() == 2 && out.getJSONArray("groups").getString(0).equals("工作"),
                "groups written");
        check("工作".equals(out.getString("group")), "legacy mirror first group");
        ServerGroupStore.writeGroups(out, Collections.emptyList());
        check(out.getJSONArray("groups").length() == 0 && "".equals(out.getString("group")),
                "empty groups mirror");

        System.out.println("ServerGroupStoreCheck passed");
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
