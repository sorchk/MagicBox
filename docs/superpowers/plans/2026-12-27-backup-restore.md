# 设置中的备份与恢复 Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 在设置弹窗中加入“备份与恢复”入口，用系统文件选择器导出/恢复应用配置 JSON（服务列表、选中项、主题、键盘面板设置）。

**Architecture:** 纯 Java 的 `BackupConfig` 负责白名单、JSON 生成与校验；`MainActivity` 负责新增弹窗、SAF 文件读写、覆盖确认和恢复后重建界面/WebView。应用锁的 `magicbox_app_lock` 与 WebView 数据完全不参与。

**Tech Stack:** Android 原生 Java 17、`SharedPreferences`、`org.json`、SAF（`ACTION_CREATE_DOCUMENT` / `ACTION_OPEN_DOCUMENT`）。

**Spec:** `docs/superpowers/specs/2026-12-27-backup-restore-design.md`

## Global Constraints

- minSdk 26，compileSdk 35，targetSdk 34，Java 17；不新增依赖、不申请存储权限。
- 备份白名单固定：`server_profiles`、`selected_server_id`、`theme_mode`、`key_panel_columns_0..2`、`key_panel_rows_0..2`、`key_panel_order_0..2`、`key_panel_opacity`、`key_panel_handle_center_dp`。
- 文件格式固定：`{"format":"magicbox-backup","version":1,"createdAt":<ms>,"preferences":{...}}`；上限 256 KiB。
- 非法文件不写入任何配置；恢复前必须确认；未知字段（含应用锁键）忽略。
- 中文文案，沿用现有弹窗样式。
- 检查命令用主机上的 org.json：`JSON_JAR=/home/sorc/.m2/repository/org/json/json/20230227/json-20230227.jar`。

## Review Focus

- 备份文件里带 `magicbox_app_lock` 相关键（手工编辑或未来版本）：恢复必须忽略它们，现有应用锁不变。
- 恢复后主题/键盘面板/服务选择器与恢复前不同：界面和当前 WebView 刷新正确，不残留旧页面或旧服务。
- 导出或导入时用户取消系统选择器、或 URI 打不开：不弹错误覆盖确认，不写入配置。
- 恢复的 `theme_mode` 是非法值（如 `bogus`）：按现有 `getThemeMode()` 归一为跟随系统，不崩溃。
- 恢复的 `server_profiles` 是空数组或所有条目无效：清空服务列表、不加载页面、选择器显示“添加服务”。

---

### Task 1: BackupConfig 与纯 Java 检查

**Files:**
- Create: `app/src/main/java/com/magicbox/webview/BackupConfig.java`
- Create: `tools/BackupConfigCheck.java`

**Interfaces:**
- Consumes: 无
- Produces:
  - `BackupConfig.FORMAT = "magicbox-backup"`、`BackupConfig.VERSION = 1`、`BackupConfig.MAX_BYTES = 256 * 1024`
  - `static List<String> BackupConfig.whitelistKeys()`
  - `static String BackupConfig.createBackup(Map<String, ?> allPrefs, long createdAt)`
  - `static Map<String, Object> BackupConfig.parseBackup(String text)`
  - `static String BackupConfig.suggestedFileName(long epochMillis)`

- [ ] **Step 1: 写 `tools/BackupConfigCheck.java`**

`package com.magicbox.webview`，`main` 最后打印 `BackupConfigCheck passed`。检查：

```java
Map<String, Object> prefs = new LinkedHashMap<>();
prefs.put("server_profiles", "[{\"id\":\"a\",\"name\":\"n\",\"url\":\"https://a.test/\"}]");
prefs.put("selected_server_id", "a");
prefs.put("theme_mode", "dark");
prefs.put("key_panel_opacity", 80);
prefs.put("key_panel_handle_center_dp", 240);
prefs.put("password_hash", "secret");
prefs.put("fingerprint_enabled", true);
String text = BackupConfig.createBackup(prefs, 1798340000000L);
JSONObject doc = new JSONObject(text);
check("magicbox-backup".equals(doc.getString("format")), "format");
check(doc.getInt("version") == 1, "version");
check(doc.getLong("createdAt") == 1798340000000L, "createdAt");
JSONObject savedPrefs = doc.getJSONObject("preferences");
check(!savedPrefs.has("password_hash"), "app lock string key excluded");
check(!savedPrefs.has("fingerprint_enabled"), "app lock bool key excluded");
Map<String, Object> parsed = BackupConfig.parseBackup(text);
check(parsed.get("server_profiles").equals(prefs.get("server_profiles")), "roundtrip profiles");
check(parsed.get("theme_mode").equals("dark"), "roundtrip theme");
check(parsed.get("key_panel_opacity").equals(80), "roundtrip int");
check(BackupConfig.whitelistKeys().size() == 14, "whitelist size");
```

再检查拒绝：`null`/空串/`"{"`/format 不符/`version=2`/`preferences` 非对象/`theme_mode` 为数字/`key_panel_opacity` 为字符串/`key_panel_opacity` 非整数或超出 int/`server_profiles` 非 JSON 数组/文本超过 `MAX_BYTES`（重复拼接字符串构造超长 JSON）；传入 `server_profiles` 为 `"[]"` 合法。未知键 `prefs.put("unknown", "x")` 不出现在 `parsed`。`suggestedFileName(0L)` 匹配 `^magicbox-backup-\d{8}-\d{6}\.json$`。

- [ ] **Step 2: 编译运行确认失败**

Run: `javac -d /tmp/magicbox-backup-check -cp "$JSON_JAR" -sourcepath app/src/main/java:tools tools/BackupConfigCheck.java`（先 `rm -rf /tmp/magicbox-backup-check && mkdir -p /tmp/magicbox-backup-check`）
Expected: 编译失败，提示找不到 `BackupConfig`。

- [ ] **Step 3: 实现 `BackupConfig`**

用 `org.json.JSONObject`/`JSONArray`。白名单 14 键，字符串键：`server_profiles`、`selected_server_id`、`theme_mode`、`key_panel_order_0..2`；整数键：`key_panel_columns_0..2`、`key_panel_rows_0..2`、`key_panel_opacity`、`key_panel_handle_center_dp`。

- `createBackup`：`allPrefs` 为 null 抛 `IllegalArgumentException`；按白名单顺序取值，字符串键要求 `String`、整数键要求 `Integer`，类型不符的键跳过；`preferences` 允许为空对象。
- `parseBackup`：UTF-8 字节数超过 `MAX_BYTES` 或 JSON 解析失败抛 `IllegalArgumentException`；`format` 必须等于 `FORMAT`，`version` 必须是整数值 1（字符串/小数拒绝）；`preferences` 必须是 `JSONObject`；只遍历白名单键，存在则校验类型（字符串键必须 `String`；整数键必须整数值且落在 int 范围），`server_profiles` 必须能被 `new JSONArray(value)` 解析；未知键忽略；缺失键不放入结果。返回 `LinkedHashMap<String, Object>`。
- `suggestedFileName`：`SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US)` 按默认时区格式化，前缀 `magicbox-backup-`、后缀 `.json`。

- [ ] **Step 4: 运行检查确认通过**

Run: `javac -d /tmp/magicbox-backup-check -cp "$JSON_JAR" -sourcepath app/src/main/java:tools tools/BackupConfigCheck.java && java -cp "/tmp/magicbox-backup-check:$JSON_JAR" com.magicbox.webview.BackupConfigCheck`
Expected: `BackupConfigCheck passed`

- [ ] **Step 5: Commit**

```bash
git add app/src/main/java/com/magicbox/webview/BackupConfig.java tools/BackupConfigCheck.java
git commit -m "feat: add backup config codec"
```

---

### Task 2: 设置入口、备份弹窗与导出流程

**Files:**
- Modify: `app/src/main/res/values/strings.xml`
- Modify: `app/src/main/res/layout/dialog_settings.xml`
- Create: `app/src/main/res/layout/dialog_backup_restore.xml`
- Modify: `app/src/main/java/com/magicbox/webview/MainActivity.java`

**Interfaces:**
- Consumes: `BackupConfig.createBackup(Map<String, ?>, long)`、`BackupConfig.suggestedFileName(long)`、`BackupConfig.MAX_BYTES`
- Produces:
  - `MainActivity.BACKUP_EXPORT_REQUEST_CODE = 1003`、`MainActivity.BACKUP_IMPORT_REQUEST_CODE = 1004`
  - `private void showBackupRestoreDialog()`
  - `private void startExportBackup()` / `private void startRestoreBackup()`
  - `private void handleBackupExport(Uri uri)` / `private void handleBackupImport(Uri uri)`
  - `private String backupFileName()`

- [ ] **Step 1: 加字符串资源**

添加到 `strings.xml`：`backup_restore_entry`（备份与恢复）、`backup_restore_title`（备份与恢复）、`backup_restore_subtitle`（备份服务列表、主题和键盘面板设置；不包含应用锁和网页登录状态。）、`backup_export`（导出备份）、`backup_restore_import`（恢复备份）、`backup_export_success`（备份已导出）、`backup_export_failed`（导出备份失败）、`backup_restore_invalid`（无法恢复：备份文件无效）、`backup_restore_read_failed`（无法读取备份文件）、`backup_restore_confirm`（恢复备份会覆盖当前的服务列表、选中服务和设置，确定继续吗？）、`backup_restore_confirm_button`（恢复）、`backup_restore_success`（备份已恢复）。

- [ ] **Step 2: 加布局与设置入口**

`dialog_settings.xml` 在 `keyboardSettingsButton` 与 `closeSettingsButton` 之间加：

```xml
<Button
    android:id="@+id/backupRestoreButton"
    style="@style/MagicBoxButtonSecondary"
    android:layout_width="match_parent"
    android:layout_height="40dp"
    android:layout_marginTop="12dp"
    android:text="@string/backup_restore_entry" />
```

新建 `dialog_backup_restore.xml`，沿用 `dialog_settings.xml` 的 ScrollView/LinearLayout/标题/说明结构与 `MagicBoxButtonSecondary` 按钮：`backupExportButton`、`backupRestoreImportButton`、`closeBackupRestoreButton`。

`showSettingsDialog()` 中找到 `backupRestoreButton`，点击调用 `showBackupRestoreDialog()`。

- [ ] **Step 3: 实现弹窗和导出**

`showBackupRestoreDialog()` 用 `createStyledDialog(R.layout.dialog_backup_restore)`；导出按钮：`dialog.dismiss(); startExportBackup();`；恢复按钮：`dialog.dismiss(); startRestoreBackup();`；关闭按钮 dismiss。

`startExportBackup()`：`Intent(Intent.ACTION_CREATE_DOCUMENT)`，`CATEGORY_OPENABLE`，`setType("application/json")`，`putExtra(Intent.EXTRA_TITLE, backupFileName())`；`beginKeyPanelSystemModal()` 后 `startActivityForResult(..., BACKUP_EXPORT_REQUEST_CODE)`；`RuntimeException` 时 `endKeyPanelSystemModal()` 并 toast `backup_export_failed`。

`handleBackupExport(Uri uri)`：用 `getContentResolver().openOutputStream(uri, "wt")` 写入 `BackupConfig.createBackup(prefs.getAll(), System.currentTimeMillis()).getBytes(UTF_8)`；成功 toast `backup_export_success`，捕获 `IOException | IllegalArgumentException | SecurityException` toast `backup_export_failed`。

`onActivityResult` 开头先处理两个备份请求码：`endKeyPanelSystemModal()`；`resultCode == RESULT_OK && data != null && data.getData() != null` 才调用对应 handler；然后 return。原有 `FILE_CHOOSER_REQUEST_CODE` 分支保持不变。

- [ ] **Step 4: 构建验证**

Run: `ANDROID_HOME=/tmp/android-sdk /home/sorc/tools/gradle-8.7/bin/gradle --console=plain assembleDebug`
Expected: `BUILD SUCCESSFUL`

- [ ] **Step 5: Commit**

```bash
git add app/src/main/res/values/strings.xml app/src/main/res/layout/dialog_settings.xml app/src/main/res/layout/dialog_backup_restore.xml app/src/main/java/com/magicbox/webview/MainActivity.java
git commit -m "feat: add backup export dialog"
```

---

### Task 3: 恢复流程与刷新

**Files:**
- Modify: `app/src/main/java/com/magicbox/webview/MainActivity.java`

**Interfaces:**
- Consumes: Task 1 的 `BackupConfig.parseBackup(String)` / `whitelistKeys()`、Task 2 的请求码与 `startRestoreBackup()`/`handleBackupImport(Uri)`
- Produces: `private void applyBackup(Map<String, Object> values)`

- [ ] **Step 1: 实现 `handleBackupImport(Uri uri)`**

读取 URI 时最多读 `MAX_BYTES + 1` 字节，超过上限按无效文件处理；UTF-8 解码后 `BackupConfig.parseBackup`；`IOException | SecurityException` toast `backup_restore_read_failed`，`IllegalArgumentException` toast `backup_restore_invalid`。校验通过后用 `createStyledDialog(R.layout.dialog_confirm_delete)` 弹确认框：`confirmDeleteMessage` 设为 `backup_restore_confirm`，`cancelDeleteButton` 文字 `server_cancel`，`confirmDeleteButton` 文字 `backup_restore_confirm_button`；取消 dismiss；确认则 `applyBackup(values)`、dismiss、toast `backup_restore_success`。

- [ ] **Step 2: 实现 `applyBackup`**

顺序固定：

1. 记录 `boolean darkBefore = appliedDarkTheme;`
2. 复制 `profileWebViews.keySet()` 后逐个 `releaseWebView(id)`，销毁全部 WebView 并清理空闲记录。
3. `SharedPreferences.Editor editor = prefs.edit();` 先 `remove` 全部 `BackupConfig.whitelistKeys()`，再按值类型 `putString`/`putInt` 写入 `values` 中所有键，`editor.apply()`。
4. `loadServerProfiles(); updateServerSelector();`
5. 若 `isDarkForMode(getThemeMode()) != darkBefore` 调 `applyThemeInPlace()`；否则调 `applyKeyPanelSettings(); refreshKeyPanelAvailability();`
6. `ServerProfile selected = getSelectedProfile();` 非空则 `showProfile(selected, true)`，否则 `activeWebView = null; updateServerSelector(); refreshKeyPanelAvailability();`
7. `scheduleNextIdleExpiry(SystemClock.elapsedRealtime());`

- [ ] **Step 3: 恢复路径静态检查**

Run: `grep -n "BACKUP_IMPORT_REQUEST_CODE\|handleBackupImport\|applyBackup\|backup_restore" app/src/main/java/com/magicbox/webview/MainActivity.java`
Expected: 导出/导入分支、确认弹窗、`applyBackup` 的调用链都在。

- [ ] **Step 4: 全量检查与构建**

Run: 重新编译运行 `tools/BackupConfigCheck.java` 与全部已有 `*Check.java`（含 `AppLockCredentialsCheck`、`AppLockGracePolicyCheck`、`DownloadPolicyCheck`、`KeyPanelCatalogCheck`、`KeyPanelHandlePositionCheck`、`KeyPanelInputCheck`、`KeyPanelPageModelCheck`、`KeyPanelSettingsCheck`、`KeyPanelStateCheck`、`PageScrollModeCheck`、`ServerOrderCheck`、`SessionIdleTimeoutCheck`），再运行 `ANDROID_HOME=/tmp/android-sdk /home/sorc/tools/gradle-8.7/bin/gradle --console=plain assembleDebug`。
Expected: 所有检查打印 passed，构建 `BUILD SUCCESSFUL`。

- [ ] **Step 5: Commit**

```bash
git add app/src/main/java/com/magicbox/webview/MainActivity.java
git commit -m "feat: restore backup and refresh app state"
```
