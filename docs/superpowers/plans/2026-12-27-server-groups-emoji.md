# 服务多分组、分组表情与选中蓝框 Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 让服务支持多分组、分组可配置表情，并在服务中心用蓝色边框标识当前选中服务。

**Architecture:** 纯 Java 的 `ServerGroupStore` 负责分组数组与表情 JSON 的清洗、迁移、编码和展示；`ServerProfile`/`ServerCatalog` 改为多分组；`MainActivity` 负责 SharedPreferences 读写、弹窗、筛选标签、行标签和选中边框；`BackupConfig` 备份新增表情键。保持现有单 Activity、RecyclerView 适配器和工具类手动校验的结构。

**Tech Stack:** Java 17、Android SDK 35、framework Views/RecyclerView、org.json、Gradle 8.7、`javac` 纯 Java 校验脚本、Android release signing。

**Spec:** `docs/superpowers/specs/2026-12-27-server-groups-emoji-design.md`

## Global Constraints

- 全部沟通、代码注释、文案使用中文。
- 只在 `dev` 分支改代码，不合并 `main`，不提交、不推送；工作区已有未提交改动，禁止覆盖或回退无关文件。
- 不新增第三方依赖；备份格式版本保持 `1`，只新增白名单键。
- 新界面文案全部进入 `app/src/main/res/values/strings.xml`；表情输入最多 16 个 UTF-16 字符。
- 版本号升级为 `versionCode 12` / `versionName "1.1.10"`，更新 `CHANGELOG.md` 与 `README.md`。
- 完成后用 `keystore.properties` 的 release 配置运行 `assembleRelease`，产物复制为 `build/MagicBox-v1.1.10.apk`。
- 校验命令：`javac -d /tmp/magicbox-<task>-check -sourcepath app/src/main/java:tools tools/<Check>.java`，需要 `org.json` 的校验追加 `-cp /home/sorc/.m2/repository/org/json/json/20230227/json-20230227.jar`；构建使用 `/home/sorc/tools/gradle-8.7/bin/gradle`（`ANDROID_HOME=/tmp/android-sdk`）。

## Review Focus

1. 旧数据/旧备份只有 `group` 没有 `groups`：加载后应成为单元素分组，可正常筛选。
2. `groups` 数组含空格、重复、空串或 `null`：应清洗去重且不产生名为 `null` 的分组。
3. 服务属于多个分组：应在每个所属分组筛选下出现，在“全部”中只出现一次，并能用任一组名搜索到。
4. 表情为空、带空格、超长，或备份里表情值不是对象/字符串：空表情只显示分组名，超长按 16 字符截断，非法备份应拒绝。
5. 取消编辑/新建分组不保存任何更改；删除最后一个属于某分组的服务后，该分组的表情应从持久化中清理。

---

### Task 1: ServerGroupStore 纯 Java 数据与展示辅助

**Files:**
- Create: `app/src/main/java/com/magicbox/webview/ServerGroupStore.java`
- Create: `tools/ServerGroupStoreCheck.java`

**Interfaces:**
- Consumes: `ServerCatalog.cleanGroup(String)`
- Produces:
  - `static final int MAX_EMOJI_LENGTH = 16`
  - `static List<String> normalizeGroups(List<String> groups)`
  - `static List<String> readGroups(JSONObject item)`
  - `static void writeGroups(JSONObject item, List<String> groups) throws JSONException`
  - `static String cleanEmoji(String raw)`
  - `static Map<String, String> parseEmojis(String raw)`
  - `static String encodeEmojis(Map<String, String> emojis)`
  - `static Map<String, String> pruneEmojis(Map<String, String> emojis, List<String> activeGroups)`
  - `static String displayLabel(String group, Map<String, String> emojis)`
  - `static String displayGroups(List<String> groups, Map<String, String> emojis)`

- [ ] **Step 1: 写失败校验**

创建 `tools/ServerGroupStoreCheck.java`，包名 `com.magicbox.webview`，用 `check(boolean, label)` 断言并在末尾打印 `ServerGroupStoreCheck passed`。覆盖：

```java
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

check("😀".equals(ServerGroupStore.cleanEmoji("  😀 ")), "emoji trim");
check(ServerGroupStore.cleanEmoji(null).isEmpty(), "emoji null");
check(ServerGroupStore.cleanEmoji("12345678901234567890").length() == 16, "emoji max length");

Map<String, String> emojis = ServerGroupStore.parseEmojis(
        "{\" 工作 \":\"😀\",\"Home\":\" \",\"X\":\"  🚀 \"}");
check("😀".equals(emojis.get("工作")) && "🚀".equals(emojis.get("X"))
        && !emojis.containsKey("Home"), "emoji json cleaned");
check(ServerGroupStore.parseEmojis("not json").isEmpty(), "emoji bad json empty");
check(ServerGroupStore.parseEmojis("{\"A\":1}").isEmpty(), "emoji non string skipped");
String encoded = ServerGroupStore.encodeEmojis(emojis);
check(ServerGroupStore.parseEmojis(encoded).equals(emojis), "emoji roundtrip");
Map<String, String> pruned = ServerGroupStore.pruneEmojis(
        emojis, Arrays.asList("工作", "Home"));
check(pruned.size() == 1 && "😀".equals(pruned.get("工作")), "emoji pruned to active groups");
check("😀 工作".equals(ServerGroupStore.displayLabel("工作", emojis)), "display label with emoji");
check("工作".equals(ServerGroupStore.displayLabel("工作", Collections.emptyMap())), "display label plain");
check("😀 工作 · 🚀 X".equals(ServerGroupStore.displayGroups(
        Arrays.asList("工作", "X"), emojis)), "display joined groups");
check(ServerGroupStore.displayGroups(Collections.emptyList(), emojis).isEmpty(), "display empty groups");
```

- [ ] **Step 2: 运行校验确认先失败**

Run:
```bash
javac -d /tmp/magicbox-group-store-check -sourcepath app/src/main/java:tools \
  -cp /home/sorc/.m2/repository/org/json/json/20230227/json-20230227.jar \
  tools/ServerGroupStoreCheck.java
```
Expected: 编译失败，`ServerGroupStore` 不存在。

- [ ] **Step 3: 实现 `ServerGroupStore`**

实现要点：`normalizeGroups` 用 `ServerCatalog.cleanGroup` 清洗，跳过空值，按首次出现去重，返回新的 `ArrayList`。`readGroups` 仅在 `item.optJSONArray("groups")` 非 null 时遍历，只接受 `instanceof String` 的元素，再 `normalizeGroups`；否则读取 `item.optString("group", "")` 转单元素列表。`writeGroups` 写 `groups` JSONArray，并把 `group` 写为第一个分组或空串。`cleanEmoji` trim 后超过 16 个 UTF-16 单元截断到 16。`parseEmojis` 对 null/空/非法 JSON 返回空 `LinkedHashMap`，对 JSON 对象的字符串值 trim，丢弃空键和空值。`encodeEmojis` 输出 JSON 对象（键值均用清洗后的字符串）。`pruneEmojis` 只保留键在 `activeGroups` 中且值非空的项。`displayLabel` 有表情时返回 `表情 + " " + 分组名`，否则仅分组名；`displayGroups` 用 `" · "` 拼接各 `displayLabel`，空列表返回空串。

- [ ] **Step 4: 运行校验确认通过**

Run 同 Step 2，再执行 `java -cp /tmp/magicbox-group-store-check:/home/sorc/.m2/repository/org/json/json/20230227/json-20230227.jar com.magicbox.webview.ServerGroupStoreCheck`。
Expected: `ServerGroupStoreCheck passed`。

---

### Task 2: ServerProfile 与 ServerCatalog 支持多分组

**Files:**
- Modify: `app/src/main/java/com/magicbox/webview/ServerProfile.java`
- Modify: `app/src/main/java/com/magicbox/webview/ServerCatalog.java`
- Test: `tools/ServerCatalogCheck.java`

**Interfaces:**
- Consumes: `ServerGroupStore.normalizeGroups` 可复用，但不强制。
- Produces: `ServerProfile.groups` 为 `final List<String>`；`ServerCatalog.groups/hasGroup/hasGrouped/hasUngrouped/isFilterAvailable/filter/quickSearch` 全部按多分组工作，签名不变。

- [ ] **Step 1: 更新 `ServerCatalogCheck` 为多分组断言**

把测试辅助方法改为接收可变分组并写入 `profile.groups`：

```java
private static ServerProfile p(String id, String name, String url, boolean fav,
        long opened, int count, String... groups) {
    ServerProfile profile = new ServerProfile(id, name, url, false, 30L, 0);
    profile.favorite = fav;
    profile.groups.addAll(Arrays.asList(groups));
    profile.lastOpenedAt = opened;
    profile.openCount = count;
    return profile;
}
```

测试数据：`a` 分组 `"工作","运维"`；`b` 无分组；`c` 分组 `"Home","工作"`；`d` 分组 `"home"`；`e` 无分组。断言改为：

```java
check(ServerCatalog.groups(all).equals(Arrays.asList("工作", "运维", "Home", "home")),
        "groups first appearance");
check(ServerCatalog.hasGroup(all, "工作") && ServerCatalog.hasGroup(all, "运维")
        && !ServerCatalog.hasGroup(all, "运维2"), "multi group membership");
check(ServerCatalog.hasGrouped(all) && ServerCatalog.hasUngrouped(all)
        && ServerCatalog.showsUngroupedFilter(all), "grouped and ungrouped");
check(ids(ServerCatalog.filter(all, "", ServerCatalog.Filter.GROUP, "工作"))
        .equals(Arrays.asList("a", "c")), "group filter includes all members");
check(ids(ServerCatalog.filter(all, "", ServerCatalog.Filter.GROUP, "运维"))
        .equals(Arrays.asList("a")), "second group filter");
check(ids(ServerCatalog.filter(all, "", ServerCatalog.Filter.ALL, ""))
        .equals(Arrays.asList("a", "b", "c", "d", "e")), "all has each once");
check(ids(ServerCatalog.filter(all, "运维", ServerCatalog.Filter.ALL, ""))
        .equals(Arrays.asList("a")), "search matches any group");
check(ids(ServerCatalog.filter(all, "home", ServerCatalog.Filter.ALL, ""))
        .equals(Arrays.asList("c", "d")), "search any group case insensitive");
check(ids(ServerCatalog.filter(all, "工作", ServerCatalog.Filter.GROUP, "工作"))
        .equals(Arrays.asList("a", "c")), "search and multi group filter");
```

保留原有 normalize、displayUrl、reserved、COMMON/RECENT 排序、quickSearch、新 profile 默认值检查；默认值改为 `fresh.groups.isEmpty()`，去掉 `fresh.group` 断言。

- [ ] **Step 2: 运行校验确认先失败**

Run:
```bash
javac -d /tmp/magicbox-catalog-check -sourcepath app/src/main/java:tools tools/ServerCatalogCheck.java
```
Expected: 编译失败，`ServerProfile.group` 不存在或 `groups` 不存在。

- [ ] **Step 3: 实现多分组模型与目录逻辑**

`ServerProfile`：删除 `String group = "";`，增加 `final List<String> groups = new ArrayList<>();` 并导入 `java.util.ArrayList`/`java.util.List`。`ServerCatalog`：`groups` 遍历每个 profile 的 `groups` 中每个分组，清洗、跳过空串、按首次出现去重；`hasGroup`、`hasGrouped`、`hasUngrouped`、`matchesFilter` 的 GROUP/UNGROUPED、`matches` 的分组搜索都遍历列表。GROUP 筛选要求任一元素精确等于目标组名（区分大小写）；`matches` 对每个分组名调用 `contains`。其他筛选和排序不变。

- [ ] **Step 4: 运行校验确认通过**

Run Step 2 编译后执行 `java -cp /tmp/magicbox-catalog-check com.magicbox.webview.ServerCatalogCheck`。
Expected: `ServerCatalogCheck passed`。

---

### Task 3: BackupConfig 加入分组表情键

**Files:**
- Modify: `app/src/main/java/com/magicbox/webview/BackupConfig.java`
- Test: `tools/BackupConfigCheck.java`

**Interfaces:**
- Produces: `"server_group_emojis"` 成为白名单字符串键；备份/恢复保留该键，非法 JSON 值被拒绝。

- [ ] **Step 1: 更新校验**

在 `prefs` 中加入：

```java
prefs.put("server_group_emojis", "{\"工作\":\"😀\"}");
```

增加断言：

```java
check(parsed.get("server_group_emojis").equals(prefs.get("server_group_emojis")),
        "roundtrip group emojis");
check(BackupConfig.whitelistKeys().size() == 15, "whitelist size");
check(BackupConfig.whitelistKeys().contains("server_group_emojis"),
        "whitelist group emojis");
expectReject("{\"format\":\"magicbox-backup\",\"version\":1,\"preferences\":"
        + "{\"server_group_emojis\":\"not json\"}}", "emojis non json");
expectReject("{\"format\":\"magicbox-backup\",\"version\":1,\"preferences\":"
        + "{\"server_group_emojis\":\"[]\"}}", "emojis non object");
expectReject("{\"format\":\"magicbox-backup\",\"version\":1,\"preferences\":"
        + "{\"server_group_emojis\":\"{\\\"工作\\\":1}\"}}", "emojis non string value");
```

- [ ] **Step 2: 运行校验确认先失败**

Run:
```bash
javac -d /tmp/magicbox-backup-check -sourcepath app/src/main/java:tools \
  -cp /home/sorc/.m2/repository/org/json/json/20230227/json-20230227.jar \
  tools/BackupConfigCheck.java
```
Expected: 编译通过但运行时 `roundtrip group emojis` 或 `whitelist size` 断言失败。

- [ ] **Step 3: 实现**

在 `STRING_KEYS` 和 `WHITELIST_KEYS` 都加入 `"server_group_emojis"`。在 `parseBackup` 对字符串键做 JSON 校验的位置，为 `server_group_emojis` 增加：`new JSONObject((String) value)` 且遍历所有键的值必须 `instanceof String`，否则抛 `IllegalArgumentException("invalid value for " + key)`。其他逻辑不变。

- [ ] **Step 4: 运行校验确认通过**

Run Step 2 编译后执行：
```bash
java -cp /tmp/magicbox-backup-check:/home/sorc/.m2/repository/org/json/json/20230227/json-20230227.jar \
  com.magicbox.webview.BackupConfigCheck
```
Expected: `BackupConfigCheck passed`。

---

### Task 4: MainActivity 持久化、筛选标签、服务行与快速切换卡片

**Files:**
- Modify: `app/src/main/java/com/magicbox/webview/MainActivity.java`
- Modify: `app/src/main/res/layout/item_server_center_row.xml`
- Modify: `app/src/main/res/values/strings.xml`

**Interfaces:**
- Consumes: `ServerGroupStore.readGroups/writeGroups/parseEmojis/encodeEmojis/pruneEmojis/displayLabel/displayGroups`、`ServerProfile.groups`、`ServerCatalog.groups`。
- Produces: 新增常量 `KEY_SERVER_GROUP_EMOJIS`、字段 `groupEmojis`、方法 `saveGroupEmojis()`；服务中心行根背景按选中切换为 `bg_server_card_current`；`centerRowGroup` 显示全部分组标签。

- [ ] **Step 1: 修改布局与文案**

`item_server_center_row.xml` 在 URL 行下方增加：

```xml
<TextView
    android:id="@+id/centerRowGroup"
    style="@style/MagicBoxTag"
    android:layout_width="wrap_content"
    android:layout_height="wrap_content"
    android:layout_marginTop="4dp" />
```

`strings.xml` 保留并新增：将 `server_group_label` 之后准备 Task 5 用的文案一并加入（`server_group_label` 改为 `分组（可多选）`；新增 `server_group_multi_helper` = `勾选所属分组，可多选；表情显示在筛选标签和服务标签中`、`server_group_emoji_label` = `表情（可选）`、`server_group_emoji_hint` = `😀`）。Task 4 只使用已有 `server_ungrouped`。

- [ ] **Step 2: 修改 MainActivity 读写**

增加 `KEY_SERVER_GROUP_EMOJIS = "server_group_emojis"` 和 `private final Map<String, String> groupEmojis = new LinkedHashMap<>();`。`loadServerProfiles()` 开头把 `prefs.getString(KEY_SERVER_GROUP_EMOJIS, "")` 解析到 `groupEmojis`；加载 profile 时把 `profile.group = ...` 改为 `profile.groups.clear(); profile.groups.addAll(ServerGroupStore.readGroups(item));`；方法末尾在 `saveProfiles()` 后调用 `saveGroupEmojis()`。`saveProfiles()` 中 `item.put("group", ...)` 改为 `ServerGroupStore.writeGroups(item, profile.groups)`。

实现 `saveGroupEmojis()`：用 `ServerGroupStore.pruneEmojis(groupEmojis, ServerCatalog.groups(profiles))` 得到结果，替换 `groupEmojis` 内容，并 `prefs.edit().putString(KEY_SERVER_GROUP_EMOJIS, ServerGroupStore.encodeEmojis(groupEmojis)).apply()`。在 `deleteServer` 保存 profile 后调用它。

- [ ] **Step 3: 修改展示与蓝框**

- `renderServerFilterChips` 的分组 chip 标签改为 `ServerGroupStore.displayLabel(group, groupEmojis)`，选中判断仍按原始组名。
- `CenterViewHolder` 增加 `groupView = row.findViewById(R.id.centerRowGroup)`；`bind` 设置 `groupView.setText(ServerGroupStore.displayGroups(profile.groups, groupEmojis))`，空串时设为 `getString(R.string.server_ungrouped)`；并设置 `itemView.setBackgroundResource(profile.id.equals(selectedProfileId) ? R.drawable.bg_server_card_current : R.drawable.bg_server_row)`。
- `QuickSwitchAdapter.ServiceViewHolder.bind` 用 `ServerGroupStore.displayGroups(profile.groups, groupEmojis)` 生成标签，空串回退“未分组”，再走现有 `highlight(...)`。
- 编辑弹窗在 Task 5 完成前保留单分组 Spinner，但所有 `profile.group` 引用临时改为 `profile.groups` 的首元素/单元素操作，保证本任务可编译且旧数据不被清空：读取初始组用 `profile.groups.isEmpty() ? "" : profile.groups.get(0)`；新增/保存时先 `profile.groups.clear()`，选中非空组再 `add`。

- [ ] **Step 4: 运行纯 Java 校验并构建**

Run 三个校验（ServerCatalogCheck、ServerGroupStoreCheck、BackupConfigCheck）并执行：
```bash
ANDROID_HOME=/tmp/android-sdk /home/sorc/tools/gradle-8.7/bin/gradle assembleDebug
```
Expected: 校验全部 passed，`BUILD SUCCESSFUL`。

---

### Task 5: 编辑服务多选分组与新建分组表情输入

**Files:**
- Modify: `app/src/main/java/com/magicbox/webview/MainActivity.java`
- Modify: `app/src/main/res/layout/dialog_edit_server.xml`
- Modify: `app/src/main/res/layout/dialog_new_group.xml`
- Create: `app/src/main/res/layout/item_server_group_option.xml`
- Modify: `app/src/main/java/com/magicbox/webview/ServerProfile.java`（删除临时 `group` 字段，如已删除则跳过）

**Interfaces:**
- Consumes: `ServerGroupStore.cleanEmoji`、`saveGroupEmojis()`、Task 4 的 `groupEmojis`。
- Produces: `ServerGroupRow`（`String group`、`CheckBox checkBox`、`EditText emojiInput`）；`NewGroupListener.onGroupResolved(String group, String emoji)`；`showNewGroupDialog(List<String> existingGroups, NewGroupListener listener)` 替换旧 Spinner 版本。

- [ ] **Step 1: 替换编辑弹窗布局**

`dialog_edit_server.xml` 删除 `serverGroupSpinner`，在 `server_group_label` 下增加：

```xml
<LinearLayout
    android:id="@+id/serverGroupList"
    android:layout_width="match_parent"
    android:layout_height="wrap_content"
    android:layout_marginTop="6dp"
    android:orientation="vertical" />

<TextView
    style="@style/MagicBoxHelper"
    android:layout_width="match_parent"
    android:layout_height="wrap_content"
    android:layout_marginTop="6dp"
    android:text="@string/server_group_multi_helper" />

<Button
    android:id="@+id/addNewGroupButton"
    style="@style/MagicBoxButtonSecondary"
    android:layout_width="wrap_content"
    android:layout_height="40dp"
    android:layout_marginTop="8dp"
    android:text="@string/server_group_new" />
```

新建 `item_server_group_option.xml`：横向 `LinearLayout`，包含 `CheckBox`（`serverGroupCheck`，无文字）、`EditText`（`serverGroupEmoji`，`style="@style/MagicBoxInput"`，宽 56dp、高 40dp、`maxLength="16"`、`singleLine="true"`、`gravity="center"`、`hint="@string/server_group_emoji_hint"`）和 `TextView`（`serverGroupName`，`layout_weight="1"`、`marginStart="8dp"`）。`dialog_new_group.xml` 在名称输入下增加 `server_group_emoji_label` 和 `newGroupEmojiInput`（`style="@style/MagicBoxInput"`，`maxLength="16"`，`singleLine="true"`，hint 同前）。

- [ ] **Step 2: 实现多选分组行与新建分组回调**

在 `MainActivity` 增加内部类/接口：

```java
private static final class ServerGroupRow {
    final String group;
    final CheckBox checkBox;
    final EditText emojiInput;
    ServerGroupRow(String group, CheckBox checkBox, EditText emojiInput) { ... }
}

private interface NewGroupListener {
    void onGroupResolved(String group, String emoji);
}
```

实现 `addServerGroupRow(LinearLayout list, List<ServerGroupRow> rows, String group, boolean checked, String emoji)`：inflate `item_server_group_option`，设置名称、勾选状态、表情文本，`checkBox.setContentDescription(group)`，加入 `list` 与 `rows`。`showEditServerDialog` 用 `List<ServerGroupRow>` 构建所有 `ServerCatalog.groups(profiles)`，编辑已有服务时按 `profile.groups` 勾选；`addNewGroupButton` 调用 `showNewGroupDialog(currentGroupNames, listener)`。`showNewGroupDialog` 使用 `newGroupEmojiInput`，保存时校验 `ServerCatalog.resolveNewGroup(raw, existingGroups)`；非法则按原逻辑 Toast 并关闭/保留，空名则关闭；合法后 `String emoji = ServerGroupStore.cleanEmoji(emojiInput.getText().toString())` 并回调。回调中按忽略大小写查找已有行：已有行则直接勾选该行，emoji 非空时再覆盖其输入框；没有已有行则新建行并默认勾选；不再操作 Spinner。

- [ ] **Step 3: 保存时提交分组和表情**

保存点击时校验名称/URL 后：遍历 `rows`，把 `row.checkBox.isChecked()` 的组名按行顺序收集到 `selectedGroups`，同时把每行清洗后的表情写入新建的 `draftEmojis`（包含未勾选的新建行也没关系，后续会裁剪）。新建 profile 用 `created.groups.addAll(selectedGroups)`；编辑 profile 用 `profile.groups.clear(); profile.groups.addAll(selectedGroups);`。将 `groupEmojis` 替换为 `draftEmojis` 后，在现有保存/刷新分支之后调用 `saveGroupEmojis()`。取消按钮、关闭弹窗与新建分组取消都不修改 `profile.groups` 或 `groupEmojis`。

移除 Task 4 临时单分组 Spinner 代码中不再使用的变量和导入；保留名称/URL/会话/滚动/删除逻辑不变。

- [ ] **Step 4: 验证**

运行 Task 4 的三个纯 Java 校验及：
```bash
ANDROID_HOME=/tmp/android-sdk /home/sorc/tools/gradle-8.7/bin/gradle assembleDebug
```
Expected: 校验全部 passed，`BUILD SUCCESSFUL`。另人工检查 diff：所有 `profile.group` 引用已清除，`ServerProfile` 无 `String group` 字段。

---

### Task 6: 版本文档与 Release APK

**Files:**
- Modify: `app/build.gradle`
- Modify: `CHANGELOG.md`
- Modify: `README.md`
- Create: `build/MagicBox-v1.1.10.apk`

- [ ] **Step 1: 升级版本并更新文档**

`app/build.gradle`：`versionCode 11` → `12`，`versionName "1.1.9"` → `"1.1.10"`。`CHANGELOG.md` 顶部新增：

```md
### v1.1.10  2026-12-27
服务支持多分组、分组表情与服务中心选中蓝框
1. 服务支持同时属于多个分组，编辑弹窗改为勾选分组，新建分组可配置可选表情
2. 分组表情展示在筛选标签、服务中心服务行和快速切换卡片
3. 服务中心当前选中的服务使用蓝色边框标识
4. 服务分组存储兼容旧版单分组数据，备份新增分组表情配置
```

`README.md` Features 中把单 group 描述改为多分组，并补充分组表情、编辑多选、服务中心当前蓝框；保留原有快速切换/服务中心其他描述。

- [ ] **Step 2: 最终校验与 release 构建**

Run:
```bash
for c in ServerCatalogCheck ServerGroupStoreCheck BackupConfigCheck; do :; done
javac -d /tmp/magicbox-catalog-check -sourcepath app/src/main/java:tools tools/ServerCatalogCheck.java \
  && java -cp /tmp/magicbox-catalog-check com.magicbox.webview.ServerCatalogCheck
javac -d /tmp/magicbox-group-store-check -sourcepath app/src/main/java:tools \
  -cp /home/sorc/.m2/repository/org/json/json/20230227/json-20230227.jar tools/ServerGroupStoreCheck.java \
  && java -cp /tmp/magicbox-group-store-check:/home/sorc/.m2/repository/org/json/json/20230227/json-20230227.jar \
     com.magicbox.webview.ServerGroupStoreCheck
javac -d /tmp/magicbox-backup-check -sourcepath app/src/main/java:tools \
  -cp /home/sorc/.m2/repository/org/json/json/20230227/json-20230227.jar tools/BackupConfigCheck.java \
  && java -cp /tmp/magicbox-backup-check:/home/sorc/.m2/repository/org/json/json/20230227/json-20230227.jar \
     com.magicbox.webview.BackupConfigCheck
ANDROID_HOME=/tmp/android-sdk /home/sorc/tools/gradle-8.7/bin/gradle assembleRelease
cp app/build/outputs/apk/release/app-release.apk build/MagicBox-v1.1.10.apk
ls -l build/MagicBox-v1.1.10.apk
```
Expected: 三个校验打印 passed，`BUILD SUCCESSFUL`，APK 文件存在且非空。

- [ ] **Step 3: 真机验收清单**

安装 `build/MagicBox-v1.1.10.apk` 后验证：服务中心当前行蓝色边框且“当前”徽标保留；编辑服务可勾选多个分组并正确回显；新建分组填写/不填写表情；筛选 chip、服务中心行、快速切换卡片显示表情，多组用 `·` 连接；多组服务在每个所属分组筛选下出现；取消编辑/取消新建分组不改变分组和表情；旧版单分组数据与旧备份恢复后仍可用；表情在亮/暗主题下正常。
