# 服务快速切换与全屏服务中心 Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use subagent-driven-development or executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 用“底部快速切换面板 + 全屏服务中心”替换旧的服务弹窗，让几十到上百个服务可以按搜索、收藏、常用、最近和分组快速找到并管理。

**Architecture:** 纯 Java 的 `ServerProfile`（从 `MainActivity` 内移出）与 `ServerCatalog` 负责匹配、排序、分组校验、打开记录；`MainActivity` 继续承载全部 UI：`createRegisteredDialog` 复用现有 `activeDialogs`/键面板注册逻辑，派生快速面板和全屏中心两个 Dialog 及各自 Adapter。数据只向 `server_profiles` JSON 追加字段，不新增依赖。

**Tech Stack:** Android 原生 Java 17，AndroidX `recyclerview:1.4.0`，`ItemTouchHelper`，`SharedPreferences` + `org.json`，`javac` 纯 Java 检查，Gradle 8.7。

**Spec:** `docs/superpowers/specs/2026-12-27-server-switcher-design.md`

## Global Constraints

- minSdk 26，compileSdk 35，targetSdk 34，Java 17；不新增任何依赖、不改 Manifest。
- 所有新弹窗都通过本计划新增的 `createRegisteredDialog(int)`（由现 `createStyledDialog` 的注册逻辑抽出）创建，保留 `activeDialogs`、`keyPanelController.onModalUiShown()`、`refreshKeyPanelAvailability()` 行为；关闭时清理定时器/拖动回调/未保存顺序。
- 所有新用户可见文案放 `app/src/main/res/values/strings.xml`；颜色只用现有 `?attr/mbColor*` 主题属性，不写死亮/暗色。
- `server_profiles` JSON 只追加 `favorite`、`group`、`lastOpenedAt`、`openCount` 四个字段，不改旧字段名/含义和数组顺序；旧 JSON 缺字段时取默认值（false / "" / 0 / 0）。
- 不新增字母索引、A-Z 排序、拼音搜索；快速面板只显示收藏+最近，常用只在全屏中心。
- 工作区已有用户未提交内容：`app/src/main/java/com/magicbox/webview/PageLoadingState.java`、`tools/PageLoadingStateCheck.java`、`docs/superpowers/specs/2026-12-27-server-switcher-design.md`。本次不得修改它们；本次也不执行 `git add` / `git commit`，全部改动留给用户检查。
- 当前环境没有 Android 设备，只能声明纯 Java 检查和构建结果；“可见 8–10 行”等 UI 行为由 Task 6 的真机清单验收。
- 纯 Java 检查模板：`rm -rf /tmp/magicbox-<name>-check && mkdir -p /tmp/magicbox-<name>-check && javac -d /tmp/magicbox-<name>-check -sourcepath app/src/main/java:tools tools/<Check>.java && java -cp /tmp/magicbox-<name>-check com.magicbox.webview.<Check>`；部分检查需要 `JSON_JAR=/home/sorc/.m2/repository/org/json/json/20230227/json-20230227.jar` 加 `-cp`。
- Android 构建命令：`ANDROID_HOME=/tmp/android-sdk /home/sorc/tools/gradle-8.7/bin/gradle --console=plain assembleDebug`。

## Review Focus

- 打开记录时机：`lastOpenedAt`/`openCount` 只在活动服务 id 变化或进程内首次建立时更新（启动恢复、选择其他服务、添加后打开、删除当前服务自动切换）；同 id 的刷新、编辑重载、主题切换、仅开弹窗不增加。`MainActivity.recordOpenIfChanged` 以 `lastOpenedProfileId` 守卫，`showProfile` 保存前调用，`restoreWebState` 恢复成功时也补记并保存；Task 2 接线和 Task 6 真机清单覆盖。
- 快速面板空查询的最近区：必须先排除收藏，再取剩余 `lastOpenedAt > 0` 的前 5 条（不是先取 5 条再排除，否则会少于 5 条）；`ServerCatalogCheck` 覆盖补足 5 条、并列按数组顺序、0 时间排除。
- 派生筛选失效回退：`GROUP` 分组 chip 在最后一个成员改走/删除后消失时回退“全部”；`UNGROUPED` chip 只在“有已分组且有未分组”时存在，任一条件消失（包括最后一个已分组服务改为未分组）都必须回退“全部”；搜索词保留、列表滚回顶部。纯 Java 的 `ServerCatalog.isFilterAvailable` 判定 chip 是否仍可用，`ServerCatalogCheck` 覆盖 GROUP/UNGROUPED/固定筛选；Adapter 的 `normalizeFilter` 只调用该判定，由 Task 4 实现和 Task 6 复核。
- 数据迁移与保存：旧 JSON 缺少四个新字段时默认值正确、旧顺序和会话设置不变；保存写回四个字段并把 group trim；新字段通过现有备份/恢复白名单随 `server_profiles` 一起走。Task 2 的读取/写入代码与 Task 6 手动清单覆盖。
- 分组新建校验：trim 后为空/取消恢复旧选项；保留名（全部/收藏/常用/最近/未分组）与超过 20 字符提示并恢复；与已有分组忽略大小写相同（包括本次编辑中刚创建但尚未保存的分组）复用已有拼写。`resolveNewGroup` 由 `ServerCatalogCheck` 覆盖，Task 3 的 Spinner 流程与 Task 6 手动清单覆盖。

---

### Task 1: 纯 Java 服务模型、目录与拖动条件

**Files:**
- Create: `app/src/main/java/com/magicbox/webview/ServerProfile.java`
- Create: `app/src/main/java/com/magicbox/webview/ServerCatalog.java`
- Modify: `app/src/main/java/com/magicbox/webview/ServerOrder.java`
- Modify: `app/src/main/java/com/magicbox/webview/MainActivity.java`
- Modify: `tools/ServerOrderCheck.java`
- Create: `tools/ServerCatalogCheck.java`

**Interfaces:**
- Consumes: 无。
- Produces:
  - 顶层包级私有 `final class ServerProfile`：现有字段 `final String id; String name; String url; boolean keepSession; long keepSessionTimeoutMinutes; int pageScrollMode;` 加上 `boolean favorite; String group = ""; long lastOpenedAt; int openCount;`，构造器保持 6 参数 `ServerProfile(String id, String name, String url, boolean keepSession, long keepSessionTimeoutMinutes, int pageScrollMode)`。
  - `final class ServerCatalog`（私有构造器）：
    - `enum Filter { ALL, FAVORITES, COMMON, RECENT, GROUP, UNGROUPED }`
    - `static final int QUICK_RECENT_LIMIT = 5;`、`static final int MAX_GROUP_LENGTH = 20;`
    - `static String normalizeQuery(String query)`：null → ""，trim 后 `toLowerCase(Locale.ROOT)`。
    - `static String displayUrl(String url)`：null → ""，去掉大小写不敏感的 `http://` / `https://` 前缀，其余原样。
    - `static String cleanGroup(String raw)`：null → ""，否则 trim。
    - `static boolean isReservedGroup(String name)`：cleanGroup 后等于 `全部`/`收藏`/`常用`/`最近`/`未分组` 之一。
    - `static String resolveNewGroup(String raw, List<String> existingGroups)`：trim 后为空、长度 `> MAX_GROUP_LENGTH` 或保留名 → null；与 existingGroups 中某组 `equalsIgnoreCase` → 返回该已有分组的拼写；否则返回 trim 后的新名。
    - `static List<String> groups(List<ServerProfile> profiles)`：所有非空分组按在 profiles 中首次出现的顺序去重（区分大小写）。
    - `static boolean hasGroup(List<ServerProfile> profiles, String groupName)`（`cleanGroup(groupName)` 非空且存在 `cleanGroup(profile.group)` 与之区分大小写相等）、`static boolean hasGrouped(...)`（存在非空 group）、`static boolean hasUngrouped(...)`（存在空 group）、`static boolean showsUngroupedFilter(List<ServerProfile> profiles)`（= hasGrouped && hasUngrouped）、`static boolean isFilterAvailable(Filter filter, String groupName, List<ServerProfile> profiles)`（GROUP → hasGroup；UNGROUPED → showsUngroupedFilter；ALL/FAVORITES/COMMON/RECENT → true；纯 Java 的筛选失效判定，供 Adapter 的 normalizeFilter 使用）。
    - `static List<ServerProfile> filter(List<ServerProfile> profiles, String query, Filter filter, String groupName)`：先按筛选条件取候选，再要求名称/完整 URL/分组名包含 `normalizeQuery(query)`（空查询匹配全部）；ALL/FAVORITES/GROUP/UNGROUPED 保持数组顺序，COMMON 稳定排序 `openCount` 降序 → `lastOpenedAt` 降序 → 原数组顺序（只含 `openCount > 0`），RECENT 稳定排序 `lastOpenedAt` 降序 → 原数组顺序（只含 `lastOpenedAt > 0`）；GROUP 用 `cleanGroup(profile.group)` 与 `cleanGroup(groupName)` 区分大小写完全相等；UNGROUPED 是 `cleanGroup(profile.group).isEmpty()`。返回新 `ArrayList`。
    - `static List<ServerProfile> favorites(List<ServerProfile> profiles)`：`favorite == true`，数组顺序。
    - `static List<ServerProfile> recentNonFavorites(List<ServerProfile> profiles, int limit)`：排除 `favorite == true` 和 `lastOpenedAt <= 0`，按 `lastOpenedAt` 降序、并列按数组顺序，最多 `limit` 条（`limit <= 0` 返回空）。
    - `static List<ServerProfile> quickSearch(List<ServerProfile> profiles, String query)`：查询为空返回空列表；否则匹配项先收藏（数组顺序）后非收藏（数组顺序），匹配规则同 filter。
    - `static void markOpened(ServerProfile profile, long now)`：`profile.lastOpenedAt = now; profile.openCount += 1;`。
  - `ServerOrder.canDrag` 改为 `static boolean canDrag(String query, boolean allFilter, int visibleCount)`：`allFilter` 且 query 为 null/trim 空且 `visibleCount > 1` 才返回 true；删除旧 2 参数版本。
  - `MainActivity` 删除内部 `private static final class ServerProfile`（其余暂不改），并把原 `ServerListAdapter.canDrag()` 的调用改为 `ServerOrder.canDrag(keyword, true, visibleProfiles.size())`（旧弹窗只有“全部”列表，行为不变）。

- [ ] **Step 1: 写 `tools/ServerCatalogCheck.java` 和更新 `tools/ServerOrderCheck.java`**

`tools/ServerCatalogCheck.java` 写入以下检查（`package com.magicbox.webview`，最后打印 `ServerCatalogCheck passed`）：

```java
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
        check("GAMMA.test/x".equals(ServerCatalog.displayUrl(c.url)), "strip upper scheme, preserve rest");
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
        check(ids(ServerCatalog.favorites(all)).equals(Arrays.asList("b", "d")), "favorites api");
        check(ids(ServerCatalog.recentNonFavorites(all, 5)).equals(Arrays.asList("c", "a")), "quick recent excludes favorites");

        List<ServerProfile> many = new ArrayList<>();
        many.add(p("fav", "Fav", "https://fav.test", true, "", 900L, 0));
        for (int i = 1; i <= 6; i += 1) {
            many.add(p("n" + i, "N" + i, "https://n" + i + ".test", false, "", 100L * i, 0));
        }
        check(ids(ServerCatalog.recentNonFavorites(many, 5)).equals(Arrays.asList("n6", "n5", "n4", "n3", "n2")), "quick recent top 5 after favorites excluded");
        check(ServerCatalog.recentNonFavorites(many, 0).isEmpty(), "recent limit zero");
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
```

`tools/ServerOrderCheck.java` 把所有 `canDrag` 调用改到新签名：保留原空查询/有效查询/数量边界断言并补 `allFilter=true`；新增 `!ServerOrder.canDrag("", false, 2)`（“CRITICAL: non-ALL filter blocks drag even with empty query”）和 `!ServerOrder.canDrag(null, false, 2)`；保留 `!ServerOrder.canDrag("web", true, 2)`、`!ServerOrder.canDrag("", true, 1)`、`!ServerOrder.canDrag("", true, 0)`、`!ServerOrder.canDrag("   ", true, 0)`、`!ServerOrder.canDrag("web", true, 1)`。`move` 的断言保持不变。

- [ ] **Step 2: 运行检查确认先失败**

Run: `rm -rf /tmp/magicbox-server-order-check /tmp/magicbox-server-catalog-check && mkdir -p /tmp/magicbox-server-order-check /tmp/magicbox-server-catalog-check && javac -d /tmp/magicbox-server-catalog-check -sourcepath app/src/main/java:tools tools/ServerCatalogCheck.java`

Expected: 编译失败，提示找不到 `ServerProfile`/`ServerCatalog`（`ServerOrderCheck` 同理找不到 3 参数 `canDrag`）。

- [ ] **Step 3: 移出并扩展 `ServerProfile`、更新 `MainActivity` 引用**

新建 `app/src/main/java/com/magicbox/webview/ServerProfile.java`：

```java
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
```

从 `MainActivity` 删除原来的 `private static final class ServerProfile`（用 grep 定位 `private static final class ServerProfile`，当前约在 131 行）。MainActivity 内所有 `new ServerProfile(...)` 构造调用不变；把原 `ServerListAdapter` 里的 `ServerOrder.canDrag(keyword, visibleProfiles.size())` 改为 `ServerOrder.canDrag(keyword, true, visibleProfiles.size())`。

- [ ] **Step 4: 实现 `ServerCatalog`**

按 Interfaces 的签名和语义新建 `ServerCatalog.java`（包级私有 `final` 类、私有构造器、仅用 `java.util`）。实现要点：

- `matches(profile, keyword)`：对 `name`、`url`、`cleanGroup(group)` 做 null 安全的小写包含判断，keyword 已由 `normalizeQuery` 归一；空 keyword 直接匹配。
- `isFilterAvailable` 按 Interfaces 语义实现，不依赖 Android，供 Adapter 判定派生 chip 是否失效。
- `filter` 对 COMMON/RECENT 用 `List.sort` 稳定排序：先按条件与关键字收集候选，再排序（收集顺序就是数组顺序）；比较器用 `Integer.compare`/`Long.compare` 处理降序，不用减法避免溢出。
- `quickSearch` 分两遍遍历 profiles：第一遍收 `favorite` 的匹配项，第二遍收非收藏的匹配项。
- `recentNonFavorites` 复制候选后稳定排序，再按 limit 截取；limit <= 0 或 profiles 为 null 返回空列表。
- 所有返回列表都是新 `ArrayList`，除 `markOpened` 外不修改传入数据。

- [ ] **Step 5: 更新 `ServerOrder.canDrag`**

`ServerOrder.java` 改为：

```java
static boolean canDrag(String query, boolean allFilter, int visibleCount) {
    boolean unfiltered = query == null || query.trim().isEmpty();
    return allFilter && unfiltered && visibleCount > 1;
}
```

- [ ] **Step 6: 运行纯 Java 检查确认通过**

Run:
```bash
rm -rf /tmp/magicbox-server-order-check /tmp/magicbox-server-catalog-check
mkdir -p /tmp/magicbox-server-order-check /tmp/magicbox-server-catalog-check
javac -d /tmp/magicbox-server-order-check -sourcepath app/src/main/java:tools tools/ServerOrderCheck.java
javac -d /tmp/magicbox-server-catalog-check -sourcepath app/src/main/java:tools tools/ServerCatalogCheck.java
java -cp /tmp/magicbox-server-order-check com.magicbox.webview.ServerOrderCheck
java -cp /tmp/magicbox-server-catalog-check com.magicbox.webview.ServerCatalogCheck
```
Expected: `ServerOrderCheck passed`，`ServerCatalogCheck passed`。

- [ ] **Step 7: 构建确认任务独立完成**

Run: `ANDROID_HOME=/tmp/android-sdk /home/sorc/tools/gradle-8.7/bin/gradle --console=plain assembleDebug`
Expected: `BUILD SUCCESSFUL`（`ServerProfile` 外移和 3 参数 `canDrag` 不破坏现有构建）。

---

### Task 2: 新字段持久化与打开记录

**Files:**
- Modify: `app/src/main/java/com/magicbox/webview/MainActivity.java`

**Interfaces:**
- Consumes: Task 1 的 `ServerProfile` 字段、`ServerCatalog.markOpened`、`ServerCatalog.cleanGroup`。
- Produces:
  - 字段 `private String lastOpenedProfileId = "";`
  - `private boolean recordOpenIfChanged(ServerProfile profile)`：`profile.id.equals(lastOpenedProfileId)` → 返回 false；否则设 `lastOpenedProfileId = profile.id`、调用 `ServerCatalog.markOpened(profile, System.currentTimeMillis())`、返回 true（不负责落盘）。
  - `loadServerProfiles()` 读取 `favorite`/`group`/`lastOpenedAt`/`openCount`；`saveProfiles()` 写回这四个键。

- [ ] **Step 1: 在 `loadServerProfiles()` 读取四个字段**

把现有 `profiles.add(new ServerProfile(id, name, url, item.optBoolean("keepSession", false), timeoutMinutes, PageScrollMode.normalize(item.optString("pageScrollMode", ""))))` 改为：

```java
ServerProfile profile = new ServerProfile(
        id,
        name,
        url,
        item.optBoolean("keepSession", false),
        timeoutMinutes,
        PageScrollMode.normalize(item.optString("pageScrollMode", "")));
profile.favorite = item.optBoolean("favorite", false);
profile.group = ServerCatalog.cleanGroup(item.optString("group", ""));
profile.lastOpenedAt = Math.max(0L, item.optLong("lastOpenedAt", 0L));
profile.openCount = Math.max(0, item.optInt("openCount", 0));
profiles.add(profile);
```

旧 JSON 缺键时 `opt*` 取默认值，因此 favorite=false、group=""、lastOpenedAt=0、openCount=0。已有 ID/名称回退、`normalizeUrl`、timeout 归一、滚动模式归一和旧 `server_url` 迁移逻辑不变。

- [ ] **Step 2: 在 `saveProfiles()` 写回四个字段**

在 `item.put("pageScrollMode", PageScrollMode.keyOf(profile.pageScrollMode));` 之后、`array.put(item)` 之前加入：

```java
item.put("favorite", profile.favorite);
item.put("group", ServerCatalog.cleanGroup(profile.group));
item.put("lastOpenedAt", profile.lastOpenedAt);
item.put("openCount", profile.openCount);
```

- [ ] **Step 3: 添加打开记录守卫并接入两个入口**

在字段区（`selectedProfileId` 附近）加 `private String lastOpenedProfileId = "";`，并添加方法：

```java
private boolean recordOpenIfChanged(ServerProfile profile) {
    if (profile.id.equals(lastOpenedProfileId)) {
        return false;
    }
    lastOpenedProfileId = profile.id;
    ServerCatalog.markOpened(profile, System.currentTimeMillis());
    return true;
}
```

- 在 `showProfile(ServerProfile, boolean, String)` 中，把 `recordOpenIfChanged(profile);` 放在 `idleTracker.show(profile.id);` 之后、现有的 `saveProfiles();` 之前。这样首次显示（启动恢复、切到别的服务、添加后打开、删除当前后 showProfile(第一个)）会记一次并随本次 `saveProfiles()` 落盘；同 id 的编辑重载不会记。
- 在 `restoreWebState(Bundle)` 中，`selectedProfileId = selected.id;` 之后立即执行：

```java
if (recordOpenIfChanged(selected)) {
    saveProfiles();
}
```

  放在 `page.webView.restoreState(...)` 之前；`restoreWebState` 返回 false 时后续 `onCreate` 的 `showProfile(selected, true)` 因 `lastOpenedProfileId` 已是该 id 不会再记，只会保存。这样进程重建恢复当前服务也计一次。

- [ ] **Step 4: 构建与静态确认**

Run:
```bash
ANDROID_HOME=/tmp/android-sdk /home/sorc/tools/gradle-8.7/bin/gradle --console=plain assembleDebug
grep -n 'favorite\|"group"\|lastOpenedAt\|openCount\|recordOpenIfChanged\|lastOpenedProfileId' app/src/main/java/com/magicbox/webview/MainActivity.java
```
Expected: `BUILD SUCCESSFUL`；输出包含读取、写入、`showProfile` 调用和 `restoreWebState` 调用。

- [ ] **Step 5: 手工静态核对（无设备，仅代码走查）**

确认 `showProfile` 中记录的调用在 `saveProfiles()` 之前；`deleteServer` 的“删除当前服务后切到第一个服务”仍通过 `showProfile(profiles.get(0), false)` 走记录（id 已变）；`refreshActivePage` 的 reload 分支、`applyThemeInPlace`、`updateServerSelector` 没有调用 `recordOpenIfChanged`。

---

### Task 3: 编辑弹窗分组与保存/删除回调

**Files:**
- Modify: `app/src/main/res/values/strings.xml`
- Modify: `app/src/main/res/layout/dialog_edit_server.xml`
- Create: `app/src/main/res/layout/dialog_new_group.xml`
- Modify: `app/src/main/java/com/magicbox/webview/MainActivity.java`

**Interfaces:**
- Consumes: Task 1 的 `ServerCatalog.groups/cleanGroup/resolveNewGroup/isReservedGroup/MAX_GROUP_LENGTH`、`ServerProfile.group`。
- Produces:
  - `private interface ServerEditListener { void onServerSaved(ServerProfile profile, boolean created); void onServerDeleted(ServerProfile profile); }`
  - `private void showEditServerDialog(ServerProfile profile)` 委托给 `showEditServerDialog(profile, null)`。
  - `private void showEditServerDialog(final ServerProfile profile, final ServerEditListener listener)`：保存成功并 `dialog.dismiss()` 后调用 `listener.onServerSaved(savedProfile, created)`；取消不调用。
  - `private void showDeleteConfirmation(ServerProfile profile, Dialog editDialog, ServerEditListener listener)`：确认删除并关闭 confirm/edit 后调用 `listener.onServerDeleted(profile)`；取消不调用。
  - `private void showNewGroupDialog(final Spinner groupSpinner, final List<String> groupLabels, final List<String> groupValues, final ArrayAdapter<String> groupAdapter, final int[] selectedIndex)`。
  - 字符串资源：`server_ungrouped` = `未分组`、`server_group_label` = `分组`、`server_group_new` = `新建分组…`、`server_group_new_title` = `新建分组`、`server_group_name_hint` = `分组名称`、`server_group_reserved` = `分组名不能使用“全部”“收藏”“常用”“最近”或“未分组”`、`server_group_too_long` = `分组名不能超过 20 个字符`。

- [ ] **Step 1: 加入字符串资源与布局**

`strings.xml` 增加 Interfaces 中 7 个字符串。`dialog_edit_server.xml` 在按 id `server_page_scroll_helper` 定位的 TextView 之后、`keepSessionCheckbox` 之前插入：

```xml
<TextView
    style="@style/MagicBoxFieldLabel"
    android:layout_width="match_parent"
    android:layout_height="wrap_content"
    android:layout_marginTop="14dp"
    android:text="@string/server_group_label" />

<Spinner
    android:id="@+id/serverGroupSpinner"
    android:layout_width="match_parent"
    android:layout_height="44dp"
    android:layout_marginTop="6dp"
    android:background="@drawable/bg_input"
    android:popupBackground="?attr/mbColorSurfaceRaised"
    android:spinnerMode="dropdown"
    android:textColor="?attr/mbColorTextPrimary"
    android:textSize="14sp" />
```

新建 `dialog_new_group.xml`：ScrollView 根 → LinearLayout（`@drawable/bg_dialog`，竖直，padding 20dp）→ TextView 标题（`@style/MagicBoxDialogTitle`，`@string/server_group_new_title`）→ EditText `@+id/newGroupNameInput`（`@style/MagicBoxInput`，match_parent，44dp，marginTop 12dp，hint `@string/server_group_name_hint`，`inputType="text"`）→ 按钮行（marginTop 20dp，右对齐，Space weight 1，取消按钮 `@+id/cancelNewGroupButton` 用 `@style/MagicBoxButtonSecondary` 40dp 文本 `@string/server_cancel`，保存按钮 `@+id/saveNewGroupButton` 用 `@style/MagicBoxButtonPrimary` 40dp 文本 `@string/server_save`，marginStart 8dp）。

- [ ] **Step 2: 加入回调接口并改造保存/删除调用**

在 `MainActivity` 加入 `ServerEditListener` 接口。把 `showEditServerDialog(final ServerProfile profile)` 改为委托：

```java
private void showEditServerDialog(final ServerProfile profile) {
    showEditServerDialog(profile, null);
}
```

在 2 参版本中：
- 保存分支里用 `final ServerProfile[] savedProfile = {null}; final boolean[] savedCreated = {false};` 记录结果：新增时 `savedProfile[0] = created; savedCreated[0] = true;`（在 `showProfile(created, false)` 之后），编辑时 `savedProfile[0] = profile; savedCreated[0] = false;`；
- 现有 `dialog.dismiss()` 之后执行 `if (listener != null) listener.onServerSaved(savedProfile[0], savedCreated[0]);`；
- 删除按钮改为 `showDeleteConfirmation(profile, dialog, listener)`。（确保每次进入保存分支时 `savedProfile[0]` 不为 null。）
- `showDeleteConfirmation` 增加参数，确认按钮中现有 `deleteServer(profile); confirm.dismiss(); editDialog.dismiss();` 之后加 `if (listener != null) listener.onServerDeleted(profile);`；其他调用方（本仓库只有 `showEditServerDialog`）传相应 listener 或 null。

- [ ] **Step 3: 实现分组 Spinner 与新建分组弹窗**

在 `showEditServerDialog` 中取 `Spinner groupSpinner = dialog.findViewById(R.id.serverGroupSpinner);` 并实现：

1. 构建选项：`List<String> groupValues`、`List<String> groupLabels`；先加 `""` + `getString(R.string.server_ungrouped)`；再按 `ServerCatalog.groups(profiles)` 顺序各加分组名（值与标签相同）；最后加 `null` + `getString(R.string.server_group_new)`（“新建分组…”永远是最后一项）。
2. 用 `new ArrayAdapter<>(this, android.R.layout.simple_spinner_item, groupLabels)`（dropDownViewResource 为 `android.R.layout.simple_spinner_dropdown_item`）绑定 `groupSpinner`。初始选中：`String initialGroup = profile == null ? "" : ServerCatalog.cleanGroup(profile.group);` 在 `groupValues` 中查到下标（找不到回退 0），存入 `final int[] selectedIndex = {index};`，用 `groupSpinner.setSelection(selectedIndex[0], false)`。
3. `setOnItemSelectedListener`：位置等于 `groupAdapter.getCount() - 1`（新建分组）时调用 `showNewGroupDialog(...)` 且不更新 `selectedIndex`；其他位置把 `selectedIndex[0] = position`。`onNothingSelected` 空实现。
4. 保存按钮中取 `String selectedGroup = groupValues.get(selectedIndex[0]);`：新增时 `created.group = selectedGroup;`（在 `showProfile(created, false)` 之前）；编辑时 `profile.group = selectedGroup;`（在写入其他字段处）。`selectedIndex[0]` 不会指向“新建分组…”：输入弹窗是模态的，取消/保存后都会先把选择恢复到有效项。

`showNewGroupDialog` 用 `createStyledDialog(R.layout.dialog_new_group)` 创建弹窗；先设置 `dialog.setOnCancelListener(dismissed -> groupSpinner.setSelection(selectedIndex[0], false));`，保证返回键或点外部取消也恢复原选择（不要覆盖 `createStyledDialog` 的 OnDismiss 注册）；取消按钮：`dialog.dismiss(); groupSpinner.setSelection(selectedIndex[0], false);`。保存按钮：
- 取 `raw = input.getText().toString()`，`trimmed = ServerCatalog.cleanGroup(raw)`。
- `trimmed.isEmpty()`：`dialog.dismiss(); groupSpinner.setSelection(selectedIndex[0], false); return;`
- 现有分组列表：从 `groupValues` 中取索引 `1` 到 `size - 2`（排除“未分组”和“新建分组…”占位）组成 `List<String> existingGroups`（包含本次编辑里已加入但尚未保存的新组）。
- `resolved = ServerCatalog.resolveNewGroup(raw, existingGroups)`；为 null 时按 `ServerCatalog.isReservedGroup(trimmed)` 选择 Toast `R.string.server_group_reserved`，否则 `R.string.server_group_too_long`，然后 `dialog.dismiss(); groupSpinner.setSelection(selectedIndex[0], false); return;`
- `resolved` 已在 `groupValues` 中（忽略大小写复用或已存在）→ 用其下标；否则插入到 `groupValues`/`groupLabels` 的 `size - 1` 位置（“新建分组…”之前），`groupAdapter.notifyDataSetChanged()`。把 `selectedIndex[0]` 设为该下标，`groupSpinner.setSelection(selectedIndex[0], false)`，`dialog.dismiss()`。监听设置完成后调用 `dialog.show()`。

- [ ] **Step 4: 构建与源码确认**

Run:
```bash
ANDROID_HOME=/tmp/android-sdk /home/sorc/tools/gradle-8.7/bin/gradle --console=plain assembleDebug
grep -n 'ServerEditListener\|serverGroupSpinner\|showNewGroupDialog\|onServerSaved\|onServerDeleted\|server_group_' app/src/main/java/com/magicbox/webview/MainActivity.java app/src/main/res/values/strings.xml app/src/main/res/layout/dialog_edit_server.xml
```
Expected: `BUILD SUCCESSFUL`；能搜到接口、Spinner、新建分组弹窗与回调接线。

---

### Task 4: 全屏服务中心（替换旧服务弹窗）

**Files:**
- Modify: `app/src/main/java/com/magicbox/webview/MainActivity.java`
- Modify: `app/src/main/res/values/strings.xml`
- Modify: `app/src/main/res/values/styles.xml`
- Create: `app/src/main/res/drawable/bg_filter_chip.xml`
- Create: `app/src/main/res/drawable/bg_filter_chip_selected.xml`
- Create: `app/src/main/res/layout/dialog_server_center.xml`
- Create: `app/src/main/res/layout/item_server_center_row.xml`
- Delete: `app/src/main/res/layout/dialog_servers.xml`
- Delete: `app/src/main/res/layout/item_server.xml`

**Interfaces:**
- Consumes: Task 1 的 `ServerCatalog.Filter/filter/groups/hasGroup/showsUngroupedFilter/isFilterAvailable/displayUrl/normalizeQuery`、`ServerOrder.canDrag(String, boolean, int)`；Task 3 的 `ServerEditListener`、`showEditServerDialog(profile, listener)`。
- Produces:
  - `private Dialog createRegisteredDialog(int layoutRes)`：抽出原 `createStyledDialog` 的 `Dialog` 创建 + window 透明背景/0.6 dim/ADJUST_RESIZE + OnShow/OnDismiss 注册（activeDialogs、keyPanelController.onModalUiShown、refreshKeyPanelAvailability）。`createStyledDialog(int)` 改为调用它后只设置居中宽度 `Math.max(dp(260), Math.min(dp(420), screenWidth - dp(32)))` 与 `WRAP_CONTENT` 高度。
  - `private Dialog createServerCenterDialog(int layoutRes)`：`createRegisteredDialog` 后把 window 背景设为 `new ColorDrawable(resolveThemeColor(R.attr.mbColorSurface))`，`params.width = MATCH_PARENT`、`params.height = MATCH_PARENT`、`params.gravity = Gravity.CENTER`。
  - `private void showServerCenterDialog()`。
  - `private void showServerPicker()`：`profiles.isEmpty()` 时 `showEditServerDialog(null)`，否则 `showServerCenterDialog()`（Task 5 改为非空时打开快速面板）。
  - `private final class ServerCenterAdapter extends RecyclerView.Adapter<ServerCenterAdapter.CenterViewHolder>`：
    - 字段：`Dialog dialog`、`RecyclerView listView`、`TextView emptyView`、`LinearLayout filterBar`、`TextView subtitleView`、`List<ServerProfile> visibleProfiles`、`ServerCatalog.Filter filter = ALL`、`String groupName = ""`、`String keyword = ""`、`ItemTouchHelper touchHelper`、`boolean dragging`、`boolean orderDirty`、`static final int PAYLOAD_STATUS = 0`。
    - 方法：`void attachTouchHelper(ItemTouchHelper)`、`void saveOrderIfDirty()`、`void setQuery(String query)`、`void setFilter(ServerCatalog.Filter newFilter, String newGroup)`、`void refresh()`、`void refreshStatuses()`、`private boolean canDrag()`、`private void moveRow(int from, int to)`、`private void scrollTop()`、`private void restoreScroll(int firstPosition, int topOffset)`、`private boolean normalizeFilter()`、`private void reload()`、`private void renderFilterChips()`、`private void updateSubtitle()`、`private void updateEmptyState()`、`private TextView createFilterChip(CharSequence label, boolean selected, Runnable onClick)`、`final ItemTouchHelper.Callback dragCallback`。
  - `private void bindServerStatus(ServerProfile profile, View row)` 重写：使用 `centerRowKeepTag` / `centerRowIdleTag` 和新格式字符串（见 Step 5）。
  - `refreshActivePage()` 无选中时：`profiles.isEmpty() ? showEditServerDialog(null) : showServerCenterDialog()`。
  - `serverSelector.setOnClickListener(view -> showServerPicker())`。
  - 删除 `showServerListDialog()` 与内部类 `ServerListAdapter`。
  - 字符串：`server_center_search_hint` = `搜索名称、地址或分组`、`servers_count` = `%1$d 个服务`、`servers_count_drag` = `%1$d 个服务 · 长按拖动排序`、`server_filter_all` = `全部`、`server_filter_favorites` = `收藏`、`server_filter_common` = `常用`、`server_filter_recent` = `最近`、`server_empty_favorites` = `还没有收藏的服务，点服务右侧星标收藏`、`server_empty_common` = `还没有常用服务，打开服务后会自动记录次数`、`server_empty_recent` = `还没有最近使用的服务`、`server_status_keep_format` = `保持 %1$s`、`server_status_idle_format` = `空闲 %1$s`、`server_favorite_add` = `收藏`、`server_favorite_remove` = `取消收藏`、`server_favorite_on` = `★`、`server_favorite_off` = `☆`；`server_drag_filtered_hint` 改为 `切回全部并清空搜索后可拖动排序`。

- [ ] **Step 1: 加入字符串、drawable 和 style**

`strings.xml` 加入 Interfaces 中列出的新字符串并更新 `server_drag_filtered_hint`。先 grep 确认以下旧字符串只被即将删除的旧服务列表代码使用，然后删除：`servers_subtitle`、`server_filter_hint`、`server_status_keep_on`、`server_status_keep_off`、`server_status_idle_label`、`server_status_idle_active`、`server_status_idle_none`（若发现有其他引用则保留该条并在实现说明中记录）。

新建 `bg_filter_chip.xml`：

```xml
<?xml version="1.0" encoding="utf-8"?>
<shape xmlns:android="http://schemas.android.com/apk/res/android"
    android:shape="rectangle">
    <solid android:color="?attr/mbColorSurfaceRow" />
    <stroke android:width="1dp" android:color="?attr/mbColorBorder" />
    <corners android:radius="16dp" />
</shape>
```

新建 `bg_filter_chip_selected.xml`：同上，但 `solid` 用 `?attr/mbColorAccentSurface`，`stroke` 用 `?attr/mbColorAccent`。

`styles.xml` 追加：

```xml
<style name="MagicBoxFilterChip">
    <item name="android:fontFamily">sans-serif-medium</item>
    <item name="android:gravity">center</item>
    <item name="android:includeFontPadding">false</item>
    <item name="android:minHeight">32dp</item>
    <item name="android:paddingStart">12dp</item>
    <item name="android:paddingEnd">12dp</item>
    <item name="android:singleLine">true</item>
    <item name="android:textSize">13sp</item>
</style>
```

- [ ] **Step 2: 新建全屏中心布局与行布局，删除旧布局**

`dialog_server_center.xml`：根 LinearLayout 竖直、match_parent/match_parent、背景 `?attr/mbColorSurface`、paddingStart/End 16dp、paddingTop 16dp、paddingBottom 12dp。自上而下：
1. TextView `@style/MagicBoxDialogTitle`，text `@string/servers_title`。
2. TextView `@+id/centerSubtitle`，`@style/MagicBoxDialogSubtitle`，marginTop 2dp。
3. EditText `@+id/centerSearchInput`，`@style/MagicBoxInput`，match_parent×40dp，marginTop 12dp，hint `@string/server_center_search_hint`，`imeOptions="actionSearch"`，`inputType="text"`。
4. HorizontalScrollView（match_parent×wrap，marginTop 10dp，`scrollbars="none"`，`overScrollMode="never"`）内嵌 LinearLayout `@+id/centerFilterBar`（水平，`layout_width="wrap_content"`，`layout_height="wrap_content"`）。
5. RecyclerView `@+id/centerList`，match_parent×0dp、`layout_weight="1"`、marginTop 8dp、`fadeScrollbars="false"`、`overScrollMode="never"`、`scrollbars="vertical"`。
6. TextView `@+id/centerEmptyView`，`@style/MagicBoxEmptyState`，match_parent×0dp、`layout_weight="1"`、marginTop 8dp、`visibility="gone"`。
7. 按钮行（marginTop 12dp）：关闭 `@+id/closeServerCenterButton`（`@style/MagicBoxButtonSecondary`，0dp×40dp weight 1，`@string/server_close`）、Space 8dp、添加 `@+id/addServerCenterButton`（`@style/MagicBoxButtonPrimary`，0dp×40dp weight 1，`@string/server_add`）。

`item_server_center_row.xml`：根 LinearLayout 水平、match_parent×wrap、`minHeight="60dp"`、marginBottom 6dp、paddingStart 12dp、paddingEnd 6dp、paddingTop 6dp、paddingBottom 6dp、gravity center_vertical、背景 `@drawable/bg_server_row`、clickable/focusable。
- 左侧竖直列 `layout_width="0dp" layout_weight="1"`：
  - 第一行水平：TextView `@+id/centerRowName`（0dp×wrap weight 1，单行 end 省略，sans-serif-medium，15sp，`?attr/mbColorTextPrimary`）+ TextView `@+id/centerRowCurrent`（wrap×wrap，marginStart 6dp，背景 `@drawable/bg_badge`，paddingStart/End 8dp、Top/Bottom 2dp，text `@string/server_current`，10sp，`?attr/mbColorAccent`，`visibility="gone"`）。
  - 第二行水平 marginTop 4dp gravity center_vertical：TextView `@+id/centerRowUrl`（0dp×wrap weight 1，单行 middle 省略，12sp，`?attr/mbColorTextSecondary`）+ TextView `@+id/centerRowKeepTag`（`@style/MagicBoxTag`，marginStart 6dp，gone）+ TextView `@+id/centerRowIdleTag`（`@style/MagicBoxTag`，marginStart 4dp，gone）。
- 星标 TextView `@+id/centerRowStar`：40dp×40dp，marginStart 4dp，gravity center，20sp，背景 `@drawable/bg_button_ghost`，clickable/focusable。
- 编辑 TextView `@+id/centerRowEdit`：`@style/MagicBoxRowAction`，34dp 高，marginStart 2dp，text `@string/server_edit`。

删除 `dialog_servers.xml` 和 `item_server.xml`。

- [ ] **Step 3: 重构弹窗创建辅助并加入 `createServerCenterDialog`**

按 Interfaces 实现 `createRegisteredDialog`（把 `createStyledDialog` 中除宽度/高度设置外的全部现有代码移入），`createStyledDialog` 保留现有对外行为；新增 `createServerCenterDialog`（导入 `android.view.Gravity`）。确认 `createStyledDialog` 的 OnDismissListener 仍会移除 `activeDialogs` 并调用 `refreshKeyPanelAvailability`。

- [ ] **Step 4: 实现 `showServerCenterDialog` 并替换入口**

`showServerCenterDialog()` 创建 `createServerCenterDialog(R.layout.dialog_server_center)`，并沿用旧弹窗的 `statusHandler`/`statusTicker` 模式，绑定 `centerSubtitle`、`centerSearchInput`、`centerFilterBar`、`centerList`、`centerEmptyView`、`closeServerCenterButton`、`addServerCenterButton`；构造 `ServerCenterAdapter`，`list.setLayoutManager(new LinearLayoutManager(this))`、`setAdapter`，创建 `ItemTouchHelper(adapter.dragCallback)`、`attachToRecyclerView(list)`、`adapter.attachTouchHelper(touchHelper)`；`searchInput` 的 `afterTextChanged` 调用 `adapter.setQuery(s.toString())`；`adapter.refresh()` 初始化；状态 ticker 每 5 秒调用 `adapter.refreshStatuses()` 并重新 `postDelayed`（只重绑可见行状态，不重排、不滚动）；`setOnDialogDismissed(dialog, dismissed -> { statusHandler.removeCallbacks(statusTicker); touchHelper.attachToRecyclerView(null); adapter.saveOrderIfDirty(); })`；关闭按钮 dismiss；所有监听与 ticker 设置完成后调用 `dialog.show()`。添加按钮：

```java
addButton.setOnClickListener(view -> showEditServerDialog(null, new ServerEditListener() {
    @Override
    public void onServerSaved(ServerProfile saved, boolean created) {
        if (created && dialog.isShowing()) {
            dialog.dismiss();
        }
    }

    @Override
    public void onServerDeleted(ServerProfile deleted) {
    }
}));
```

`showServerPicker()` 按 Interfaces 实现；`bindShellViews` 中 `serverSelector.setOnClickListener(view -> showServerPicker());`；`refreshActivePage()` 的无选中分支改为 `profiles.isEmpty()` → `showEditServerDialog(null)`，否则 `showServerCenterDialog()`；删除 `showServerListDialog()` 和 `ServerListAdapter`。

- [ ] **Step 5: 重写 `bindServerStatus`**

`bindServerStatus(ServerProfile profile, View row)` 改为：
- `if (!profile.keepSession)` → 两个 tag 都 `GONE` 并返回。
- `keepTag` 可见，文本 `getString(R.string.server_status_keep_format, formatTimeout(SessionTimeoutPolicy.normalize(profile.keepSessionTimeoutMinutes)))`。
- `idleTag`：仅当 `!profile.id.equals(selectedProfileId) && profileWebViews.containsKey(profile.id) && idleTracker.isHidden(profile.id)` 时可见，文本 `getString(R.string.server_status_idle_format, formatDuration(Math.max(0L, SystemClock.elapsedRealtime() - idleTracker.hiddenAt(profile.id))))`；否则 `GONE`。
- 不再写旧的三行“会话保持 开启/关闭”、“空闲时间 0 分钟/—”。

- [ ] **Step 6: 实现 `ServerCenterAdapter`**

按 Interfaces 实现内部类（非 static，能访问 MainActivity 的 `profiles`、`selectedProfileId`、`saveProfiles()`、`dp()`、`resolveThemeColor()`、`showEditServerDialog()`、`selectServer()`、`bindServerStatus()`）。行为要点：

- `canDrag()`：`ServerOrder.canDrag(keyword, filter == ServerCatalog.Filter.ALL, visibleProfiles.size())`。
- `moveRow(from, to)`：先 `if (!canDrag() || !ServerOrder.move(visibleProfiles, from, to)) return false;` 再 `ServerOrder.move(profiles, from, to)`（仅“全部+空搜索”时可见列表与 profiles 等序）、`notifyItemMoved(from, to)`、`orderDirty = true`、`return true`。
- `saveOrderIfDirty()`：dirty 时先清零再 `saveProfiles()`。
- `normalizeFilter()`：`if (filter != ALL && !ServerCatalog.isFilterAvailable(filter, groupName, profiles))` → 设为 ALL、groupName=""、返回 true；否则 false。
- `reload()`：`normalizeFilter(); visibleProfiles.clear(); visibleProfiles.addAll(ServerCatalog.filter(profiles, keyword, filter, groupName)); notifyDataSetChanged(); renderFilterChips(); updateSubtitle(); updateEmptyState();`
- `setQuery(String query)`：`keyword = ServerCatalog.normalizeQuery(query); reload(); scrollTop();`（关键字变化也回到顶部）。
- `setFilter(Filter newFilter, String newGroup)`：设 `filter/newGroup`（null → ""）后 `reload(); scrollTop();`。
- `refresh()`：记录 `LinearLayoutManager.findFirstVisibleItemPosition()` 与首项 `getTop()`（首项 `< 0` 或无首项时 offset=0）；`boolean fallback = normalizeFilter(); reload();` 如果 fallback 或 `visibleProfiles.isEmpty()` 调 `scrollTop()`，否则 `restoreScroll(first, offset)`（`first < 0` 时滚顶；`listView.post(() -> lm.scrollToPositionWithOffset(Math.min(first, itemCount - 1), offset))`）。
- `renderFilterChips()`：清空 `filterBar`，依次添加固定 chip `全部`/`收藏`/`常用`/`最近`（STRING：`server_filter_all` 等），随后按 `ServerCatalog.groups(profiles)` 添加 `GROUP` chip（label=组名），最后仅当 `ServerCatalog.showsUngroupedFilter(profiles)` 时添加 `UNGROUPED` chip（label `server_ungrouped`）。每个 chip 由 `createFilterChip` 创建：`new TextView(this, null, 0, R.style.MagicBoxFilterChip)`，`setText`，`setTextSize` 已在 style，`setBackgroundResource(selected ? R.drawable.bg_filter_chip_selected : R.drawable.bg_filter_chip)`，`setTextColor(resolveThemeColor(selected ? R.attr.mbColorAccent : R.attr.mbColorTextSecondary))`，`setClickable(true)`、`setFocusable(true)`；创建 `LinearLayout.LayoutParams(WRAP_CONTENT, dp(32))`（marginEnd dp(8)），用 `filterBar.addView(chip, params)` 添加，点击调用 `setFilter(chipFilter, chipGroup)`。选中判断：固定 chip 按 `filter` 枚举相等；GROUP 要求 `filter == GROUP && groupName.equals(label)`；UNGROUPED 要求 `filter == UNGROUPED`。第二行设置 `contentDescription` 可以省略。
- `updateSubtitle()`：`boolean drag = canDrag(); subtitleView.setText(drag ? getString(R.string.servers_count_drag, profiles.size()) : getString(R.string.servers_count, profiles.size()));`
- `updateEmptyState()`：可见为空时 `listView.GONE`、`emptyView.VISIBLE`，文案：`!keyword.isEmpty()` → `server_search_empty`；否则 FAVORITES → `server_empty_favorites`、COMMON → `server_empty_common`、RECENT → `server_empty_recent`、其他 → `server_empty`。否则 `emptyView.GONE`、`listView.VISIBLE`。不再修改列表高度。
- `refreshStatuses()`：`if (dragging) return; if (getItemCount() > 0) notifyItemRangeChanged(0, getItemCount(), PAYLOAD_STATUS);`
- `onBindViewHolder(..., List<Object> payloads)`：包含 `PAYLOAD_STATUS` 时只调用 `bindServerStatus(visibleProfiles.get(position), holder.itemView)`，否则 super。
- `CenterViewHolder`：绑定 `centerRowName`、`centerRowCurrent`、`centerRowUrl`（`ServerCatalog.displayUrl(profile.url)`）、星标、`bindServerStatus`。星标：`setText(profile.favorite ? getString(R.string.server_favorite_on) : getString(R.string.server_favorite_off))`（字符串资源 `server_favorite_on`=`★`、`server_favorite_off`=`☆`，不要硬编码在 Java 中）、`setContentDescription(getString(profile.favorite ? R.string.server_favorite_remove : R.string.server_favorite_add))`；点击：`profile.favorite = !profile.favorite; saveProfiles(); refresh();`。行点击：当前服务只 `dialog.dismiss()`；否则 `dialog.dismiss(); selectServer(profile);`。编辑点击：`showEditServerDialog(profile, new ServerEditListener() { onServerSaved → if (dialog.isShowing()) refresh(); onServerDeleted → if (dialog.isShowing()) refresh(); })`（中心不关闭）。长按：`if (canDrag() && touchHelper != null) touchHelper.startDrag(this); else if (!canDrag() && profiles.size() > 1 && (filter != ServerCatalog.Filter.ALL || !keyword.isEmpty())) Toast... R.string.server_drag_filtered_hint; return true;`（当前 `this` 为 ViewHolder）。
- `dragCallback`：沿用旧实现的 `getMovementFlags`（!canDrag 返回 0）、`isLongPressDragEnabled` false、`onMove`、`onSelectedChanged`（ACTION_STATE_DRAG 时 `dragging=true`、elevation dp(6)、alpha 0.96f）、`clearView`（恢复 elevation/alpha，若 dragging 则置 false 并 `saveOrderIfDirty()`）。

- [ ] **Step 7: 构建与静态验证**

Run:
```bash
ANDROID_HOME=/tmp/android-sdk /home/sorc/tools/gradle-8.7/bin/gradle --console=plain assembleDebug
grep -n 'showServerListDialog\|ServerListAdapter\|dialog_servers\|item_server\b\|serverRow' app/src/main/java/com/magicbox/webview/MainActivity.java app/src/main/res/layout 2>/dev/null || true
grep -n 'ServerCenterAdapter\|createServerCenterDialog\|centerFilterBar\|centerRowKeepTag\|server_filter_' app/src/main/java/com/magicbox/webview/MainActivity.java app/src/main/res/values/strings.xml | head -40
```
Expected: `BUILD SUCCESSFUL`；第一条 grep 无输出（或只剩与之无关的 `serverRow` 之外内容，按实际清理）；第二条能看到新类、辅助方法和资源引用。

---

### Task 5: 底部快速切换面板

**Files:**
- Create: `app/src/main/res/drawable/bg_sheet.xml`
- Create: `app/src/main/res/layout/dialog_server_switcher.xml`
- Create: `app/src/main/res/layout/item_server_switcher_header.xml`
- Create: `app/src/main/res/layout/item_server_switcher_row.xml`
- Modify: `app/src/main/res/values/strings.xml`
- Modify: `app/src/main/java/com/magicbox/webview/MainActivity.java`

**Interfaces:**
- Consumes: Task 1 的 `ServerCatalog.QUICK_RECENT_LIMIT/favorites/recentNonFavorites/quickSearch/displayUrl`、`ServerProfile`；Task 4 的 `showServerCenterDialog()`、`createRegisteredDialog(int)`；Task 1/2 的 `selectedProfileId`、`selectServer()`。
- Produces:
  - `private Dialog createQuickSwitcherDialog(int layoutRes)`：`createRegisteredDialog` 后设置 window `width=MATCH_PARENT`、`height=(int)(getResources().getDisplayMetrics().heightPixels * 0.70f)`、`gravity=Gravity.BOTTOM`、`softInputMode=SOFT_INPUT_ADJUST_RESIZE | SOFT_INPUT_STATE_VISIBLE`。
  - `private void showQuickSwitcherDialog()`。
  - `private final class QuickSwitchAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder>`：字段 `Dialog dialog`、`RecyclerView listView`、`TextView emptyView`、`List<QuickRow> rows`、`String keyword`；方法 `void setQuery(String query)`、`ServerProfile firstResult()`、`private void rebuildRows()`、`private CharSequence highlight(String text, String keyword)`；`private static final class QuickRow { final int type; final CharSequence header; final ServerProfile profile; ... }`、`TYPE_HEADER=0`、`TYPE_SERVICE=1`。
  - `showServerPicker()` 的 `profiles` 非空分支从 `showServerCenterDialog()` 改为 `showQuickSwitcherDialog()`。
  - 字符串：`server_quick_empty_hint` = `输入名称或地址搜索`、`server_quick_manage` = `管理全部服务（%1$d）`、`server_favorite_on` = `★`、`server_favorite_off` = `☆`（Task 4 已加入，跳过；名字固定）。

- [ ] **Step 1: 加入字符串、sheet 背景和三个布局**

`strings.xml` 增加 Interfaces 中字符串（`server_favorite_on/off` 若 Task 4 已加则跳过）。新建 `bg_sheet.xml`：

```xml
<?xml version="1.0" encoding="utf-8"?>
<shape xmlns:android="http://schemas.android.com/apk/res/android"
    android:shape="rectangle">
    <solid android:color="?attr/mbColorSurfaceRaised" />
    <corners
        android:topLeftRadius="22dp"
        android:topRightRadius="22dp" />
</shape>
```

`dialog_server_switcher.xml`：根 LinearLayout 竖直、match_parent/match_parent、背景 `@drawable/bg_sheet`、padding 16dp。内容：
1. EditText `@+id/switcherSearchInput`，`@style/MagicBoxInput`，match_parent×40dp，hint `@string/server_center_search_hint`，`imeOptions="actionSearch"`，`inputType="text"`。
2. RecyclerView `@+id/switcherList`，match_parent×0dp、weight 1、marginTop 8dp、`fadeScrollbars="false"`、`overScrollMode="never"`、`scrollbars="vertical"`。
3. TextView `@+id/switcherEmptyView`，`@style/MagicBoxEmptyState`，match_parent×0dp、weight 1、marginTop 8dp、`visibility="gone"`。
4. Button `@+id/manageAllServersButton`，`@style/MagicBoxButtonSecondary`，match_parent×44dp，marginTop 10dp，文本运行时设置。

`item_server_switcher_header.xml`：TextView `@+id/switcherSectionTitle`，match_parent×wrap，paddingStart/Top/End/Bottom 为 4/10/4/4dp，sans-serif-medium，11sp，`?attr/mbColorTextSecondary`。

`item_server_switcher_row.xml`：根 LinearLayout 竖直、match_parent×48dp、marginBottom 6dp、paddingStart/End 12dp、gravity center_vertical、背景 `@drawable/bg_server_row`、clickable/focusable。内部两行：
- 顶行水平：TextView `@+id/switcherRowName`（0dp×wrap weight 1，单行 end 省略，14sp，sans-serif-medium，`?attr/mbColorTextPrimary`）+ TextView `@+id/switcherRowCurrent`（wrap×wrap，marginStart 6dp，背景 `@drawable/bg_badge`，padding 8/2/8/2dp，text `@string/server_current`，10sp，`?attr/mbColorAccent`，gone）。
- 底行 TextView `@+id/switcherRowUrl`（match_parent×wrap，marginTop 2dp，单行 middle 省略，12sp，`?attr/mbColorTextSecondary`）。

- [ ] **Step 2: 实现 `QuickSwitchAdapter`**

- `rebuildRows()`：`rows.clear();` 若 `keyword.isEmpty()`：`favorites = ServerCatalog.favorites(profiles)`，非空时先加 `TYPE_HEADER`（文本 `getString(R.string.server_filter_favorites)`）再加服务行；`recent = ServerCatalog.recentNonFavorites(profiles, ServerCatalog.QUICK_RECENT_LIMIT)`，非空时加 header（`R.string.server_filter_recent`）再加服务行。若 keyword 非空：`ServerCatalog.quickSearch(profiles, keyword)` 逐条加服务行，不加 header。然后 `notifyDataSetChanged()`；`listView` 与 `emptyView` 互斥显示：空时 `listView.GONE`、`emptyView.VISIBLE`，文案 `keyword.isEmpty() ? R.string.server_quick_empty_hint : R.string.server_search_empty`；非空反之。
- `setQuery(String query)`：`keyword = ServerCatalog.normalizeQuery(query); rebuildRows(); if (!rows.isEmpty()) listView.scrollToPosition(0);`
- `firstResult()`：遍历 rows 返回第一个 `TYPE_SERVICE` 的 profile，否则 null。
- `highlight(String text, String keyword)`：keyword 为空或 text 为空返回原文本（null → ""）；否则用 `SpannableString` 对 `text.toLowerCase(Locale.ROOT).indexOf(keyword, from)` 的所有命中区间设置 `ForegroundColorSpan(resolveThemeColor(R.attr.mbColorAccent))`（`Spanned.SPAN_EXCLUSIVE_EXCLUSIVE`，从命中末尾继续查找）；名称用 `profile.name`，地址用 `ServerCatalog.displayUrl(profile.url)`。
- `onCreateViewHolder`：按 viewType inflate 对应布局；`getItemViewType` 返回 `row.type`；`HeaderViewHolder` 设置 `switcherSectionTitle`；`ServiceViewHolder` 设置名称（高亮）、地址（高亮）、当前标签可见性，点击：`if (!profile.id.equals(selectedProfileId)) { dialog.dismiss(); selectServer(profile); } else { dialog.dismiss(); }`。
- 需要新增 import：`android.text.SpannableString`、`android.text.Spanned`、`android.text.style.ForegroundColorSpan`。

- [ ] **Step 3: 实现 `createQuickSwitcherDialog` 和 `showQuickSwitcherDialog`**

`createQuickSwitcherDialog` 按 Interfaces 设置窗口（背景保持透明）并在设置 `softInputMode` 时同时 `ADJUST_RESIZE` 与 `STATE_VISIBLE`。`showQuickSwitcherDialog()`：
- 创建 `createQuickSwitcherDialog(R.layout.dialog_server_switcher)`；绑定 `switcherSearchInput`、`switcherList`、`switcherEmptyView`、`manageAllServersButton`。
- 构造 `QuickSwitchAdapter(dialog, list, empty)`，`setLayoutManager(new LinearLayoutManager(this))`、`setAdapter`、`adapter.setQuery("")`。
- `searchInput` 的 `afterTextChanged` → `adapter.setQuery(s.toString())`。
- `searchInput.setOnEditorActionListener((view, actionId, event) -> { if (actionId == EditorInfo.IME_ACTION_SEARCH) { if (!searchInput.getText().toString().trim().isEmpty()) { ServerProfile first = adapter.firstResult(); if (first != null) { if (!first.id.equals(selectedProfileId)) { dialog.dismiss(); selectServer(first); } else { dialog.dismiss(); } } } return true; } return false; })`。
- `manageAllButton.setText(getString(R.string.server_quick_manage, profiles.size()))`；点击 `dialog.dismiss(); showServerCenterDialog();`。
- `dialog.show()` 后 `searchInput.requestFocus();` 并 `searchInput.post(() -> { InputMethodManager imm = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE); if (imm != null) imm.showSoftInput(searchInput, InputMethodManager.SHOW_IMPLICIT); });`
- 不创建状态 ticker，不注册额外 dismiss 清理（`createRegisteredDialog` 已负责 activeDialogs/键面板）。

- [ ] **Step 4: 接上顶栏入口**

`showServerPicker()` 改为：`profiles.isEmpty()` → `showEditServerDialog(null)`，否则 `showQuickSwitcherDialog()`。`refreshActivePage()` 的无选中分支保持 Task 4 的“空则添加弹窗，否则中心”。确认快速面板底部入口关闭自己后打开中心，中心返回/关闭不重新打开快速面板。

- [ ] **Step 5: 构建与静态确认**

Run:
```bash
ANDROID_HOME=/tmp/android-sdk /home/sorc/tools/gradle-8.7/bin/gradle --console=plain assembleDebug
grep -n 'QuickSwitchAdapter\|showQuickSwitcherDialog\|createQuickSwitcherDialog\|manageAllServersButton\|showServerPicker' app/src/main/java/com/magicbox/webview/MainActivity.java
```
Expected: `BUILD SUCCESSFUL`；入口、适配器、底部入口均能搜到。

---

### Task 6: README 与最终验证

**Files:**
- Modify: `README.md`

**Interfaces:**
- Consumes: 全部前序代码。
- Produces: 更新后的 README Features 第一条与最终检查/真机清单记录。

- [ ] **Step 1: 更新 README**

把 README.md 第 14–22 行的服务列表特性替换为（保持原英文风格）：

```markdown
- Stores multiple named web addresses and loads the selected one in a
  full-screen WebView. The top bar shows the current name and URL; tap it to
  open a keyboard-first quick switcher with search, favorites and recent
  services (Enter opens the first match). "Manage all services" opens a
  full-screen service center with search, filters (all / favorites / common /
  recent / groups), star favorites, group editing, drag reordering (only in All
  with an empty search), and add/edit/delete. Each saved service also stores its
  favorite flag, group, last opened time and open count; old saved data loads
  with defaults. A kept server's row in the center shows its keep time and, when
  hidden, idle time.
```

Requirement 第 63 行保持不变（RecyclerView 已是现有依赖）。Run 第 93–96 行步骤需同步改为：

```markdown
3. Tap the top-bar server selector. With no saved service it opens the add-service dialog; enter a name and the address (for example `http://192.168.1.10:8080`), then save to connect. Add more addresses later from the same selector’s quick switcher or **管理全部服务**.
```

避免再写“choose 添加服务”（空列表时顶栏直接打开添加弹窗）。

- [ ] **Step 2: 运行全部纯 Java 检查**

Run:
```bash
JSON_JAR=/home/sorc/.m2/repository/org/json/json/20230227/json-20230227.jar
rm -rf /tmp/magicbox-all-checks && mkdir -p /tmp/magicbox-all-checks
for f in tools/*Check.java; do
  javac -d /tmp/magicbox-all-checks -cp "$JSON_JAR" -sourcepath app/src/main/java:tools "$f" || exit 1
done
for f in tools/*Check.java; do
  cls=$(basename "$f" .java)
  java -cp "/tmp/magicbox-all-checks:$JSON_JAR" "com.magicbox.webview.$cls" || exit 1
done
```
Expected: 每个检查打印 `<Name>Check passed`，退出码 0；特别是 `ServerOrderCheck passed`、`ServerCatalogCheck passed`。

- [ ] **Step 3: 最终构建**

Run: `ANDROID_HOME=/tmp/android-sdk /home/sorc/tools/gradle-8.7/bin/gradle --console=plain assembleDebug`
Expected: `BUILD SUCCESSFUL`；APK 位于 `app/build/outputs/apk/debug/app-debug.apk`。

- [ ] **Step 4: 全局静态检查**

Run:
```bash
grep -n 'showServerListDialog\|ServerListAdapter\|dialog_servers\|item_server\b' app/src/main/java/com/magicbox/webview/MainActivity.java app/src/main/res -r || true
git status --short
```
Expected: 第一条无输出；`git status` 只显示本次改动/新增以及用户原有的 `PageLoadingState.java`、`tools/PageLoadingStateCheck.java`、spec 文件；没有 `git add`/`git commit` 发生。

- [ ] **Step 5: 真机验收清单（当前环境无法执行，交给用户）**

用新构建的 debug APK 覆盖安装后在手机确认：
- 50+ 服务：点顶栏打开底部快速面板，键盘自动弹出；输入两三个字符即时过滤并高亮名称/地址；回车只打开第一条（空查询回车无动作）；底部“管理全部服务（N）”进入中心；返回/点面板外关闭不改变当前服务；点击当前服务只关闭。
- 快速面板空查询：收藏区按原顺序显示全部收藏；最近区排除收藏后补足最多 5 条非收藏最近服务；无收藏/最近时显示“输入名称或地址搜索”；无匹配显示“没有匹配的服务”。
- 中心：一次可见约 8–10 行；各筛选内容与顺序正确（全部/收藏/常用/最近/分组/未分组）；搜索与筛选取交集；切换筛选和输入搜索滚回顶部；星标即时保存，收藏页取消收藏后该行消失；仅“全部+空搜索+多于 1 行”可拖动，其他情况长按提示“切回全部并清空搜索后可拖动排序”；5 秒状态刷新不跳动；拖动松手后顺序保存；关闭时拖动中的顺序也保存。
- 中心行：名称/当前标签/去 scheme 地址；会话保持关闭不显示保持标签；开启时显示“保持 <时长>”，当前隐藏保持中显示“空闲 <时长>”；主题亮暗切换配色正常。
- 编辑/删除/添加：编辑弹窗叠加在中心上，取消/保存后中心保留搜索、筛选和大致滚动位置；添加保存后关闭中心并打开新服务，取消留在中心；删除当前服务后中心不关闭且当前标签切到第一个服务；删除最后一个服务后中心仍显示空状态和“添加服务”。
- 分组：新建分组、与已有仅大小写不同时复用已有拼写（包括本次编辑内刚创建的分组）、保留名和超长提示并恢复原选择、空白/取消恢复原选择；未分组 chip 仅在同时有已分组和未分组服务时出现；当前分组/未分组 chip 消失后回退“全部”且保留搜索词、列表回顶。
- 数据：旧 JSON 升级后服务顺序、当前选中、会话保持/超时/滚动模式不变，新字段默认；继续切换/添加/删除/重启后四个字段保存正确；“最近”按时间降序、并列保持数组顺序；“常用”只含打开过的服务，次数降序、次数相同按最近时间降序、再按数组顺序，不显示次数、不可拖动。
- 打开记录：选择其他服务、添加后打开、删除当前自动切到第一个、启动恢复当前服务各增加一次并更新时间；刷新当前页、编辑当前地址/滚动模式重载、切换主题、旋转屏幕、仅开关弹窗不增加。
- 回归：切换服务仍保留其他服务会话；空闲超时/保持标签正确；弹窗打开时按键面板隐藏、关闭后恢复；返回键和点击外部关闭快速面板正常；无崩溃。

---

## 交付与执行说明

- 本计划不执行 commit；每个任务完成后保留工作区改动，最终由用户检查后提交。
- 任务之间有依赖顺序：Task 1 → Task 2 → Task 3 → Task 4 → Task 5 → Task 6。
- 任务完成后必须运行每个任务列出的检查命令；出现失败先修复再继续下一个任务。
