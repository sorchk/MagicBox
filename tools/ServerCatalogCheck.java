package com.magicbox.webview;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public final class ServerCatalogCheck {
    public static void main(String[] args) {
        ServerProfile a = p("a", "Alpha", "https://alpha.test/page", false, "工作", 100L, 2);
        ServerProfile b = p("b", "Beta", "http://beta.test", true, "", 300L, 0);
        ServerProfile c = p("c", "Gamma", "HTTPS://GAMMA.test/x", false, "Home", 300L, 2);
        ServerProfile d = p("d", "Delta", "https://delta.test", true, "home", 200L, 1);
        ServerProfile e = p("e", "Echo", "https://echo.test", false, "", 0L, 2);
        List<ServerProfile> all = Arrays.asList(a, b, c, d, e);

        check("alpha".equals(ServerCatalog.normalizeQuery("  ALPHA ")), "normalize query");
        check("".equals(ServerCatalog.normalizeQuery(null)), "null query");
        check("".equals(ServerCatalog.normalizeQuery("   ")), "blank query");
        check("alpha.test/page".equals(ServerCatalog.displayUrl(a.url)), "strip https");
        check("beta.test".equals(ServerCatalog.displayUrl(b.url)), "strip http");
        check("GAMMA.test/x".equals(ServerCatalog.displayUrl(c.url)), "strip upper scheme");
        check("x.test".equals(ServerCatalog.displayUrl("x.test")), "url without scheme");
        check("".equals(ServerCatalog.displayUrl(null)), "null url");
        check("".equals(ServerCatalog.cleanGroup(null)) && "".equals(ServerCatalog.cleanGroup("  ")), "clean blank group");
        check("工作".equals(ServerCatalog.cleanGroup(" 工作 ")), "clean group trim");
        for (String reserved : Arrays.asList("全部", "收藏", "常用", "最近", "未分组")) {
            check(ServerCatalog.isReservedGroup(reserved), "reserved " + reserved);
        }
        check(!ServerCatalog.isReservedGroup("收藏夹"), "not reserved");
        check("新组".equals(ServerCatalog.resolveNewGroup(" 新组 ", Arrays.asList("工作"))), "new group");
        check("Home".equals(ServerCatalog.resolveNewGroup("home", Arrays.asList("Home", "home2"))), "reuse canonical group");
        check(ServerCatalog.resolveNewGroup("最近", Arrays.asList()) == null, "reserved new group");
        check(ServerCatalog.resolveNewGroup("  ", Arrays.asList()) == null, "blank new group");
        check(ServerCatalog.resolveNewGroup("123456789012345678901", Arrays.asList()) == null, "group too long");
        check("12345678901234567890".equals(ServerCatalog.resolveNewGroup(" 12345678901234567890 ", Arrays.asList())), "group max length");
        check(ServerCatalog.groups(all).equals(Arrays.asList("工作", "Home", "home")), "groups first appearance");
        check(ServerCatalog.hasGroup(all, "Home") && !ServerCatalog.hasGroup(all, "HOMe"), "group case sensitive");
        check(ServerCatalog.hasGrouped(all) && ServerCatalog.hasUngrouped(all) && ServerCatalog.showsUngroupedFilter(all), "grouped and ungrouped");
        check(!ServerCatalog.showsUngroupedFilter(Arrays.asList(a, c)), "all grouped");
        check(!ServerCatalog.showsUngroupedFilter(Arrays.asList(b, e)), "all ungrouped");
        check(ServerCatalog.isFilterAvailable(ServerCatalog.Filter.GROUP, "Home", all), "group filter available");
        check(!ServerCatalog.isFilterAvailable(ServerCatalog.Filter.GROUP, "Missing", all), "missing group unavailable");
        check(ServerCatalog.isFilterAvailable(ServerCatalog.Filter.UNGROUPED, "", all), "ungrouped filter available");
        check(!ServerCatalog.isFilterAvailable(ServerCatalog.Filter.UNGROUPED, "", Arrays.asList(a, c)), "ungrouped filter unavailable");
        check(ServerCatalog.isFilterAvailable(ServerCatalog.Filter.FAVORITES, "", Arrays.asList()), "fixed filter always available");
        check(ids(ServerCatalog.filter(all, "", ServerCatalog.Filter.ALL, "")).equals(Arrays.asList("a", "b", "c", "d", "e")), "all order");
        check(ids(ServerCatalog.filter(all, "GAMMA", ServerCatalog.Filter.ALL, "")).equals(Arrays.asList("c")), "url search case");
        check(ids(ServerCatalog.filter(all, "home", ServerCatalog.Filter.ALL, "")).equals(Arrays.asList("c", "d")), "group search");
        check(ids(ServerCatalog.filter(all, "work", ServerCatalog.Filter.ALL, "")).isEmpty(), "name/url/group only");
        check(ids(ServerCatalog.filter(all, "", ServerCatalog.Filter.FAVORITES, "")).equals(Arrays.asList("b", "d")), "favorites");
        check(ids(ServerCatalog.filter(all, "", ServerCatalog.Filter.COMMON, "")).equals(Arrays.asList("c", "a", "e", "d")), "common sort");
        check(ids(ServerCatalog.filter(all, "", ServerCatalog.Filter.RECENT, "")).equals(Arrays.asList("b", "c", "d", "a")), "recent sort");
        check(ids(ServerCatalog.filter(all, "", ServerCatalog.Filter.GROUP, "home")).equals(Arrays.asList("d")), "group filter case");
        check(ids(ServerCatalog.filter(all, "", ServerCatalog.Filter.UNGROUPED, "")).equals(Arrays.asList("b", "e")), "ungrouped");
        check(ids(ServerCatalog.filter(all, "home", ServerCatalog.Filter.ALL, "")).equals(Arrays.asList("c", "d")), "search and filter");
        check(ids(ServerCatalog.filter(all, "beta", ServerCatalog.Filter.COMMON, "")).isEmpty(), "search intersects filter");
        List<ServerCatalog.QuickSection> sections = ServerCatalog.quickSections(all);
        check(sections.size() == 7, "quick sections count");
        check(sections.get(0).filter == ServerCatalog.Filter.COMMON
                && ids(sections.get(0).items).equals(Arrays.asList("c", "a", "e", "d")), "quick sections common");
        check(sections.get(1).filter == ServerCatalog.Filter.RECENT
                && ids(sections.get(1).items).equals(Arrays.asList("b", "c", "d", "a")), "quick sections recent");
        check(sections.get(2).filter == ServerCatalog.Filter.FAVORITES
                && ids(sections.get(2).items).equals(Arrays.asList("b", "d")), "quick sections favorites");
        check(sections.get(3).filter == ServerCatalog.Filter.GROUP
                && "工作".equals(sections.get(3).group)
                && ids(sections.get(3).items).equals(Arrays.asList("a")), "quick sections group 工作");
        check(sections.get(4).filter == ServerCatalog.Filter.GROUP
                && "Home".equals(sections.get(4).group)
                && ids(sections.get(4).items).equals(Arrays.asList("c")), "quick sections group Home");
        check(sections.get(5).filter == ServerCatalog.Filter.GROUP
                && "home".equals(sections.get(5).group)
                && ids(sections.get(5).items).equals(Arrays.asList("d")), "quick sections group home");
        check(sections.get(6).filter == ServerCatalog.Filter.UNGROUPED
                && ids(sections.get(6).items).equals(Arrays.asList("b", "e")), "quick sections ungrouped");
        check(ids(sections.get(0).items).contains("d") && ids(sections.get(2).items).contains("d"),
                "quick sections keep duplicates across sections");
        check(ids(sections.get(1).items).contains("b") && ids(sections.get(2).items).contains("b"),
                "quick sections keep favorites in recent");
        check(ServerCatalog.quickSections(Arrays.asList()).isEmpty(), "quick sections empty");
        check(ServerCatalog.quickSections(null).isEmpty(), "quick sections null");
        ServerProfile plain = p("plain", "Plain", "https://plain.test", false, "", 0L, 0);
        List<ServerCatalog.QuickSection> plainSections =
                ServerCatalog.quickSections(Arrays.asList(plain));
        check(plainSections.size() == 1
                && plainSections.get(0).filter == ServerCatalog.Filter.UNGROUPED, "quick sections skip empty");
        check(ids(ServerCatalog.quickSearch(all, "test")).equals(Arrays.asList("b", "d", "a", "c", "e")), "quick search favorites first");
        check(ServerCatalog.quickSearch(all, "  ").isEmpty(), "quick search empty query");

        ServerProfile fresh = new ServerProfile("x", "X", "https://x.test", false, 30L, 0);
        check(!fresh.favorite && "".equals(fresh.group) && fresh.lastOpenedAt == 0L && fresh.openCount == 0, "new profile defaults");
        ServerCatalog.markOpened(e, 999L);
        check(e.lastOpenedAt == 999L && e.openCount == 3, "markOpened updates time and count");
        System.out.println("ServerCatalogCheck passed");
    }

    private static ServerProfile p(String id, String name, String url, boolean fav, String group, long opened, int count) {
        ServerProfile profile = new ServerProfile(id, name, url, false, 30L, 0);
        profile.favorite = fav;
        profile.group = group;
        profile.lastOpenedAt = opened;
        profile.openCount = count;
        return profile;
    }

    private static List<String> ids(List<ServerProfile> profiles) {
        List<String> ids = new ArrayList<>();
        for (ServerProfile profile : profiles) {
            ids.add(profile.id);
        }
        return ids;
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
