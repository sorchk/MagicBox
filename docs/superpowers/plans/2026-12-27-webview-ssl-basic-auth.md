# WebView 自签名证书信任与 HTTP Basic 认证实施计划

> **For agentic workers:** REQUIRED SUB-SKILL: Use subagent-driven-development or executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 让 MagicBox 能访问启用了「信任自签名证书」的服务，并在遇到 HTTP Basic 认证时弹窗登录、按站点与 realm 记住凭据自动认证。

**Architecture:** 每个 `ServerProfile` 增加 `trustSelfSigned` 并随 `server_profiles` 持久化；`WebViewClient` 新增 SSL 错误与 HTTP 认证回调；认证凭据由纯 Java 的 `HttpAuthCredentialStore` 以 `origin -> realm -> {username,password}` JSON 读写应用私有 prefs；认证弹窗复用 `createStyledDialog` 注册机制，并由 MainActivity 维护每服务待确认键和 FIFO 队列。

**Tech Stack:** Android Java（minSdk 26、compileSdk 35）、WebView API、org.json、纯 Java 检查脚本 `tools/*.java`、Gradle 8.7。

**Spec:** `docs/superpowers/specs/2026-12-27-webview-ssl-basic-auth-design.md`

## Global Constraints

- 自签名证书必须是**每服务开关**，默认关闭并保持拦截，只作用于该服务的 WebView。
- 凭据存储 JSON 键为 `http_auth_credentials`，结构为 `origin -> realm -> {username,password}`，**不加入备份白名单**。
- `origin` 归一化为 `scheme://host[:port]`：scheme/host 小写，默认端口 http 80 / https 443 省略，无法解析返回空串。
- realm 为 null 当作空串，不做其他加工；空用户名/密码允许提交。
- 同一时刻只显示一个认证弹窗，其他请求按到达顺序排队；关闭弹窗必须结束当前 `HttpAuthHandler`。
- 不做全局证书开关、证书指纹固定、Digest/NTLM 专门处理、清除凭据界面。
- 纯 Java 校验命令：`javac -d /tmp/magicbox-<task>-check -sourcepath app/src/main/java:tools tools/<Check>.java`；需要 org.json 时追加 `-cp /home/sorc/.m2/repository/org/json/json/20230227/json-20230227.jar`。
- 构建命令：`ANDROID_HOME=/tmp/android-sdk /home/sorc/tools/gradle-8.7/bin/gradle assembleDebug` / `assembleRelease`。
- 开发分支 `dev`；版本号修订号升级为 `1.1.12`（versionCode 14）；同步更新 `CHANGELOG.md` 与 `README.md`；完成后用 release 密钥打包 `build/MagicBox-v1.1.12.apk`。
- 当前工作区包含上一任务（v1.1.11 等）尚未提交的修改，`MainActivity.java` 等文件已有脏改动。为避免把无关改动混入提交，本计划执行过程中**不执行 git add/commit**；所有改动保留在工作区，待用户决定提交方式。计划中每个 Task 末尾的“提交”步骤替换为“检查 git diff 中仅包含本任务相关新增改动（既有脏改动除外）”。

## Review Focus

- `origin` 含大写主机、默认/非默认端口、路径及坏 URL 时，必须归一化正确或返回空串，不能把坏数据写入凭据表。
- 密码含引号、反斜杠、Unicode 或为空字符串时，JSON 转义与读写必须无损。
- 保存的凭据被站点判定为错误时，再次回调必须删除旧凭据并弹窗提示，不能无限自动重试。
- 取消/返回键/确认/Activity 销毁都必须结束持有的 `HttpAuthHandler`，排队请求不能丢失或悬空。
- 编辑服务只切换「信任自签名证书」但 URL 与滚动模式未变时，不应主动重载当前页面。

---

### Task 1: 凭据存储纯 Java 逻辑

**Files:**
- Create: `app/src/main/java/com/magicbox/webview/HttpAuthCredentialStore.java`
- Test: `tools/HttpAuthCredentialStoreCheck.java`

**Interfaces:**
- Consumes: `org.json.JSONObject`
- Produces:
  - `static final String PREFS_KEY = "http_auth_credentials"`
  - `static final class Credentials { final String username; final String password; }`
  - `static String originOf(String url)`
  - `static String keyOf(String origin, String realm)`
  - `static Credentials get(String json, String origin, String realm)`
  - `static String put(String json, String origin, String realm, String username, String password)`
  - `static String remove(String json, String origin, String realm)`

- [ ] **Step 1: 写失败测试** `tools/HttpAuthCredentialStoreCheck.java`

包名 `com.magicbox.webview`；用 `check(boolean, label)` 断言，末尾打印 `HttpAuthCredentialStoreCheck passed`。至少覆盖：
```java
check("https://xdev:8444".equals(HttpAuthCredentialStore.originOf("https://XDEV:8444/path")), "uppercase host + path");
check("http://example.com".equals(HttpAuthCredentialStore.originOf("HTTP://Example.com:80/")), "default port omitted");
check("https://example.com:8443".equals(HttpAuthCredentialStore.originOf("https://example.com:8443/a")), "non-default port kept");
check("".equals(HttpAuthCredentialStore.originOf("")), "empty url");
check("".equals(HttpAuthCredentialStore.originOf("not a url")), "invalid url");
check("".equals(HttpAuthCredentialStore.originOf("ftp://example.com")), "non-http scheme");
String json = HttpAuthCredentialStore.put("", "https://xdev:8444", "Websockify", "u", "p");
HttpAuthCredentialStore.Credentials c = HttpAuthCredentialStore.get(json, "https://xdev:8444", "Websockify");
check(c != null && "u".equals(c.username) && "p".equals(c.password), "round trip");
check(HttpAuthCredentialStore.get(json, "https://xdev:8444", "") == null, "missing realm");
check(HttpAuthCredentialStore.get(json, "https://other", "Websockify") == null, "missing origin");
check(HttpAuthCredentialStore.get(HttpAuthCredentialStore.remove(json, "https://xdev:8444", "Websockify"), "https://xdev:8444", "Websockify") == null, "remove deletes credential");
// 空 realm、引号/反斜杠/中文、空用户名密码、损坏 JSON 容错、删除不存在的键、不同 realm 互不影响
```
- [ ] **Step 2: 运行测试确认失败**

Run: `javac -d /tmp/magicbox-auth-check -cp /home/sorc/.m2/repository/org/json/json/20230227/json-20230227.jar -sourcepath app/src/main/java:tools tools/HttpAuthCredentialStoreCheck.java`
Expected: FAIL，报 `HttpAuthCredentialStore` 不存在/方法未定义。

- [ ] **Step 3: 实现 `HttpAuthCredentialStore`**

`originOf(String url)` 用 `java.net.URI` 解析，要求 scheme 为 http/https 且 host 非空；scheme/host 小写，端口 `-1` 或默认端口省略，否则 `:` 拼接。`put/remove/get` 用 `JSONObject` 读写；`json` 为空或损坏时从 `{}` 开始；`put` 对空 origin 直接返回原 JSON（不保存）；`remove` 对不存在路径保持原值不变。`keyOf(origin, realm)` 返回 `origin + "\u0000" + (realm == null ? "" : realm)`。

- [ ] **Step 4: 运行测试确认通过**

Run 同 Step 2，并运行 `java -cp /tmp/magicbox-auth-check:/home/sorc/.m2/repository/org/json/json/20230227/json-20230227.jar com.magicbox.webview.HttpAuthCredentialStoreCheck`
Expected: 输出 `HttpAuthCredentialStoreCheck passed`。

- [ ] **Step 5: 提交**

```bash
git add app/src/main/java/com/magicbox/webview/HttpAuthCredentialStore.java tools/HttpAuthCredentialStoreCheck.java
git commit -m "feat: 新增 HTTP Basic 凭据存储"
```

### Task 2: ServerProfile 信任开关与 JSON 持久化

**Files:**
- Modify: `app/src/main/java/com/magicbox/webview/ServerProfile.java`
- Modify: `app/src/main/java/com/magicbox/webview/MainActivity.java`（`loadServerProfiles`、`saveProfiles`）
- Test: `tools/ServerProfileTrustCheck.java`

**Interfaces:**
- Consumes: `org.json.JSONObject`
- Produces:
  - `ServerProfile.trustSelfSigned`（`boolean`，默认 `false`，不改构造函数）
  - `static boolean readTrustSelfSigned(JSONObject item)`
  - `static void writeTrustSelfSigned(JSONObject item, boolean trustSelfSigned) throws JSONException`

- [ ] **Step 1: 写失败测试** `tools/ServerProfileTrustCheck.java`

断言：缺失字段读取为 false；`{"trustSelfSigned":true}` 读取为 true；写入 false 后 JSON 中存在键且值为 false；写入 true 可读回 true；`new ServerProfile(...)` 默认 `trustSelfSigned == false`；`BackupConfig.whitelistKeys()` 包含 `server_profiles` 且不包含 `http_auth_credentials`。末尾打印 `ServerProfileTrustCheck passed`。

- [ ] **Step 2: 运行测试确认失败**

Run: `javac -d /tmp/magicbox-profile-check -cp /home/sorc/.m2/repository/org/json/json/20230227/json-20230227.jar -sourcepath app/src/main/java:tools tools/ServerProfileTrustCheck.java`
Expected: FAIL，缺少 `trustSelfSigned` / 方法。

- [ ] **Step 3: 实现并接入读写**

`ServerProfile` 增加字段与两个静态辅助方法；`loadServerProfiles` 创建 profile 后赋值 `profile.trustSelfSigned = ServerProfile.readTrustSelfSigned(item);`；`saveProfiles` 在 `item.put("pageScrollMode", ...)` 后调用 `ServerProfile.writeTrustSelfSigned(item, profile.trustSelfSigned);`。

- [ ] **Step 4: 运行测试确认通过**

Run 同 Step 2 的编译命令，再运行 `java -cp /tmp/magicbox-profile-check:/home/sorc/.m2/repository/org/json/json/20230227/json-20230227.jar com.magicbox.webview.ServerProfileTrustCheck`
Expected: 输出 `ServerProfileTrustCheck passed`。

- [ ] **Step 5: 提交**

```bash
git add app/src/main/java/com/magicbox/webview/ServerProfile.java app/src/main/java/com/magicbox/webview/MainActivity.java tools/ServerProfileTrustCheck.java
git commit -m "feat: 服务配置持久化自签名信任开关"
```

### Task 3: 编辑服务弹窗新增信任复选框

**Files:**
- Modify: `app/src/main/res/values/strings.xml`
- Modify: `app/src/main/res/layout/dialog_edit_server.xml`
- Modify: `app/src/main/java/com/magicbox/webview/MainActivity.java`（`showEditServerDialog`）

**Interfaces:**
- Consumes: Task 2 的 `ServerProfile.trustSelfSigned`
- Produces: 复选框 id `trustSelfSignedCheckbox`；字符串 `server_trust_self_signed`、`server_trust_self_signed_helper`

- [ ] **Step 1: 添加资源**

`strings.xml` 新增：
```xml
<string name="server_trust_self_signed">信任自签名证书</string>
<string name="server_trust_self_signed_helper">开启后不再校验该服务的服务器证书，存在中间人攻击风险；仅对你信任的服务开启。</string>
```
`dialog_edit_server.xml` 在 `keepSessionCheckbox` 的辅助说明后加入 `CheckBox`（id `trustSelfSignedCheckbox`，文案 `@string/server_trust_self_signed`，样式与 `keepSessionCheckbox` 一致）和 `TextView`（style `@style/MagicBoxHelper`，文案 `@string/server_trust_self_signed_helper`）。

- [ ] **Step 2: 接入弹窗读写**

`showEditServerDialog` 中获取 `CheckBox trustSelfSignedCheckbox`；`profile != null` 时 `trustSelfSignedCheckbox.setChecked(profile.trustSelfSigned)`；保存时读取 `boolean trustSelfSigned = trustSelfSignedCheckbox.isChecked();`，新增分支设置 `created.trustSelfSigned = trustSelfSigned;`，编辑分支设置 `profile.trustSelfSigned = trustSelfSigned;`。不要把它加入 `urlChanged/modeChanged` 重载判断。

- [ ] **Step 3: 编译验证**

Run: `ANDROID_HOME=/tmp/android-sdk /home/sorc/tools/gradle-8.7/bin/gradle assembleDebug`
Expected: `BUILD SUCCESSFUL`。

- [ ] **Step 4: 提交**

```bash
git add app/src/main/res/values/strings.xml app/src/main/res/layout/dialog_edit_server.xml app/src/main/java/com/magicbox/webview/MainActivity.java
git commit -m "feat: 服务编辑弹窗增加信任自签名证书开关"
```

### Task 4: WebView SSL 错误处理

**Files:**
- Modify: `app/src/main/java/com/magicbox/webview/MainActivity.java`（`configureWebView` 的 `WebViewClient`）

**Interfaces:**
- Consumes: `profile.trustSelfSigned`；`android.webkit.SslErrorHandler`、`android.net.http.SslError`
- Produces: `onReceivedSslError(WebView view, SslErrorHandler handler, SslError error)` 覆盖

- [ ] **Step 1: 写失败验证测试**（纯逻辑无法直接覆盖 WebView 回调，用编译 + 源码断言）

先写一个临时验证命令，检查覆盖前 `MainActivity.java` 不包含 `onReceivedSslError`：
```bash
grep -c "void onReceivedSslError" app/src/main/java/com/magicbox/webview/MainActivity.java
```
Expected: 输出 `0`。

- [ ] **Step 2: 实现覆盖**

在 `configureWebView` 的匿名 `WebViewClient` 内新增：
```java
@Override
public void onReceivedSslError(WebView view, SslErrorHandler handler, SslError error) {
    if (profile.trustSelfSigned) {
        handler.proceed();
    } else {
        handler.cancel();
    }
}
```
并补 import。`profile` 为该 WebView 创建时的服务配置，只影响该服务。

- [ ] **Step 3: 编译验证**

Run: `ANDROID_HOME=/tmp/android-sdk /home/sorc/tools/gradle-8.7/bin/gradle assembleDebug`
Expected: `BUILD SUCCESSFUL`。

- [ ] **Step 4: 提交**

```bash
git add app/src/main/java/com/magicbox/webview/MainActivity.java
git commit -m "feat: 按服务信任自签名证书"
```

### Task 5: HTTP Basic 认证回调、弹窗与队列

**Files:**
- Create: `app/src/main/res/layout/dialog_http_auth.xml`
- Modify: `app/src/main/res/values/strings.xml`
- Modify: `app/src/main/java/com/magicbox/webview/MainActivity.java`

**Interfaces:**
- Consumes: `HttpAuthCredentialStore` 的 `PREFS_KEY/keyOf/get/put/remove/originOf/Credentials`；Task 4 的 `configureWebView`
- Produces:
  - `WebViewClient.onReceivedHttpAuthRequest(WebView view, HttpAuthHandler handler, String host, String realm)`
  - 每服务待确认键 `Map<String, String> pendingHttpAuthKeys`（profile.id -> key）
  - FIFO `ArrayDeque<PendingHttpAuthRequest> pendingHttpAuthRequests` 与 `showNextHttpAuthDialogIfNeeded()`

- [ ] **Step 1: 添加布局与字符串**

`dialog_http_auth.xml` 仿照 `dialog_js_message.xml`：`ScrollView` + 垂直 `LinearLayout`（`@drawable/bg_dialog`，padding 20dp），包含：
- TextView id `httpAuthTitle`（style `MagicBoxDialogTitle`，文案 `@string/http_auth_title`）
- TextView id `httpAuthMessage`（style `MagicBoxDialogSubtitle`，marginTop 8dp）
- EditText id `httpAuthUsernameInput`（style `MagicBoxInput`，marginTop 14dp，hint `@string/http_auth_username_hint`，inputType `text`）
- EditText id `httpAuthPasswordInput`（style `MagicBoxInput`，marginTop 8dp，hint `@string/http_auth_password_hint`，inputType `textPassword`）
- CheckBox id `httpAuthRememberCheckbox`（文案 `@string/http_auth_remember`，默认 `android:checked="true"`）
- 底部水平按钮栏：Button id `httpAuthCancel`（style `MagicBoxButtonSecondary`，`@string/http_auth_cancel`）与 `httpAuthConfirm`（style `MagicBoxButtonPrimary`，`@string/http_auth_confirm`）

`strings.xml` 新增 `http_auth_title`（登录）、`http_auth_message`（`%1$s 要求用户名和密码`）、`http_auth_realm`（`站点说明：%1$s`）、`http_auth_username_hint`（用户名）、`http_auth_password_hint`（密码）、`http_auth_remember`（记住密码）、`http_auth_cancel`（取消）、`http_auth_confirm`（确定）、`http_auth_retry_error`（用户名或密码错误，请重新输入）。

- [ ] **Step 2: 实现认证回调**

在 `configureWebView` 的 `WebViewClient` 中重写 `onReceivedHttpAuthRequest`，调用 MainActivity 方法 `handleHttpAuthRequest(profile, view, handler, host, realm)`；并补 import `android.webkit.HttpAuthHandler`。

`handleHttpAuthRequest` 逻辑：
1. `origin = HttpAuthCredentialStore.originOf(view.getUrl())`；为空时取 `view.getUrl()` 的 scheme（http/https）拼 `"://" + host` 再 `originOf` 兜底；仍为空则 origin 为空串（不保存）。
2. `realmValue = realm == null ? "" : realm`；`key = HttpAuthCredentialStore.keyOf(origin, realmValue)`。
3. `json = prefs.getString(HttpAuthCredentialStore.PREFS_KEY, "")`；`saved = HttpAuthCredentialStore.get(json, origin, realmValue)`。
4. 若 `saved != null` 且 `!key.equals(pendingHttpAuthKeys.get(profile.id))`：记录 `pendingHttpAuthKeys.put(profile.id, key)`，调用 `handler.proceed(saved.username, saved.password)`，返回。
5. 若 `saved != null` 且 `key.equals(pendingHttpAuthKeys.get(profile.id))`：删除该凭据（写回 prefs），`passwordError = true`，预填用户名 `saved.username`。
6. 其余情况：`passwordError = false`，预填用户名取刚删除的 saved 用户名（若有）。
7. 将请求入队（profile、handler、origin、realmValue、key、prefillUsername、passwordError），调用 `showNextHttpAuthDialogIfNeeded()`。

在匿名 `WebViewClient` 的 `onPageFinished` 中，除现有逻辑外移除该服务待确认键：`pendingHttpAuthKeys.remove(profile.id);`。

- [ ] **Step 3: 实现弹窗与队列**

新增字段：
```java
private final Map<String, String> pendingHttpAuthKeys = new HashMap<>();
private final ArrayDeque<PendingHttpAuthRequest> pendingHttpAuthRequests = new ArrayDeque<>();
private Dialog activeHttpAuthDialog;
```
`showNextHttpAuthDialogIfNeeded()`：若 `activeHttpAuthDialog != null` 或队列为空直接返回；取出队首，`Dialog dialog = createStyledDialog(R.layout.dialog_http_auth);` 赋值 `activeHttpAuthDialog = dialog`；填充标题、说明（`origin + " 要求用户名和密码"`，realm 非空追加换行 + `站点说明：realm`），若 `passwordError` 在说明末尾追加换行 + `http_auth_retry_error`；用户名预填，密码为空，记住密码默认勾选。

按钮回调与关闭保护：
- `boolean[] completed = {false};`
- 取消：`completed[0] = true; pendingHttpAuthKeys.remove(profile.id); dialog.dismiss(); request.handler.cancel();`
- 确定：`completed[0] = true;` 读用户输入；若勾选记住密码则 `put` 并写回 prefs，否则 `remove` 写回 prefs；`pendingHttpAuthKeys.put(profile.id, key); dialog.dismiss(); request.handler.proceed(username, password);`
- `setOnDialogDismissed(dialog, dismissed -> { if (!completed[0]) { request.handler.cancel(); pendingHttpAuthKeys.remove(profile.id); } if (activeHttpAuthDialog == dismissed) activeHttpAuthDialog = null; showNextHttpAuthDialogIfNeeded(); });`
- `dialog.show();`

在 `onDestroy` 中清空并取消所有排队 handler（若 `activeHttpAuthDialog` 走 dismiss 回调也会取消当前 handler）。

- [ ] **Step 4: 编译验证**

Run: `ANDROID_HOME=/tmp/android-sdk /home/sorc/tools/gradle-8.7/bin/gradle assembleDebug`
Expected: `BUILD SUCCESSFUL`。

- [ ] **Step 5: 提交**

```bash
git add app/src/main/res/layout/dialog_http_auth.xml app/src/main/res/values/strings.xml app/src/main/java/com/magicbox/webview/MainActivity.java
git commit -m "feat: 支持 HTTP Basic 认证弹窗与凭据记忆"
```

### Task 6: 版本升级、文档与发布 APK

**Files:**
- Modify: `app/build.gradle`
- Modify: `CHANGELOG.md`
- Modify: `README.md`

**Interfaces:**
- Consumes: 前五任务全部
- Produces: `versionCode 14`、`versionName "1.1.12"`、`build/MagicBox-v1.1.12.apk`

- [ ] **Step 1: 升级版本**

`app/build.gradle` 中 `versionCode 13` → `14`，`versionName "1.1.11"` → `"1.1.12"`。

- [ ] **Step 2: 更新 CHANGELOG 与 README**

`CHANGELOG.md` 顶部新增：
```md
### v1.1.12  2026-12-27
支持自签名证书信任与 HTTP Basic 认证
1. 服务编辑弹窗新增「信任自签名证书」开关，默认关闭，开启后该服务可访问自签名/不受信任证书的站点
2. WebView 遇到 HTTP Basic 认证时弹出登录框，支持「记住密码」并按站点地址与 realm 自动认证，密码错误时重新提示
3. HTTP 认证凭据保存在应用私有存储，不随备份导出
```
README 的功能特性列表补充对应两项（若已有 WebView 功能说明，在其后追加）。

- [ ] **Step 3: 全量验证**

Run:
```bash
javac -d /tmp/magicbox-auth-check -cp /home/sorc/.m2/repository/org/json/json/20230227/json-20230227.jar -sourcepath app/src/main/java:tools tools/HttpAuthCredentialStoreCheck.java
java -cp /tmp/magicbox-auth-check:/home/sorc/.m2/repository/org/json/json/20230227/json-20230227.jar com.magicbox.webview.HttpAuthCredentialStoreCheck
javac -d /tmp/magicbox-profile-check -cp /home/sorc/.m2/repository/org/json/json/20230227/json-20230227.jar -sourcepath app/src/main/java:tools tools/ServerProfileTrustCheck.java
java -cp /tmp/magicbox-profile-check:/home/sorc/.m2/repository/org/json/json/20230227/json-20230227.jar com.magicbox.webview.ServerProfileTrustCheck
ANDROID_HOME=/tmp/android-sdk /home/sorc/tools/gradle-8.7/bin/gradle assembleDebug assembleRelease
cp app/build/outputs/apk/release/app-release.apk build/MagicBox-v1.1.12.apk
```
Expected: 两个 Check 均打印 passed；Gradle `BUILD SUCCESSFUL`；`build/MagicBox-v1.1.12.apk` 存在。

- [ ] **Step 4: 提交**

```bash
git add app/build.gradle CHANGELOG.md README.md build/MagicBox-v1.1.12.apk
git commit -m "release: 发布 v1.1.12，支持自签名证书与 HTTP Basic 认证"
```
