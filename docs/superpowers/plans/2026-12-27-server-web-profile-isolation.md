# 服务级 WebView 数据隔离与清理 实现计划

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 让每个服务条目拥有独立的 WebView Profile（Cookie、缓存、localStorage/IndexedDB/Service Worker 等），在编辑服务页提供只清除该服务本地数据的入口，删除服务时清理其浏览器数据，并让系统下载携带发起页所属 Profile 的 Cookie。

**Architecture:** 用 `androidx.webkit` 的 `WebViewFeature.MULTI_PROFILE` 和 `WebViewCompat.setProfile` 按服务隔离；Profile 名由服务 ID 的 SHA-256 前 16 字节加代次组成，管理状态放在独立 `SharedPreferences`（`server_web_data`）。清除和删除都通过“释放页面 → 代次 +1 并持久化 → 删除旧 Profile”切换代次，旧 Profile 删不掉时由启动孤儿清理兜底。不支持多 Profile 时保持现有默认 Profile 行为。

**Tech Stack:** Java 17、Android minSdk 26 / compileSdk 35、`androidx.webkit:webkit:1.14.0`、Gradle 8.7（无 wrapper）、`tools/*Check.java` 纯 Java 检查脚本。

**Spec:** `docs/superpowers/specs/2026-12-27-server-web-profile-isolation-design.md`

**Global Constraints:**
- 全部沟通、注释、文档、提交信息使用中文；每个任务完成后单独提交，提交信息用中文。
- 只在当前隔离工作树 `/home/sorc/workspaces/MagicBox/.agents/worktrees/server-web-profile-isolation`（分支 `server-web-profile-isolation`，基线 `5ac618a`）工作；不要改动主工作区 `/home/sorc/workspaces/MagicBox` 里另一个会话的未提交改动，不要合并或推送。
- 基线代码的 `ServerProfile` 仍是单个 `String group`，没有 `groups` 列表；不要引入主线未提交的服务分组改动。
- 不新增第三方依赖。使用 `androidx.webkit` 1.14.0 已有 API；`ProfileStore.getOrCreateProfile/getProfile` 会阻止删除，禁止使用；不要启动时预创建 Profile。
- 是否支持多 Profile 只通过 `WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)` 判断。不支持时不调用任何 Profile API，编辑页不显示清除按钮，不清理旧默认数据，删除服务只删配置。
- 清除本地数据只依赖 `MULTI_PROFILE`，不要求 `DELETE_BROWSING_DATA`；`deleteBrowsingData` 只用于升级后清理一次旧默认 Profile。
- 页面绑定 Profile 必须在 `configureWebView` 最开头、任何设置/加载之前；`setProfile` 异常按页面降级到默认 Profile，只提示一次，不影响其他页面。
- 清除/删除顺序固定为：同步释放该服务所有页面（`releaseWebView`）→ 代次 +1 持久化 → 尝试删除旧 Profile（返回 false 或抛异常都只记日志，交给启动孤儿清理）。代次记录在服务删除后保留。
- WebView 数据不写入 JSON 备份，不修改 `BackupConfig` 白名单；`server_web_data` 是独立 prefs 文件。
- 纯 Java 逻辑用 `tools/*Check.java` 的 `main` + `check(boolean, String)` 风格自动检查；Android/WebView/UI 部分没有自动化测试框架，用编译检查加真机手工清单验证，不得把未执行的真机验证说成已通过。
- 构建环境：`ANDROID_HOME=/tmp/android-sdk /home/sorc/tools/gradle-8.7/bin/gradle`（无 wrapper；工作树没有 `keystore.properties`，只构建 debug 验证包）。
- 原 AGENTS 中 release 签名打包的硬性要求已在本次工作树的 AGENTS.md 中移除；不推送、不打 tag，除非用户之后明确要求。

**Review Focus:**
- 隔离与清理顺序：是否始终先释放本服务全部页面（包括会话保持保活的页面），再轮换代次，再删除旧 Profile；轮换代次是否在删除前同步落盘；删除失败是否不影响新 Profile 的隔离。
- 启动安全：孤儿清理是否在创建任何 WebView 之前、且在 `loadServerProfiles()` 之后执行；恢复备份是否先释放全部页面再做清理；是否只删除 `mb-` 前缀且不属于当前服务当前代次的名称；是否绝不碰默认 Profile。
- 降级语义：`setProfile` 失败是否只影响该页面当次使用默认 Profile（不全局关闭隔离、不清空其他页面、不重复弹提示）；下载 Cookie 是否按 WebView 实际所属 Profile 读取；不支持设备上清除按钮是否隐藏且不执行清理。
- 数据生命周期：删除服务后代次记录是否保留（同 ID 重新加入不复用旧 Profile 名）；修改名称/URL/分组不清理数据；清除当前服务会重载页面，清除非当前服务只释放其页面且不改变当前页面；清除后编辑弹窗保持打开且配置不变。
- UI 回归：新增服务不显示“本地数据”区域；复用 `dialog_confirm_delete.xml` 时标题/文案/按钮正确；删除确认文案同步更新；不破坏现有会话保持、分组、刷新、下载逻辑。
- 自动检查是否覆盖：名称格式与确定性、中文/空格/斜杠/超长 ID、代次递增与跨实例保留、孤儿过滤、清除后旧名进入孤儿且新名为当前名。

**自动检查与手工验证边界：** `ServerWebData` 的名称、代次、孤儿名单、默认清理标记用纯 Java `tools/ServerWebDataCheck.java` 验证；其余改动通过 `compileDebugJavaWithJavac` / `assembleDebug` 编译检查。设计文档中的 8 项真机验收（同网址双账号、清除当前/非当前服务、删除后重新加入、新服务为空、下载 Cookie、旧 WebView 降级、升级后旧默认数据清理一次）在 Task 6 生成 debug APK 后交付手工清单；当前无设备连接，不能宣称已真机验证。

---

### Task 1: 服务 Web 数据命名、代次与孤儿名单（纯 Java）

**Files:**
- Create: `app/src/main/java/com/magicbox/webview/ServerWebData.java`
- Create: `tools/ServerWebDataCheck.java`

**Interfaces:**
- `final class ServerWebData`，包内可见，不依赖 Android API。
- `interface Store { long getGeneration(String serverId); void putGeneration(String serverId, long generation); boolean isDefaultProfileCleared(); void markDefaultProfileCleared(); }`
- 静态工具：
  - `static String profileBaseName(String serverId)` → `mb-` + SHA-256 前 16 字节的小写十六进制（总长 35）。
  - `static String profileName(String serverId, long generation)` → 基名 + `-g` + 十进制代次。
  - `static List<String> orphanProfileNames(List<String> allProfileNames, Collection<String> activeProfileNames)` → 输入中所有以 `mb-` 开头且不在 active 集合里的名称，保留输入顺序；不修改入参。
- 实例方法：`ServerWebData(Store store)`、`long generation(String serverId)`（负数按 0 处理）、`String currentProfileName(String serverId)`、`String rotateGeneration(String serverId)`（返回旧名称，将代次 +1 写入 store；`Long.MAX_VALUE` 抛 `IllegalStateException`）、`boolean isDefaultProfileCleared()`、`void markDefaultProfileCleared()`。代次根据服务 ID 保存，不因服务删除而删除。

- [ ] 先创建 `tools/ServerWebDataCheck.java`，覆盖：
  - 同一 ID 的基名稳定且匹配 `mb-[0-9a-f]{32}`；不同 ID 不同；中文、空格、斜杠、5000 字符超长 ID 也都生成合法名称。
  - 新 ID 代次为 0，当前名是 `-g0`；`rotateGeneration` 返回旧名、代次变 1、当前名变 `-g1`；用同一 `Store` 重新创建 `ServerWebData` 后代次仍为 1 且当前名仍是 `-g1`（模拟删除服务后同 ID 重新加入不回到 g0）。
  - 负代次读取按 0 处理；`Long.MAX_VALUE` 轮换抛出 `IllegalStateException`。
  - 孤儿名单：`Default`、`default`、`mb-manual` 之外的当前名保留；旧代次名、其他服务旧名、无人引用的 `mb-...-g0` 被列出；当前服务名不在结果中。
  - 默认 Profile 清理标记初始为 false，标记后为 true。
  - 使用内存 `FakeStore implements ServerWebData.Store`，不依赖 Android。

- [ ] 运行失败测试（此时 `ServerWebData` 尚不存在）：
  ```bash
  cd /home/sorc/workspaces/MagicBox/.agents/worktrees/server-web-profile-isolation
  javac -d /tmp/mb-webdata-check app/src/main/java/com/magicbox/webview/ServerWebData.java tools/ServerWebDataCheck.java
  ```
  预期：编译失败并提示找不到 `ServerWebData` 符号。

- [ ] 实现 `ServerWebData.java`：SHA-256 用 `MessageDigest` + `StandardCharsets.UTF_8`，每字节用 `%02x` 小写输出；`profileName` 拒绝负代次；`rotateGeneration` 先计算旧名，再调用 `store.putGeneration(serverId, old + 1)`，最后返回旧名；`isDefaultProfileCleared/markDefaultProfileCleared` 直接转发 store。

- [ ] 运行检查并通过：
  ```bash
  javac -d /tmp/mb-webdata-check app/src/main/java/com/magicbox/webview/ServerWebData.java tools/ServerWebDataCheck.java
  java -cp /tmp/mb-webdata-check com.magicbox.webview.ServerWebDataCheck
  ```
  预期输出 `ServerWebDataCheck passed`。

- [ ] 提交：
  ```bash
  git add app/src/main/java/com/magicbox/webview/ServerWebData.java tools/ServerWebDataCheck.java
  git commit -m "feat: 增加服务级 WebView 数据命名与代次逻辑"
  ```

---

### Task 2: SharedPreferences 存储、启动清理与页面绑定

**Files:**
- Create: `app/src/main/java/com/magicbox/webview/ServerWebDataStore.java`
- Modify: `app/src/main/java/com/magicbox/webview/MainActivity.java`
- Modify: `app/src/main/res/values/strings.xml`

**Interfaces:**
- `final class ServerWebDataStore implements ServerWebData.Store`，`static final String PREFS_NAME = "server_web_data"`。
- 键：`generation:<serverId>` 存 `long`（默认 0），`default_profile_cleared` 存 `boolean`（默认 false）。`putGeneration` 用 `commit()`，失败记日志；`markDefaultProfileCleared` 用 `apply()`。
- `MainActivity` 新增字段 `ServerWebData serverWebData`、`boolean webProfileBindingWarningShown`，常量日志标签 `WEB_PROFILE_TAG = "MagicBoxProfile"`。
- 新增 `private boolean supportsMultiProfile()`：只返回 `WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)`。
- 新增 `private String activeServerWebProfileName(ServerProfile profile)`、`private List<String> activeServerWebProfileNames()`（遍历当前 `profiles` 调 `serverWebData.currentProfileName(id)`）。
- 新增 `private void cleanupOrphanProfiles()`、`private void clearLegacyDefaultProfileOnce()`、`private void bindWebProfile(WebView webView, ServerProfile profile)`。

- [ ] 创建 `ServerWebDataStore.java`，构造接收 `SharedPreferences` 并拒绝 null；使用 `android.content.SharedPreferences` 和 `android.util.Log`，实现 `ServerWebData.Store`。

- [ ] 在 `MainActivity.onCreate` 中，`prefs = getSharedPreferences(...)` 之后、`applySavedTheme()` 之前创建：
  ```java
  serverWebData = new ServerWebData(new ServerWebDataStore(
          getSharedPreferences(ServerWebDataStore.PREFS_NAME, MODE_PRIVATE)));
  ```
  在 `loadServerProfiles();` 之后、`updateServerSelector();` / `restoreWebState(...)` 之前调用：
  ```java
  cleanupOrphanProfiles();
  clearLegacyDefaultProfileOnce();
  ```
  这样清理发生在创建任何页面 WebView 之前，且 `profiles` 已加载出当前有效服务 ID。

- [ ] 实现 `cleanupOrphanProfiles()`：不支持则直接返回；`try` 中取 `ProfileStore.getInstance().getAllProfileNames()`，调用 `ServerWebData.orphanProfileNames(allNames, activeServerWebProfileNames())`，逐个 `ProfileStore.getInstance().deleteProfile(name)`；单条删除的 `RuntimeException` 记日志后继续下一条；外层 `RuntimeException` 也记日志返回，不崩溃。返回 false 忽略；不要删除非 `mb-` 名称。

- [ ] 实现 `clearLegacyDefaultProfileOnce()`：
  - 不支持 `MULTI_PROFILE` 或 `serverWebData.isDefaultProfileCleared()` 时返回。
  - 若 `WebViewFeature.isFeatureSupported(WebViewFeature.DELETE_BROWSING_DATA)`：`try { WebStorageCompat.deleteBrowsingData(WebStorage.getInstance(), () -> serverWebData.markDefaultProfileCleared()); return; } catch (RuntimeException error) { 记日志并继续降级 }`。
  - 否则（或上面抛异常后）`try { CookieManager.getInstance().removeAllCookies(null); WebStorage.getInstance().deleteAllData(); serverWebData.markDefaultProfileCleared(); } catch (RuntimeException error) { 记日志，不标记，下次启动重试 }`。
  - 需要新增 import：`android.webkit.WebStorage`、`androidx.webkit.WebStorageCompat` 等（若任务 3 之前未用 `ProfileStore`，此处一并导入）。

- [ ] 在 `configureWebView(WebView webView, ServerProfile profile)` 的第一行（`WebSettings settings = ...` 之前）调用 `bindWebProfile(webView, profile);`。实现 `bindWebProfile`：不支持时返回；尝试 `WebViewCompat.setProfile(webView, serverWebData.currentProfileName(profile.id))`；捕获 `RuntimeException` 后记日志，并仅当 `!webProfileBindingWarningShown` 时设为 true 并 `Toast.makeText(this, R.string.server_web_profile_binding_failed, Toast.LENGTH_LONG).show()`；不要修改任何全局隔离开关，也不要释放其他页面。

- [ ] 在 `applyBackup(Map<String, Object>)` 的 `loadServerProfiles();` 之后、`updateServerSelector();` 之前调用 `cleanupOrphanProfiles();`（此时前面已释放全部页面）。

- [ ] 在 `strings.xml` 增加：
  ```xml
  <string name="server_web_profile_binding_failed">该服务无法隔离数据，建议更新 Android System WebView</string>
  ```

- [ ] 重新编译并运行纯逻辑检查：
  ```bash
  ANDROID_HOME=/tmp/android-sdk /home/sorc/tools/gradle-8.7/bin/gradle --console=plain --offline compileDebugJavaWithJavac
  javac -d /tmp/mb-webdata-check app/src/main/java/com/magicbox/webview/ServerWebData.java tools/ServerWebDataCheck.java
  java -cp /tmp/mb-webdata-check com.magicbox.webview.ServerWebDataCheck
  ```
  预期：Gradle `BUILD SUCCESSFUL`，检查输出 `ServerWebDataCheck passed`。

- [ ] 提交：
  ```bash
  git add app/src/main/java/com/magicbox/webview/ServerWebDataStore.java \
    app/src/main/java/com/magicbox/webview/MainActivity.java \
    app/src/main/res/values/strings.xml
  git commit -m "feat: 为每个服务绑定独立 WebView Profile"
  ```

---

### Task 3: 系统下载使用发起页所属 Profile 的 Cookie

**Files:**
- Modify: `app/src/main/java/com/magicbox/webview/MainActivity.java`

**Interfaces:**
- 修改 `handleDownload(...)` 中的调用：`startSystemDownload(webView, url, userAgent, contentDisposition, mimeType);`。
- 修改 `startSystemDownload` 签名，首参增加 `WebView webView`。
- 新增 `private String downloadCookie(WebView webView, String url)`。

- [ ] 修改 `handleDownload` 与 `startSystemDownload` 的调用链，确保只从 `handleDownload` 的 `webView` 传入，不丢失发起页。检查 `startSystemDownload` 的所有调用点，不存在时不要留下旧签名重载。

- [ ] 在 `startSystemDownload` 中把 `String cookie = CookieManager.getInstance().getCookie(url);` 替换为 `String cookie = downloadCookie(webView, url);`。

- [ ] 实现 `downloadCookie`：
  - 若 `webView != null && supportsMultiProfile()`，`try` 中取 `androidx.webkit.Profile profile = WebViewCompat.getProfile(webView);`，非空则返回 `profile.getCookieManager().getCookie(url)`；捕获 `RuntimeException` 记日志并继续回退。
  - 其余情况返回 `CookieManager.getInstance().getCookie(url)`。
  - 注意 import `androidx.webkit.Profile` 与已有 `ServerProfile` 区分，必要时用全限定名。

- [ ] 编译检查：
  ```bash
  ANDROID_HOME=/tmp/android-sdk /home/sorc/tools/gradle-8.7/bin/gradle --console=plain --offline compileDebugJavaWithJavac
  ```
  预期 `BUILD SUCCESSFUL`。

- [ ] 提交：
  ```bash
  git add app/src/main/java/com/magicbox/webview/MainActivity.java
  git commit -m "fix: 系统下载使用发起页所属 Profile 的 Cookie"
  ```

---

### Task 4: 编辑服务页的“清除本地数据”区域、确认框与清除逻辑

**Files:**
- Modify: `app/src/main/res/layout/dialog_edit_server.xml`
- Modify: `app/src/main/res/values/strings.xml`
- Modify: `app/src/main/java/com/magicbox/webview/MainActivity.java`

**Interfaces:**
- 新增布局 ID：`localWebDataGroup`（整块，默认 `gone`）、`serverLocalDataHelper`、`clearServerDataButton`、`serverLocalDataUnsupported`。
- 新增字符串：
  - `server_local_data_title` = `本地数据`
  - `server_local_data_helper` = `只清除该服务的登录态、Cookie、缓存和网页数据，不影响其他服务`
  - `server_clear_local_data` = `清除本地数据`
  - `server_local_data_unsupported` = `当前系统 WebView 不支持按服务隔离数据，无法单独清除该服务的数据`
  - `server_clear_data_title` = `清除本地数据？`
  - `server_clear_data_message` = `将清空“%1$s”的登录态、Cookie、缓存和网页数据，且不影响其他服务。若该服务正在使用，页面会重新加载。`
  - `server_clear_data_confirm` = `清除`
  - `server_clear_data_done` = `已清除本地数据`
- MainActivity 新增 `private void discardServerWebData(ServerProfile profile)`、`private void clearServerWebData(ServerProfile profile)`、`private void showClearServerDataConfirmation(ServerProfile profile)`。

- [ ] 在 `dialog_edit_server.xml` 中 `sessionTimeoutGroup` 结束标签之后、底部按钮行之前插入 `localWebDataGroup`（垂直 LinearLayout，`visibility="gone"`，`marginTop="14dp"` 或沿用现有间距）：
  - `TextView` 标题 `server_local_data_title`，style `MagicBoxFieldLabel`；
  - `TextView` id `serverLocalDataHelper`，style `MagicBoxHelper`，`text="@string/server_local_data_helper"`；
  - `Button` id `clearServerDataButton`，style `MagicBoxButtonSecondary`，`layout_height="40dp"`，`layout_width="wrap_content"`，`marginTop="10dp"`，`text="@string/server_clear_local_data"`；
  - `TextView` id `serverLocalDataUnsupported`，style `MagicBoxHelper`，`text="@string/server_local_data_unsupported"`，默认 `visibility="gone"`。
  新增服务弹窗中整组保持 `gone`。

- [ ] 在 `MainActivity.showEditServerDialog` 的控件查找区补上上述 4 个 view。仅在 `profile != null` 时把 `localWebDataGroup` 设为 `VISIBLE`：`supportsMultiProfile()` 为 true 时 helper 与清除按钮 `VISIBLE`、unsupported `GONE`，并给按钮绑定 `showClearServerDataConfirmation(profile)`；不支持时 helper 与按钮 `GONE`、unsupported `VISIBLE`。新增服务（profile == null）不显示整组。

- [ ] 实现 `discardServerWebData(profile)`（放在 `releaseWebView` 附近）：
  ```java
  private void discardServerWebData(ServerProfile profile) {
      releaseWebView(profile.id);
      if (!supportsMultiProfile()) {
          return;
      }
      String previous = serverWebData.rotateGeneration(profile.id);
      try {
          ProfileStore.getInstance().deleteProfile(previous);
      } catch (RuntimeException error) {
          Log.w(WEB_PROFILE_TAG, "删除服务旧 WebView Profile 失败: " + previous, error);
      }
  }
  ```
  顺序必须是先 `releaseWebView`，再轮换并持久化代次，再尝试删旧 Profile；删除返回 false 或抛异常都不影响后续。

- [ ] 实现 `clearServerWebData(profile)`：调用 `discardServerWebData(profile)`；若 `profile.id.equals(selectedProfileId)` 则调用 `showProfile(profile, true)` 重新加载已保存 URL 的新 Profile 页面；否则调用 `scheduleNextIdleExpiry(SystemClock.elapsedRealtime())` 收尾，不触碰当前页面。

- [ ] 实现 `showClearServerDataConfirmation(profile)`：用 `createStyledDialog(R.layout.dialog_confirm_delete)`，取 `confirmDeleteTitle`、`confirmDeleteMessage`、`cancelDeleteButton`、`confirmDeleteButton`；设置标题 `server_clear_data_title`、消息 `getString(server_clear_data_message, profile.name)`、确认按钮文字 `server_clear_data_confirm`、取消文字 `server_cancel`；确认点击先 `clearServerWebData(profile)`，再 `confirm.dismiss()`，最后 Toast `server_clear_data_done`。不要关闭编辑服务弹窗，不要修改 profile 的 name/url/group/keepSession/pageScrollMode，不要调用 saveProfiles 之外的服务配置变更。

- [ ] 编译与纯检查：
  ```bash
  ANDROID_HOME=/tmp/android-sdk /home/sorc/tools/gradle-8.7/bin/gradle --console=plain --offline compileDebugJavaWithJavac
  java -cp /tmp/mb-webdata-check com.magicbox.webview.ServerWebDataCheck
  ```
  预期全部通过。

- [ ] 提交：
  ```bash
  git add app/src/main/res/layout/dialog_edit_server.xml \
    app/src/main/res/values/strings.xml \
    app/src/main/java/com/magicbox/webview/MainActivity.java
  git commit -m "feat: 编辑服务页支持清除该服务的本地数据"
  ```

---

### Task 5: 删除服务时清理浏览器数据并更新确认文案

**Files:**
- Modify: `app/src/main/java/com/magicbox/webview/MainActivity.java`
- Modify: `app/src/main/res/values/strings.xml`

**Interfaces:**
- `deleteServer(ServerProfile)` 改为复用一个 `discardServerWebData(profile)`，不再先单独 `releaseWebView` 再删除配置。
- `server_delete_message` 更新为 `确定删除“%1$s”吗？保存的地址和该服务的浏览器数据也会被清除。`

- [ ] 在 `MainActivity.deleteServer` 中，把 `releaseWebView(profile.id);` 替换为 `discardServerWebData(profile);`，保持其余顺序：移除 `profiles`、选中项切换/清空、更新 selector、保存配置、调度 idle 过期。不支持 MULTI_PROFILE 时 `discardServerWebData` 只释放页面、不轮换不删 Profile，行为等同仅删配置。

- [ ] 更新 `strings.xml` 的 `server_delete_message` 文案；确认 `dialog_confirm_delete.xml` 默认标题仍是 `server_delete_title`、确认按钮仍是 `server_delete`，不改删除确认流程。

- [ ] 编译检查：
  ```bash
  ANDROID_HOME=/tmp/android-sdk /home/sorc/tools/gradle-8.7/bin/gradle --console=plain --offline compileDebugJavaWithJavac
  ```
  预期 `BUILD SUCCESSFUL`。

- [ ] 提交：
  ```bash
  git add app/src/main/java/com/magicbox/webview/MainActivity.java app/src/main/res/values/strings.xml
  git commit -m "feat: 删除服务时清理对应的 WebView 数据"
  ```

---

### Task 6: 版本号、文档、完整编译与交付检查

**Files:**
- Modify: `app/build.gradle`
- Modify: `CHANGELOG.md`
- Modify: `README.md`

**Interfaces:**
- `versionName`：`1.1.1` → `1.2.0`（完整新功能模块，按 AGENTS 升次版本号）；`versionCode`：`3` → `4`。
- `CHANGELOG.md` 顶部新增 `### v1.2.0  2026-12-27`。
- `README.md` 的 Features / 数据说明同步：每个服务独立 WebView 数据；编辑服务“清除本地数据”；删除服务清理数据；系统下载使用所属服务 Cookie；旧 WebView 降级说明。

- [ ] 检查并修改 `app/build.gradle` 的 `versionCode`、`versionName`，不要改其他构建配置或签名配置。

- [ ] 在 `CHANGELOG.md` 顶部加入（保持现有标题和日期风格）：
  ```md
  ### v1.2.0  2026-12-27
  服务级 WebView 数据隔离与清理
  1. 每个服务使用独立 WebView Profile，同网址不同账号的 Cookie、缓存和网页数据互不影响
  2. 编辑服务页面新增“清除本地数据”，只清空该服务的登录态、Cookie、缓存和网页数据，不影响其他服务
  3. 删除服务时一并清理该服务的浏览器数据，启动时清理不再使用的旧 Profile
  4. 系统下载携带发起页所属服务 Profile 的 Cookie；升级后旧共享登录态清理一次
  ```

- [ ] 在 `README.md` 的 Features 中补充上述用户可见行为，说明修改服务名称/URL/分组不会清除登录态，不支持多 Profile 的旧 WebView 会退回共享默认数据且无法单独清除。

- [ ] 运行所有相关纯 Java 检查（至少包含新检查与基线受影响检查）：
  ```bash
  javac -d /tmp/mb-webdata-check app/src/main/java/com/magicbox/webview/ServerWebData.java tools/ServerWebDataCheck.java
  java -cp /tmp/mb-webdata-check com.magicbox.webview.ServerWebDataCheck
  javac -d /tmp/mb-check-base app/src/main/java/com/magicbox/webview/ServerCatalog.java app/src/main/java/com/magicbox/webview/ServerProfile.java tools/ServerCatalogCheck.java
  java -cp /tmp/mb-check-base com.magicbox.webview.ServerCatalogCheck
  ```
  若构建 `ServerCatalogCheck` 需要其他源文件，按实际编译错误补齐 `tools/` 中现有对应检查的依赖，不要改动无关业务代码。

- [ ] 执行完整 debug 构建：
  ```bash
  ANDROID_HOME=/tmp/android-sdk /home/sorc/tools/gradle-8.7/bin/gradle --console=plain --offline assembleDebug
  ```
  预期 `BUILD SUCCESSFUL`，产物 `app/build/outputs/apk/debug/app-debug.apk`。再用 `git diff --check` 检查空白错误，确认 `git status` 只包含本任务预期文件（忽略未跟踪 `.codegraph/` 和构建目录）。

- [ ] 真机手工清单（当前无设备，未执行，交付时如实说明）：
  1. 两个同网址不同账号服务分别登录，切换和重启后各自保持；
  2. 当前服务清除本地数据后重新加载为未登录，另一服务仍登录；
  3. 非当前（含会话保持保活）服务清除后其页面释放，当前服务不变，再打开该服务为空白；
  4. 删除服务后同网址其他服务仍登录；恢复含旧服务的备份不读回旧登录态；
  5. 新服务首次打开为空数据，不继承同网址其他服务登录态；
  6. 从已登录服务下载文件，下载请求带该服务账号 Cookie；
  7. 旧 WebView 无清除按钮并显示不支持提示，页面和删除不崩溃；
  8. 升级后旧默认共享数据清理一次，之后启动不重复。

- [ ] 提交：
  ```bash
  git add app/build.gradle CHANGELOG.md README.md
  git commit -m "chore: 升级到 1.2.0 并更新文档"
  ```

---

## Self-Review

- 规范覆盖：设计中的 Profile 命名/代次/孤儿清理、按页面降级、清除顺序、删除清理、下载 Cookie、旧默认数据清理一次、编辑页 UI/不支持提示、自动检查与手工清单均映射到 Task 1–6。
- 占位符扫描：无 TBD/TODO；所有新增类、方法、布局 ID、字符串、命令均给出精确名称。
- 类型/接口一致性：`ServerWebData.Store` 在 Task 1 定义，`ServerWebDataStore` 在 Task 2 实现；Task 2 的 `activeServerWebProfileNames` 返回 `List<String>`，Task 4 的 `discardServerWebData` 依赖 Task 2 的 `supportsMultiProfile`；Task 4 的 `showClearServerDataConfirmation` 与 Task 5 删除确认互不冲突。
- 时间与顺序一致：Task 2 必须在任何 WebView 创建前初始化/清理；Task 3 只改下载；Task 4 提供 `discardServerWebData` 并在 Task 5 复用；Task 6 最后改版本和文档。
- 已知未验证边界：没有真机，WebView Profile 实际隔离、删除接口的时序、下载 Cookie、UI 交互必须在真机手工清单确认；编译成功不等同于真机通过。
