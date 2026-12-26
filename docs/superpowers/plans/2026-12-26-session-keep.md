# 会话保持 Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 按服务器开启“会话保持”，切换服务器与切换主题时保留页面和长连接。

**Architecture:** 单个 Activity 持有多个 WebView，装入 `FrameLayout` 容器，按当前服务器显示/隐藏；未开启会话保持的页面在切走时销毁。主题切换在同一 Activity 内重新膨胀壳界面并重新挂载 WebView，避免 `recreate()`。

**Tech Stack:** Android 原生 Java（无 AndroidX），`SharedPreferences` + JSON 持久化，`WebView`。

**Spec:** `docs/superpowers/specs/2026-12-26-session-keep-design.md`

## Global Constraints

- 不使用 AndroidX 或第三方依赖。
- minSdk 26，compileSdk 35，Java 17。
- 中文界面文案，沿用现有样式。
- 不改变 KeepAliveService。

## Review Focus

- 切到未开启会话保持的服务器时，旧页面必须被销毁，不能泄漏 WebView。
- 开启会话保持的服务器在主题切换后仍显示原页面，且没有重复挂载。
- 删除当前服务器后，剩余列表为空时界面回到“添加服务器”状态，容器里不残留 WebView。
- 编辑当前服务器地址后必须加载新地址，不保留旧会话。
- 旧版本保存的服务器 JSON 没有 `keepSession` 字段时按关闭处理。

---

### Task 1: 服务器模型、持久化与编辑界面

**Files:**
- Modify: `app/src/main/java/com/magicbox/webview/MainActivity.java`
- Modify: `app/src/main/res/layout/dialog_edit_server.xml`
- Modify: `app/src/main/res/values/strings.xml`

**Interfaces:**
- Consumes: 现有 `ServerProfile`、`loadServerProfiles()`、`saveProfiles()`、`showEditServerDialog()`。
- Produces: `ServerProfile.keepSession`（boolean），JSON 键 `keepSession`；布局控件 `R.id.keepSessionCheckbox`；文案 `R.string.server_keep_session`、`R.string.server_keep_session_helper`。

- [ ] **Step 1:** 在 `strings.xml` 添加“会话保持”和说明文案“切换服务器时保留页面，SSH 等长连接不会断开”。
- [ ] **Step 2:** 在 `dialog_edit_server.xml` 地址说明下方添加 `CheckBox`（id `keepSessionCheckbox`，默认不勾选），样式与现有输入项一致（`buttonTint`、`textColor` 使用主题属性）。
- [ ] **Step 3:** `ServerProfile` 增加 `boolean keepSession` 字段与构造参数；`loadServerProfiles` 读取 `item.optBoolean("keepSession", false)`；`saveProfiles` 写入 `keepSession`。
- [ ] **Step 4:** `showEditServerDialog` 中读取复选框状态并保存；新建与编辑路径都把 `keepSession` 传给 `ServerProfile`。
- [ ] **Step 5:** 编译验证：用本机 `aapt2` + `javac` 工具链构建 debug APK 通过（见 Task 4 命令）。

### Task 2: 多 WebView 会话管理

**Files:**
- Modify: `app/src/main/java/com/magicbox/webview/MainActivity.java`
- Modify: `app/src/main/res/layout/activity_main.xml`

**Interfaces:**
- Consumes: Task 1 的 `keepSession`；现有 `configureWebView()`、`selectServer()`、`deleteServer()`、`connectToSelectedProfile()`、`handleBackPressed()`、`onSaveInstanceState()`、`onDestroy()`。
- Produces: `FrameLayout webViewContainer`；字段 `Map<String, WebView> profileWebViews`、`WebView activeWebView`；方法 `createWebView()`、`showProfile(ServerProfile, boolean forceReload)`、`releaseWebView(String profileId)`、`attachWebView(WebView)`、`reattachWebViews()`。

- [ ] **Step 1:** `activity_main.xml` 用 `FrameLayout`（id `webViewContainer`，weight 1）替换原 `WebView`。
- [ ] **Step 2:** `MainActivity` 去掉单个 `webView` 字段，改为 `webViewContainer`、`profileWebViews`（`LinkedHashMap`）、`activeWebView`；`configureWebView(WebView view)` 改为按实例配置 WebViewClient/WebChromeClient/设置。
- [ ] **Step 3:** 实现 `createWebView()`（`new WebView(this)` + `configureWebView` + 主题背景）、`attachWebView(WebView)`（先移除旧父节点再加到容器）、`releaseWebView(String)`（移除、`stopLoading`、`destroy`，若为当前则清空 `activeWebView`）。
- [ ] **Step 4:** 实现 `showProfile(ServerProfile, boolean)`：目标不存在则创建并 `loadUrl`；目标存在且 `forceReload` 才 `loadUrl`；旧活动 WebView 若其服务器未开启会话保持则销毁，否则隐藏；最后显示目标并更新 `selectedProfileId`、选择器、保存配置。
- [ ] **Step 5:** 改造调用点：
  - `onCreate` 恢复流程改为先确定当前服务器，`restoreWebState` 在创建的当前 WebView 上恢复，失败则 `showProfile(selected, true)`。
  - `selectServer` → `showProfile(profile, false)`；`connectToSelectedProfile` → `showProfile(selected, true)`。
  - `showEditServerDialog` 保存时：新建调 `showProfile(created, false)`；编辑时按设计处理 URL 变化、`keepSession` 关闭（当前保留页面不立即销毁，非当前立即销毁）。
  - `deleteServer` 释放对应 WebView，删除当前服务器时切到剩余第一个或清空。
  - `handleBackPressed`、`onResume`、`onSaveInstanceState`、`onDestroy` 改用 `activeWebView` / 全部 WebView。
- [ ] **Step 6:** 编译验证通过。

### Task 3: 主题切换原地换肤

**Files:**
- Modify: `app/src/main/java/com/magicbox/webview/MainActivity.java`

**Interfaces:**
- Consumes: Task 2 的 `profileWebViews`、`activeWebView`、`webViewContainer`。
- Produces: `bindShellViews()`、`applyThemeInPlace()`。

- [ ] **Step 1:** 把 `onCreate` 里查找控件、设置监听、`applySystemBarAppearance()` 抽成 `bindShellViews()`。
- [ ] **Step 2:** 实现 `applyThemeInPlace()`：从当前容器摘除所有 WebView → `setTheme` 新主题 → `setContentView(R.layout.activity_main)` → `bindShellViews()` → `reattachWebViews()`（重新加入容器、按 `selectedProfileId` 设置可见性、恢复 `activeWebView`、更新背景色）→ `updateServerSelector()`。
- [ ] **Step 3:** `setThemeMode` 中有效深浅变化改为调用 `applyThemeInPlace()`；`onConfigurationChanged` 的跟随系统深浅变化同样调用它，删除 `recreate()` 调用。
- [ ] **Step 4:** 编译验证通过。

### Task 4: 构建验证与文档

**Files:**
- Modify: `README.md`

**Interfaces:**
- Consumes: 上述所有改动。

- [ ] **Step 1:** 用现有 `/tmp` 工具链构建 APK，确认 `javac`、`aapt2`、`d8` 无错误（工具链：`/tmp/android-build-tools-35/android-15`、`/tmp/android-platform-35/android-35/android.jar`）。
- [ ] **Step 2:** 更新 README 的功能与限制说明（会话保持开关、主题切换不丢会话、进程被杀仍需重连）。
- [ ] **Step 3:** 自查 Review Focus 的 5 条边界在代码路径中的处理。
