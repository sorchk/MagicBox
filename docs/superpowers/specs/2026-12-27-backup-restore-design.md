# 设置中的备份与恢复设计（2026-12-27）

## 意图

用户希望把 MagicBox 的应用配置备份成文件，并在需要时从文件恢复，方便重装、
换机或误删后找回服务地址和个性化设置。已确认备份范围为**只含应用配置**：
服务列表、当前选中服务、主题和键盘面板设置；不包含应用锁和网页数据。

## 目标

- 设置弹窗增加“备份与恢复”入口，打开独立弹窗，包含“导出备份”“恢复备份”
  和“关闭”三个按钮。
- 导出：通过系统文件选择器创建 JSON 文件，建议文件名
  `magicbox-backup-yyyyMMdd-HHmmss.json`；成功后提示保存位置/成功，失败提示原因。
- 恢复：通过系统文件选择器选择备份文件；校验格式、版本和字段类型，确认覆盖后
  用备份内容替换当前的应用配置，并刷新界面和当前页面；失败时不改动任何现有
  配置。
- 备份内容固定为以下白名单键的原始值：
  - `server_profiles`、`selected_server_id`、`theme_mode`
  - `key_panel_columns_0`、`key_panel_columns_1`、`key_panel_columns_2`
  - `key_panel_rows_0`、`key_panel_rows_1`、`key_panel_rows_2`
  - `key_panel_order_0`、`key_panel_order_1`、`key_panel_order_2`
  - `key_panel_opacity`、`key_panel_handle_center_dp`

## 非目标

- 不备份或恢复应用锁（密码/图形密码哈希、指纹开关、后台锁定宽限）。
- 不备份或恢复 WebView 的 Cookie、本地存储、缓存、当前页面地址和会话保持状态。
- 不做云同步、自动定时备份、加密或备份合并；恢复是整体覆盖。
- 不提供按项勾选恢复，不改变服务列表、主题、键盘设置本身的功能和格式。

## 约束

- minSdk 26，compileSdk 35，Java 17；不新增依赖，不申请存储权限。
- 使用系统存储访问框架（SAF，`ACTION_CREATE_DOCUMENT` /
  `ACTION_OPEN_DOCUMENT`），备份文件由用户选择位置。
- 中文界面，沿用现有弹窗样式和 `MagicBoxButtonSecondary` 按钮风格。
- 备份文件大小上限 256 KiB；超过上限、不是合法 JSON、格式标识或版本不符、
  白名单字段类型不对时整个文件拒绝，不写入部分配置。
- 恢复只写入白名单键；未知字段（包括应用锁相关键）一律忽略，不写入。
- 导出/恢复流程结束后恢复对话框和键盘面板的模态状态；与现有文件选择器和
  onActivityResult 请求码不冲突。

## 方案

### 可选方案

1. **SAF 选择文件 + JSON 文本**（采用）。
   - 不需要存储权限；用户自己选择备份位置和文件；文件可复制到其他设备；
     JSON 便于人工查看和后续扩展版本号。
   - 代价：需要处理系统选择器的回调、用户取消和文件读写异常。
2. 固定写入应用外部目录或 Downloads。
   - 少一次系统选择器交互。
   - 用户不容易找到文件，Android 版本间存储权限和路径差异大，不采用。
3. 剪贴板文本备份。
   - 实现最简单。
   - 长文本容易丢失或被截断，也不像“备份文件”，不采用。

### 备份文件格式

```json
{
  "format": "magicbox-backup",
  "version": 1,
  "createdAt": 1798340000000,
  "preferences": {
    "server_profiles": "[...]",
    "selected_server_id": "abc",
    "theme_mode": "dark",
    "key_panel_opacity": 80,
    "key_panel_handle_center_dp": 240,
    "key_panel_columns_0": 10,
    "key_panel_rows_0": 1,
    "key_panel_order_0": "[\"ctrl\",\"alt\"]"
  }
}
```

- `format` 必须是 `"magicbox-backup"`，`version` 必须是整数 `1`。
- `createdAt` 是导出时的毫秒时间戳，恢复时不使用。
- `preferences` 中只认可白名单键。字符串键要求是 JSON 字符串，整数键要求是
  32 位整数；`server_profiles` 还要求其字符串本身能解析为 JSON 数组（数组内
  非法条目仍由现有 `loadServerProfiles` 归一化/跳过）。
- 备份里缺失的白名单键在恢复时按“键不存在”处理，使用应用默认值。

### 界面

- `dialog_settings.xml` 在“键盘设置”按钮下方、关闭按钮上方增加
  `backupRestoreButton`，文字“备份与恢复”，样式与键盘设置按钮相同。
- 新布局 `dialog_backup_restore.xml`：标题“备份与恢复”，说明
  “备份服务列表、主题和键盘面板设置；不包含应用锁和网页登录状态。”，
  依次是“导出备份”“恢复备份”“关闭”按钮。
- 导出建议文件名使用当前时间生成 `magicbox-backup-yyyyMMdd-HHmmss.json`，
  MIME 类型 `application/json`。
- 恢复选定文件后弹出确认框（复用 `dialog_confirm_delete.xml`），说明将覆盖
  当前服务列表、选中服务和设置；用户确认后才写入并刷新。

### 恢复流程

1. 读取所选 URI 内容（上限 256 KiB），解析并校验备份文件，得到白名单配置。
2. 校验失败：提示“无法恢复：备份文件无效”或读取失败提示，配置不变。
3. 校验通过：弹出覆盖确认；取消则不做任何改动。
4. 确认后：
   - 保存当前选中服务状态，销毁所有已创建的 WebView 页面并清理空闲计时记录；
   - 清除现有全部白名单键，再写入备份中的白名单值（不存在的键保持缺失，
     使用默认值）；
   - 调用 `loadServerProfiles()`、`updateServerSelector()` 重建服务列表；
   - 若主题深浅状态发生变化，调用 `applyThemeInPlace()` 原地换肤；否则直接
     重新应用键盘面板设置；
   - 若恢复后存在选中的服务，调用 `showProfile(selected, true)` 重新加载页面；
     否则 `activeWebView = null` 并刷新选择器/键盘面板状态；
   - 重新调度空闲过期检查。
5. 提示“备份已恢复”。

### 代码结构

- 新增纯 Java 的 `BackupConfig`：白名单、`createBackup(Map<String, ?> allPrefs, long createdAt)`
  和 `parseBackup(String text)`；使用 `org.json`，不依赖 Android API。
  返回值只包含通过校验的白名单键。
- `MainActivity.showSettingsDialog()` 绑定新入口；`showBackupRestoreDialog()`
  打开备份弹窗；导出/恢复用两个独立请求码在 `onActivityResult` 中处理，读写
  URI 用 `ContentResolver`；恢复写入与刷新放在私有方法中。
- 新增字符串资源集中放在 `strings.xml`。

## 验证

- 新增 `tools/BackupConfigCheck.java`，用纯 Java 检查：白名单筛选（不泄露应用锁
  键）、导出可再次解析、格式/版本/JSON/字段类型/超大文件/服务列表非数组均被
  拒绝、缺失键按缺失处理、未知键忽略；以主机上的
  `org/json/json/20230227/json-20230227.jar` 编译运行。
- 运行现有全部 `tools/*Check.java` 检查。
- `gradle assembleDebug` 构建通过。
- 当前环境没有真机或模拟器，系统文件选择器的实际交互由用户在手机上确认。
