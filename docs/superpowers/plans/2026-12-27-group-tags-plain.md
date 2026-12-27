# 服务分组标签化与彻底移除表情实施计划

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 把编辑服务弹窗的分组选择改成可横向换行的纯文字多选标签，并从展示、编辑、存储、备份与文档中彻底移除分组表情。

**Architecture:** 数据层只保留 `ServerGroupStore` 的多分组清洗/读写；`BackupConfig` 删除 `server_group_emojis` 白名单并继续忽略旧备份中的未知键。UI 层新增无第三方依赖的 `FlowLayout` 承载分组标签，复用现有 `MagicBoxFilterChip` 样式和 `bg_filter_chip*` 背景；`MainActivity` 删除表情字段、读写和编辑逻辑，仅保留纯文字标签与新增分组流程。

**Tech Stack:** Java 17、Android minSdk 26 / targetSdk 35、Gradle 8.7、AGP 8.6.1、org.json 20230227（仅宿主校验用）。

**Spec:** `docs/superpowers/specs/2026-12-27-group-tags-plain-design.md`

## Global Constraints

- 当前在 `dev` 分支且工作区有大量未提交的并发改动（含 v1.1.11 的快速切换布局）；只改本计划涉及的文件，不覆盖无关改动，不执行 `git commit` 或 `git push`。
- 不引入任何新依赖（包括 Material / Flexbox）。
- 保留多分组存储格式、`ServerCatalog` 的分组过滤/搜索、服务中心服务行的当前选中蓝框、快速切换当前服务蓝框。
- 旧备份里带 `server_group_emojis`（无论合法 JSON 还是非法值）都必须被忽略，不能导致导入失败；导出的备份不再含该键。
- 保留“新建分组”入口与 `ServerCatalog.resolveNewGroup` 的保留名校验、20 字符上限、忽略大小写复用已有分组行为。
- 构建命令统一使用 `ANDROID_HOME=/tmp/android-sdk /home/sorc/tools/gradle-8.7/bin/gradle --console=plain ...`。
- 宿主 JSON 校验类路径：`/home/sorc/.m2/repository/org/json/json/20230227/json-20230227.jar`。
- 版本从 `1.1.12`（versionCode 14）升到 `1.1.13`（versionCode 15），构建签名 release APK 到 `build/MagicBox-v1.1.13.apk`（并发会话已占用 `1.1.12`）。

## Review Focus

1. **标签换行与尺寸**：分组很多、分组名较长、只有一个标签、没有标签时，标签能按宽度自动换行且不重叠、不被裁切；在所有设备宽度下都应位于弹窗内容区内。
2. **多选交互**：点击未选中标签选中、再点取消；取消全部后保存得到未分组；保存按标签顺序写入 `groups`；新建名称命中已有分组（忽略大小写）时只选中已有标签，不产生重复标签。
3. **数据与备份兼容**：旧多分组数据可继续读写；旧备份中的合法/非法 `server_group_emojis` 被忽略且其他字段仍导入；导出白名单变为 14 项且不含该键。
4. **彻底移除表情**：服务中心行、筛选标签、快速切换卡片、编辑弹窗、新建分组弹窗均不再显示或输入表情；应用代码不再读写表情存储（仅保留一处历史偏好键清理），无残留资源引用。
5. **回归保护**：服务当前蓝框逻辑、v1.1.11 快速切换布局、筛选/搜索行为保持不变。

## File Structure

- Modify `app/src/main/java/com/magicbox/webview/ServerGroupStore.java` — 只保留多分组清洗、读取、写入。
- Modify `tools/ServerGroupStoreCheck.java` — 删除表情断言，保留多分组断言。
- Modify `app/src/main/java/com/magicbox/webview/BackupConfig.java` — 白名单移除 `server_group_emojis` 并删除其校验分支。
- Modify `tools/BackupConfigCheck.java` — 验证导出排除与旧备份忽略。
- Create `app/src/main/java/com/magicbox/webview/FlowLayout.java` — 自动换行标签容器。
- Modify `app/src/main/java/com/magicbox/webview/MainActivity.java` — 标签式多选、删除表情相关常量/字段/读写/展示/编辑逻辑，清理历史表情偏好键。
- Modify `app/src/main/res/layout/dialog_edit_server.xml` — 分组容器改为 `FlowLayout`，更新提示文案。
- Modify `app/src/main/res/layout/dialog_new_group.xml` — 删除表情输入视图。
- Delete `app/src/main/res/layout/item_server_group_option.xml` — 旧复选框/表情行布局不再使用。
- Modify `app/src/main/res/values/strings.xml` — 删除表情字符串，更新多选提示。
- Modify `app/build.gradle`、`CHANGELOG.md`、`README.md` — 版本号、变更记录、使用说明。

### Task 1: 清理分组表情数据层与备份

**Files:**
- Modify: `tools/BackupConfigCheck.java:13-86`
- Modify: `app/src/main/java/com/magicbox/webview/BackupConfig.java:11,23-30,42-57,130-141`
- Modify: `tools/ServerGroupStoreCheck.java:1-66`
- Modify: `app/src/main/java/com/magicbox/webview/ServerGroupStore.java:1-185`

**Interfaces:**
- Consumes: `ServerGroupStore.normalizeGroups(List<String>)`、`readGroups(JSONObject)`、`writeGroups(JSONObject, List<String>)`；`BackupConfig.whitelistKeys()`、`createBackup(Map<String, ?>, long)`、`parseBackup(String)`。
- Produces: `ServerGroupStore` 不再包含任何表情相关方法/常量；`BackupConfig.whitelistKeys()` 返回 14 项且不含 `server_group_emojis`。

- [ ] **Step 1: 先更新备份校验的预期行为**

修改 `tools/BackupConfigCheck.java`：

1. 保留第 19 行输入 `prefs.put("server_group_emojis", "{\"工作\":\"😀\"}");`，用于验证导出会排除它。
2. 在导出断言（第 30-32 行）后加入：

```java
check(!savedPrefs.has("server_group_emojis"), "group emoji key excluded");
```

3. 删除第 40-44 行中 roundtrip 表情断言与 whitelist 包含断言，改为：

```java
check(BackupConfig.whitelistKeys().size() == 14, "whitelist size");
check(!BackupConfig.whitelistKeys().contains("server_group_emojis"),
        "whitelist group emojis");
```

4. 删除第 67-86 行的表情拒绝/接受断言，替换为旧备份忽略断言：

```java
Map<String, Object> legacyBackup = BackupConfig.parseBackup(
        "{\"format\":\"magicbox-backup\",\"version\":1,\"preferences\":{"
                + "\"server_group_emojis\":\"{\\\"工作\\\":\\\"😀\\\"}\","
                + "\"theme_mode\":\"dark\"}}");
check(!legacyBackup.containsKey("server_group_emojis"), "legacy emoji key ignored");
check("dark".equals(legacyBackup.get("theme_mode")), "legacy backup keeps other prefs");
Map<String, Object> invalidLegacyBackup = BackupConfig.parseBackup(
        "{\"format\":\"magicbox-backup\",\"version\":1,\"preferences\":{"
                + "\"server_group_emojis\":\"not json\"}}");
check(invalidLegacyBackup.isEmpty(), "legacy invalid emoji key ignored");
```

5. 先运行一次备份校验，确认它在旧实现上失败：

```bash
javac -d /tmp/magicbox-backup-check -sourcepath app/src/main/java:tools \
  -cp /home/sorc/.m2/repository/org/json/json/20230227/json-20230227.jar \
  tools/BackupConfigCheck.java && \
java -cp /tmp/magicbox-backup-check:/home/sorc/.m2/repository/org/json/json/20230227/json-20230227.jar \
  com.magicbox.webview.BackupConfigCheck
```

预期：`AssertionError: check failed: whitelist size`（或导出仍含 `server_group_emojis` 的断言失败）。

- [ ] **Step 2: 修改 `BackupConfig` 移除备份键**

在 `app/src/main/java/com/magicbox/webview/BackupConfig.java`：

1. 删除未再使用的 `import java.util.Iterator;`。
2. 从 `STRING_KEYS` 和 `WHITELIST_KEYS` 中删除 `"server_group_emojis"`，使 `WHITELIST_KEYS` 正好为 14 项。
3. 删除 `parseBackup` 中 `else if ("server_group_emojis".equals(key)) { ... }` 整段，只保留 `server_profiles` 的 `new JSONArray((String) value)` 校验。
4. 确认未知键因不在白名单中而被跳过，不再抛出异常。

- [ ] **Step 3: 删除 `ServerGroupStore` 的表情能力并更新校验**

1. 修改 `tools/ServerGroupStoreCheck.java`：删除 `import java.util.Map;` 以及旧版表情断言（原第 28-64 行），保留第 11-26 行的旧单分组迁移、多分组清洗/写入断言。
2. 修改 `app/src/main/java/com/magicbox/webview/ServerGroupStore.java`：
   - 类注释改为 `/** 服务多分组的数据清洗、迁移与编码辅助。 */`。
   - 删除 `MAX_EMOJI_LENGTH` 以及 `cleanEmoji`、`parseEmojis`、`encodeEmojis`、`pruneEmojis`、`displayLabel`、`displayGroups` 方法。
   - 删除 `Iterator`、`LinkedHashMap`、`Map` 等不再使用的 import；保留 `normalizeGroups`、`readGroups`、`writeGroups` 实现不变。

- [ ] **Step 4: 运行数据层校验**

```bash
javac -d /tmp/magicbox-backup-check -sourcepath app/src/main/java:tools \
  -cp /home/sorc/.m2/repository/org/json/json/20230227/json-20230227.jar \
  tools/BackupConfigCheck.java && \
java -cp /tmp/magicbox-backup-check:/home/sorc/.m2/repository/org/json/json/20230227/json-20230227.jar \
  com.magicbox.webview.BackupConfigCheck

javac -d /tmp/magicbox-group-store-check -sourcepath app/src/main/java:tools \
  -cp /home/sorc/.m2/repository/org/json/json/20230227/json-20230227.jar \
  tools/ServerGroupStoreCheck.java && \
java -cp /tmp/magicbox-group-store-check:/home/sorc/.m2/repository/org/json/json/20230227/json-20230227.jar \
  com.magicbox.webview.ServerGroupStoreCheck
```

预期：`BackupConfigCheck passed`、`ServerGroupStoreCheck passed`，退出码均为 0。

### Task 2: 编辑弹窗标签式多选与 UI 层移除表情

**Files:**
- Create: `app/src/main/java/com/magicbox/webview/FlowLayout.java`
- Modify: `app/src/main/java/com/magicbox/webview/MainActivity.java`
- Modify: `app/src/main/res/layout/dialog_edit_server.xml:97-117`
- Modify: `app/src/main/res/layout/dialog_new_group.xml:28-43`
- Delete: `app/src/main/res/layout/item_server_group_option.xml`
- Modify: `app/src/main/res/values/strings.xml:95-104`

**Interfaces:**
- Consumes: `ServerCatalog.cleanGroup`、`ServerCatalog.groups`、`ServerCatalog.resolveNewGroup`、`ServerGroupStore.normalizeGroups`、既有 `R.style.MagicBoxFilterChip`、`R.drawable.bg_filter_chip`、`R.drawable.bg_filter_chip_selected`、既有主题色解析方法。
- Produces: `FlowLayout`（`public final class FlowLayout extends ViewGroup`，支持 addView 默认布局参数）；编辑弹窗 `serverGroupList` 为 `FlowLayout`；`NewGroupListener.onGroupResolved(String group)`；界面不再引用分组表情资源或方法。

- [ ] **Step 1: 新建 `FlowLayout` 自动换行容器**

创建 `app/src/main/java/com/magicbox/webview/FlowLayout.java`，要求：

```java
package com.magicbox.webview;

import android.content.Context;
import android.util.AttributeSet;
import android.view.View;
import android.view.ViewGroup;

/** 按可用宽度自动换行的标签容器。 */
public final class FlowLayout extends ViewGroup {
    // 默认横/纵间距 8dp；提供 setSpacing(int horizontalSpacing, int verticalSpacing) 便于调整
    // 三个构造器，最终委托到 AttributeSet + defStyleAttr；读取 density 设默认间距
    // 重写 generateDefaultLayoutParams / generateLayoutParams(AttributeSet) /
    // generateLayoutParams(LayoutParams) / checkLayoutParams
    // onMeasure: 跳过 GONE 子视图；measureChild 后按可用内容宽度累加；
    //   当前行已有子视图且 lineWidth + horizontalSpacing + childWidth > available 时换行；
    //   行宽取最大值，总高加上行高与 verticalSpacing；含 padding；
    //   resolveSizeAndState 设置最终尺寸
    // onLayout: 按同样规则逐行定位子视图，尊重 padding，跳过 GONE
}
```

实现要点：

1. 间距以像素保存，默认 `Math.round(8 * density)`，并实现 `setSpacing` 后调用 `requestLayout()`。
2. 宽度模式为 `UNSPECIFIED` 时按无限可用宽度处理，避免测量崩溃。
3. 使用 `measureChild(child, widthMeasureSpec, heightMeasureSpec)`，使 `WRAP_CONTENT` 标签不超过父容器可用宽度。
4. `onLayout` 第一行从 `getPaddingTop()` 开始，X 从 `getPaddingLeft()` 开始，换行时 `y += lineHeight + verticalSpacing`。
5. 支持 `ViewGroup.LayoutParams`（标签添加时使用 `WRAP_CONTENT` 宽、32dp 高）。

- [ ] **Step 2: 更新编辑/新建分组布局与资源**

1. `dialog_edit_server.xml`：把 `<LinearLayout android:id="@+id/serverGroupList" ... orientation="vertical">` 的开始标签换成：

```xml
<com.magicbox.webview.FlowLayout
    android:id="@+id/serverGroupList"
    android:layout_width="match_parent"
    android:layout_height="wrap_content"
    android:layout_marginTop="6dp" />
```

保持它后面的 helper、无分组提示、新建分组按钮的顺序与 id 不变。
2. 同一布局的 `server_group_multi_helper` 文案改为“点击分组标签选择，可多选；再次点击取消”。
3. `dialog_new_group.xml`：删除 `server_group_emoji_label` 和 `newGroupEmojiInput` 两个视图。
4. `strings.xml`：删除 `server_group_emoji_label`、`server_group_emoji_hint`、`server_group_emoji_content_description`，更新 `server_group_multi_helper` 为纯文字标签提示。
5. 删除 `app/src/main/res/layout/item_server_group_option.xml`。

- [ ] **Step 3: 修改 `MainActivity` 移除表情数据与展示**

在 `app/src/main/java/com/magicbox/webview/MainActivity.java`：

1. 删除 `KEY_SERVER_GROUP_EMOJIS` 常量、`groupEmojis` 字段、加载表情的代码、保存表情的方法、`saveGroupEmojis()` 调用、删除服务时清理表情的调用。
2. 服务中心服务行的分组文本改为纯文本：`TextUtils.join(" · ", ServerGroupStore.normalizeGroups(profile.groups))`；仍保留原有“空则未分组”和当前服务蓝框逻辑。
3. 筛选分组标签直接使用分组名 `group`（不再调用 `displayLabel`）。
4. 快速切换卡片的 `highlightGroups` 去掉表情查找和拼接，保持原有分组高亮/截断逻辑，仅使用纯分组名。
5. 在加载偏好设置处增加一次性历史偏好键清理（仅此处保留字面量）：若 `preferences.contains("server_group_emojis")`，执行 `preferences.edit().remove("server_group_emojis").apply()`。

- [ ] **Step 4: 改写编辑弹窗为可换行标签多选**

在 `MainActivity.java` 的编辑弹窗相关代码中：

1. 用 `TextView` 标签替代 `CheckBox + EditText` 行：每个标签应用 `new TextView(this, null, 0, R.style.MagicBoxFilterChip)`，文本为分组名，默认 32dp 高、`WRAP_CONTENT` 宽。
2. 新增样式辅助方法：根据 `tag.isSelected()` 设置背景为 `bg_filter_chip_selected` 或 `bg_filter_chip`，文字颜色取现有主题 accent / secondary 颜色解析结果。
3. 新标签的点击监听只切换 `isSelected()` 并刷新样式；不要引入复选框。
4. 编辑已有服务时，按 `ServerCatalog.groups(profiles)` 的顺序生成标签，`profile.groups` 中含该组则默认选中；无分组时只显示新建按钮。
5. 点击“新建分组”时，从当前标签列表收集现有分组名调用 `showNewGroupDialog`；回调 `onGroupResolved(String group)` 后，若已有同名标签（`resolveNewGroup` 返回的 canonical 名称）则将它置为选中并刷新样式，否则追加一个默认选中的新标签。
6. 保存编辑结果时，按标签顺序收集 `isSelected()` 的标签文本写入 `selectedGroups`，沿用现有 `profile.groups = ...` / 保存路径；删除所有 `groupEmojis`、`cleanEmoji`、`emojiInput`、`newGroupEmojiInput` 相关代码。
7. `NewGroupListener` 改为 `void onGroupResolved(String group)`；`showNewGroupDialog` 删除表情输入框和 `emoji` 参数，仍调用 `ServerCatalog.resolveNewGroup` 校验和复用大小写不同的已有组。
8. 删除旧 `ServerGroupRow` 内部类，替换为轻量的 `ServerGroupTag`（保存 `group` 与 `view`）。

- [ ] **Step 5: 清理残留引用并编译**

```bash
grep -R -n -E "groupEmojis|server_group_emojis|cleanEmoji|parseEmojis|encodeEmojis|pruneEmojis|displayLabel|displayGroups|newGroupEmoji|serverGroupEmoji|serverGroupCheck|item_server_group_option" \
  app/src/main/java app/src/main/res
```

预期：无匹配；唯一例外是 Step 3 中历史偏好键清理行的 `"server_group_emojis"`（需人工确认只有这一处）。

```bash
javac -d /tmp/magicbox-catalog-check -sourcepath app/src/main/java:tools tools/ServerCatalogCheck.java && \
java -cp /tmp/magicbox-catalog-check com.magicbox.webview.ServerCatalogCheck

ANDROID_HOME=/tmp/android-sdk /home/sorc/tools/gradle-8.7/bin/gradle --console=plain assembleDebug
```

预期：`ServerCatalogCheck passed`，`assembleDebug` 成功（`BUILD SUCCESSFUL`）。

### Task 3: 文档、版本与签名发布包

**Files:**
- Modify: `CHANGELOG.md` 顶部
- Modify: `README.md` Features 列表中的服务分组描述
- Modify: `app/build.gradle`（versionCode / versionName）
- Create: `build/MagicBox-v1.1.13.apk`（release 构建复制）

**Interfaces:**
- Consumes: 前两个任务完成后的源码与资源。
- Produces: 版本 `1.1.13` / versionCode `15`，签名 APK `build/MagicBox-v1.1.13.apk`，文档与校验全部通过。

- [ ] **Step 1: 更新 `CHANGELOG.md`**

在 `CHANGELOG.md` 顶部加入：

```md
### v1.1.13  2026-12-27
服务分组交互优化并移除分组表情
1. 服务编辑弹窗的分组选择改为可自动换行的纯文字标签，点击即可多选或取消。
2. 彻底移除分组表情的展示、编辑、存储和备份字段，旧备份中的该字段会被忽略。
3. 同步更新服务分组校验、说明文档和发布版本。
```

- [ ] **Step 2: 更新 `README.md`**

将 Features 中关于服务分组的条目更新为：编辑弹窗使用可自动换行的纯文字分组标签，已选分组默认高亮，点击标签选中/取消；分组表情已彻底移除，备份不再包含 `server_group_emojis`，但旧备份仍可正常导入。

- [ ] **Step 3: 升级版本号**

在 `app/build.gradle` 中将 `versionCode` 从 14 改为 15，`versionName` 从 `"1.1.12"` 改为 `"1.1.13"`。

- [ ] **Step 4: 完整校验并构建 release APK**

```bash
javac -d /tmp/magicbox-group-store-check -sourcepath app/src/main/java:tools \
  -cp /home/sorc/.m2/repository/org/json/json/20230227/json-20230227.jar \
  tools/ServerGroupStoreCheck.java && \
java -cp /tmp/magicbox-group-store-check:/home/sorc/.m2/repository/org/json/json/20230227/json-20230227.jar \
  com.magicbox.webview.ServerGroupStoreCheck

javac -d /tmp/magicbox-backup-check -sourcepath app/src/main/java:tools \
  -cp /home/sorc/.m2/repository/org/json/json/20230227/json-20230227.jar \
  tools/BackupConfigCheck.java && \
java -cp /tmp/magicbox-backup-check:/home/sorc/.m2/repository/org/json/json/20230227/json-20230227.jar \
  com.magicbox.webview.BackupConfigCheck

javac -d /tmp/magicbox-catalog-check -sourcepath app/src/main/java:tools tools/ServerCatalogCheck.java && \
java -cp /tmp/magicbox-catalog-check com.magicbox.webview.ServerCatalogCheck

ANDROID_HOME=/tmp/android-sdk /home/sorc/tools/gradle-8.7/bin/gradle --console=plain assembleRelease
cp app/build/outputs/apk/release/app-release.apk build/MagicBox-v1.1.13.apk
```

- [ ] **Step 5: 校验 APK 版本与签名**

```bash
/tmp/android-build-tools-35/android-15/aapt dump badging build/MagicBox-v1.1.13.apk | grep -E "package:|application-label:"
/tmp/android-build-tools-35/android-15/apksigner verify --verbose build/MagicBox-v1.1.13.apk
ls -l build/MagicBox-v1.1.13.apk
```

预期：package 行显示 `versionCode='15' versionName='1.1.13'`；`apksigner verify` 成功；APK 文件存在且非空。

## 手动验收步骤（真机）

1. 安装 `build/MagicBox-v1.1.13.apk`，打开服务管理 → 编辑某服务，确认分组区域是横向可换行纯文字标签，无复选框、无表情输入框；未选中灰框、选中蓝框/浅蓝底/蓝字。
2. 点击已选标签取消、再点击选中；保存后重新打开编辑弹窗，选中状态与保存顺序一致；取消全部保存后服务归入“未分组”。
3. 点击“新建分组”：输入已存在分组的大小写变体，确认弹窗关闭后已有标签被选中；输入新分组名后追加并默认选中新标签；输入保留名/空白/超长名仍按原规则拒绝。
4. 检查服务列表筛选标签、服务中心服务行、快速切换卡片均只显示分组名无表情；当前选中服务仍是蓝色边框。
5. 导出备份确认 JSON 的 `preferences` 不含 `server_group_emojis`；导入包含该键的旧备份成功且其他配置保留。
