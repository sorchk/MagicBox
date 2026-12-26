# 每服务器网页显示模式 Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 在服务器编辑对话框为每个服务器选择网页显示模式（默认、自动适配、仅缩放与滚动条、外层双向滚动），让未适配移动端的页面可以左右上下滑动和操作。

**Architecture:** 新增纯 Java 的 `PageScrollMode` 统一模式常量与 JSON 键；`MainActivity` 的 `profileWebViews` 改为持有 `WebView` 与页面根视图 `root` 的小对象，按模式决定是否用 `PageScrollHost`（横向 + 纵向滚动容器）包住 WebView；自动适配与外层滚动各自注入一段 `assets/` 下的脚本，前者改写 viewport，后者回报内容尺寸。

**Tech Stack:** Android 原生 Java 17、`WebView` + `androidx.webkit`、`SharedPreferences` + JSON、`HorizontalScrollView`/`ScrollView`、`JavascriptInterface`、Node（脚本检查）。

**Spec:** `docs/superpowers/specs/2026-12-26-page-scroll-modes-design.md`

## Global Constraints

- minSdk 26，compileSdk 35，Java 17；不新增依赖。
- 模式常量与 JSON 键固定：`default`(0)、`auto`(1)、`zoom`(2)、`native`(3)；旧配置缺省或非法值一律按 `default`。
- 自动适配判定参数固定：超出阈值 8 CSS px，目标宽度 clamp 到 980–1600 CSS px。
- 外层双向滚动桌面宽度固定 1280 CSS px，宽度上限 4096 CSS px。
- 默认模式不得改动现有 WebView 设置、不注入脚本、不包容器。
- 仓库没有 `.git` 元数据，不执行 git commit；每个任务以检查/构建命令验证。
- 当前环境没有真机或模拟器，滑动效果由用户在手机上确认。

## Review Focus

- 页面用 `overflow: hidden` 裁掉宽内容（`scrollWidth` 正常但元素右边界超屏）：自动适配必须识别并改写 viewport，否则这个功能对目标页面无效。
- 已经适配移动端的页面：自动适配不得改写 viewport，否则会把正常页面变成桌面宽度。
- 切换模式时当前页面已导航到站内子页：重载必须用当前 URL，不能退回服务器配置地址。
- 外层双向滚动中页面高度变化或键盘弹出：WebView 高度跟随内容、容器可滚动，且不重载页面。
- 默认模式：`setLoadWithOverviewMode(true)` 保持、无注入脚本、无外层容器，与改动前一致。

---

### Task 1: 模式常量、配置持久化与纯 Java 检查

**Files:**
- Create: `app/src/main/java/com/magicbox/webview/PageScrollMode.java`
- Create: `tools/PageScrollModeCheck.java`
- Modify: `app/src/main/java/com/magicbox/webview/MainActivity.java`（`ServerProfile` 字段与构造、`loadServerProfiles`、`saveProfiles`、`showEditServerDialog` 里新建 profile 的构造调用）

**Interfaces:**
- Consumes: 无。
- Produces:
  - `PageScrollMode.MODE_DEFAULT=0`、`MODE_AUTO=1`、`MODE_ZOOM=2`、`MODE_NATIVE=3`
  - `PageScrollMode.OPTION_KEYS = {"default","auto","zoom","native"}`
  - `String PageScrollMode.keyOf(int mode)`
  - `int PageScrollMode.normalize(String key)`
  - `int PageScrollMode.modeAt(int index)`、`int PageScrollMode.indexOf(int mode)`
  - `ServerProfile.pageScrollMode`（`int` 字段）、`ServerProfile` 构造第 6 个参数 `int pageScrollMode`

- [ ] **Step 1: 写 `PageScrollMode` 与检查脚本**

`PageScrollMode` 不得依赖 Android API。`keyOf` 对非法 mode 返回 `"default"`；`normalize` 对 `null`/空串/未知键返回 `MODE_DEFAULT`；`modeAt` 越界返回 `MODE_DEFAULT`；`indexOf` 对非法 mode 返回 0。

`tools/PageScrollModeCheck.java`（`package com.magicbox.webview`，`main` 里用 `check(condition, message)` 抛 `AssertionError`，最后打印 `PageScrollModeCheck passed`）检查：

```java
check(PageScrollMode.normalize(null) == PageScrollMode.MODE_DEFAULT, "null -> default");
check(PageScrollMode.normalize("") == PageScrollMode.MODE_DEFAULT, "empty -> default");
check(PageScrollMode.normalize("bogus") == PageScrollMode.MODE_DEFAULT, "unknown -> default");
check(PageScrollMode.normalize("auto") == PageScrollMode.MODE_AUTO, "auto key");
check(PageScrollMode.normalize("zoom") == PageScrollMode.MODE_ZOOM, "zoom key");
check(PageScrollMode.normalize("native") == PageScrollMode.MODE_NATIVE, "native key");
check("default".equals(PageScrollMode.keyOf(99)), "unknown key -> default");
check(PageScrollMode.modeAt(PageScrollMode.indexOf(PageScrollMode.MODE_NATIVE))
        == PageScrollMode.MODE_NATIVE, "index roundtrip");
check(PageScrollMode.modeAt(-1) == PageScrollMode.MODE_DEFAULT
        && PageScrollMode.modeAt(9) == PageScrollMode.MODE_DEFAULT, "index bounds");
check(PageScrollMode.indexOf(99) == 0, "unknown index -> 0");
```

- [ ] **Step 2: 运行检查**

Run: `javac -d /tmp/magicbox-scroll-test tools/PageScrollModeCheck.java app/src/main/java/com/magicbox/webview/PageScrollMode.java && java -cp /tmp/magicbox-scroll-test com.magicbox.webview.PageScrollModeCheck`
Expected: `PageScrollModeCheck passed`

- [ ] **Step 3: 接入 `ServerProfile` 与持久化**

- `ServerProfile` 增加 `int pageScrollMode;`，构造参数末尾加 `int pageScrollMode` 并赋值。
- `loadServerProfiles()` 解析 profile 时传
  `PageScrollMode.normalize(item.optString("pageScrollMode", ""))`；迁移旧 `KEY_SERVER_URL` 的那次构造传 `PageScrollMode.MODE_DEFAULT`。
- `saveProfiles()` 写入 `item.put("pageScrollMode", PageScrollMode.keyOf(profile.pageScrollMode))`。
- `showEditServerDialog` 中新建 profile 的 `new ServerProfile(...)` 末尾先传 `PageScrollMode.MODE_DEFAULT`（Task 5 换成下拉框选中值），保证此任务可编译。

- [ ] **Step 4: 构建**

Run: `ANDROID_HOME=/tmp/android-sdk /home/sorc/tools/gradle-8.7/bin/gradle --offline --console=plain assembleDebug`
Expected: `BUILD SUCCESSFUL`

---

### Task 2: 两段页面脚本与 Node 检查

**Files:**
- Create: `app/src/main/assets/page_scroll_adapt.js`
- Create: `app/src/main/assets/page_size_report.js`
- Create: `tools/page_scroll_adapt_check.js`

**Interfaces:**
- Consumes: 无。
- Produces:
  - `page_scroll_adapt.js` 的纯函数 `decideViewport(info)`：`info` 为 `{rewritten:boolean, hasMobileViewport:boolean, innerWidth:number, scrollWidth:number, maxRight:number}`，返回 `null` 或目标宽度数字（CSS px）。文件在 Node 下 `module.exports = { decideViewport }`，在 WebView 里自动执行。
  - `page_size_report.js` 调用 `window.MagicBoxPage.reportSize(widthCss, heightCss)`。
  - 两个脚本都只依赖 `window`/`document`，在 WebView 内无需额外参数。

- [ ] **Step 1: 写 `page_scroll_adapt.js`**

纯函数规则（顺序即优先级）：`rewritten` 为真 → `null`；`hasMobileViewport` 为假 → `null`；`contentWidth = ceil(max(scrollWidth, maxRight))`；`contentWidth <= innerWidth + 8` → `null`；否则返回 `min(1600, max(980, contentWidth))`。

浏览器部分（用 `typeof window !== 'undefined' && typeof document !== 'undefined'` 守卫）：
- `apply()`：若 `document.documentElement` 已有 `data-magicbox-viewport` 属性则返回；读取第一个 `meta[name=viewport]`，判断其 `content` 小写后是否包含 `width=device-width`；`maxRight` 为遍历 `document.querySelectorAll('body *')` 的 `getBoundingClientRect().right` 最大值（跳过宽高都为 0 的元素）；`scrollWidth` 取 `documentElement.scrollWidth` 与 `body.scrollWidth` 最大值；调用 `decideViewport`。
- 判定需要改写时：先给 `documentElement` 设 `data-magicbox-viewport=<目标宽度>`，移除所有 `meta[name=viewport]`，向 `document.head` 追加 `<meta name="viewport" content="width=<目标宽度>, initial-scale=1">`。
- 触发时机：`load` 事件（`document.readyState === 'complete'` 则立即 `setTimeout(apply, 0)`），并额外 `setTimeout(apply, 1000)` 复检一次。

- [ ] **Step 2: 写 `tools/page_scroll_adapt_check.js` 并运行**

用 `require('../app/src/main/assets/page_scroll_adapt.js')` 取 `decideViewport`，`base = { rewritten: false, hasMobileViewport: true, innerWidth: 360, scrollWidth: 360, maxRight: 360 }`，断言：

```js
assert.strictEqual(decideViewport(base), null);                       // 已适配页面不改写
assert.strictEqual(decideViewport({ ...base, scrollWidth: 1024, maxRight: 1024 }), 1024);
assert.strictEqual(decideViewport({ ...base, scrollWidth: 360, maxRight: 700 }), 980);   // overflow:hidden 裁掉，下限 980
assert.strictEqual(decideViewport({ ...base, scrollWidth: 2000, maxRight: 2000 }), 1600);
assert.strictEqual(decideViewport({ ...base, scrollWidth: 366, maxRight: 366 }), null);  // 8px 阈值内
assert.strictEqual(decideViewport({ ...base, rewritten: true, scrollWidth: 2000, maxRight: 2000 }), null);
assert.strictEqual(decideViewport({ ...base, hasMobileViewport: false, scrollWidth: 2000, maxRight: 2000 }), null);
```

Run: `node tools/page_scroll_adapt_check.js`
Expected: `page_scroll_adapt_check passed`

- [ ] **Step 3: 写 `page_size_report.js` 并做语法检查**

行为：`report()` 取 `documentElement` 与 `body` 的 `scrollWidth`/`scrollHeight` 最大值，并至少取 `documentElement.clientWidth/clientHeight`，调用 `window.MagicBoxPage.reportSize(width, height)`（桥不存在时直接返回）；`schedule()` 用 250ms 定时器去抖；`start()` 立即 `report()` 一次，存在 `ResizeObserver` 时观察 `documentElement` 与 `body` 变化调用 `schedule`，否则 `setInterval(schedule, 1000)`；用 `started` 标志保证只启动一次；触发时机为 `load`（已 complete 则立即）加 `setTimeout(start, 1000)`。

Run: `node --check app/src/main/assets/page_size_report.js`
Expected: 无输出、退出码 0

---

### Task 3: `PageScrollHost` 外层双向滚动容器

**Files:**
- Create: `app/src/main/java/com/magicbox/webview/PageScrollHost.java`

**Interfaces:**
- Consumes: `MainActivity` 传入已配置好的 `WebView`。
- Produces:
  - `PageScrollHost(Context context, WebView webView)`
  - `WebView getWebView()`
  - `void updateContentSize(double widthCss, double heightCss)`
  - `void resetForNewPage()`
  - 常量 `DESKTOP_WIDTH_CSS = 1280`、`MAX_WIDTH_CSS = 4096`、`BRIDGE_NAME = "MagicBoxPage"`

- [ ] **Step 1: 实现 `PageScrollHost`**

继承 `FrameLayout`。构造：`super(context)`；保存 `webView`；创建 `HorizontalScrollView` 与 `ScrollView`，两者都 `setScrollbarFadingEnabled(false)`、`setFillViewport(false)`；横向容器 `setHorizontalScrollBarEnabled(true)`，纵向容器 `setVerticalScrollBarEnabled(true)`；`verticalScroll.addView(webView, new ScrollView.LayoutParams(px, px))`，`horizontalScroll.addView(verticalScroll, new HorizontalScrollView.LayoutParams(WRAP_CONTENT, MATCH_PARENT))`，`addView(horizontalScroll, MATCH_PARENT, MATCH_PARENT)`；`webView.addJavascriptInterface(new PageBridge(), BRIDGE_NAME)`；最后 `applySize()`。

`applySize()`（主线程）：`density = getResources().getDisplayMetrics().density`；`widthPx = round(min(contentWidthCss, MAX_WIDTH_CSS) * density)`；`heightPx = round(max(contentHeightCss, 1) * density)`；宿主高度取 `getHeight() > 0 ? getHeight() : displayMetrics.heightPixels`，`heightPx = max(heightPx, 宿主高度)`；与当前 `webView.getLayoutParams()` 相同则返回，否则 `webView.setLayoutParams(new ScrollView.LayoutParams(widthPx, heightPx))`。

`updateContentSize`：`widthCss` 取 `ceil`，只增不减（每页内 `contentWidthCss = max(contentWidthCss, min(ceil(widthCss), MAX_WIDTH_CSS))`，初始 `DESKTOP_WIDTH_CSS`）；`contentHeightCss = max(0, ceil(heightCss))`；调 `applySize()`；对 `NaN`/负数直接忽略。

`resetForNewPage()`：恢复 `contentWidthCss = DESKTOP_WIDTH_CSS`、`contentHeightCss = 0`，`applySize()`。

`PageBridge` 为内部类，方法 `@JavascriptInterface public void reportSize(double widthCss, double heightCss)` 通过主线程 `Handler` `post(() -> updateContentSize(widthCss, heightCss))`。

`onSizeChanged` 里调用 `applySize()`（键盘弹出导致宿主变矮时只调尺寸）。

- [ ] **Step 2: 构建**

Run: `ANDROID_HOME=/tmp/android-sdk /home/sorc/tools/gradle-8.7/bin/gradle --offline --console=plain assembleDebug`
Expected: `BUILD SUCCESSFUL`

---

### Task 4: `MainActivity` 接入页面根视图与四种模式

**Files:**
- Modify: `app/src/main/java/com/magicbox/webview/MainActivity.java`

**Interfaces:**
- Consumes: `PageScrollMode`、`PageScrollHost`、两个 `assets/` 脚本。
- Produces:
  - `private static final class ServerPage { final WebView webView; final View root; }`
  - `private final Map<String, ServerPage> profileWebViews`
  - `private ServerPage createPage(ServerProfile profile)`
  - `private ServerPage ensureWebView(ServerProfile profile)`
  - `private void configureWebView(WebView webView, ServerProfile profile)`
  - `private void showProfile(ServerProfile profile, boolean forceReload, String initialUrl)` 与保留的 2 参重载
  - `private String readAsset(String name)`

- [ ] **Step 1: 替换页面持有结构**

`ServerPage` 内嵌类放在 `ServerProfile` 附近。`profileWebViews` 改为 `Map<String, ServerPage>`。逐处更新：
- `reattachWebViews()`：遍历 `ServerPage page`，`attachWebView(page.root)`，`page.root.setVisibility(...)`，`page.webView.setBackgroundColor(...)`，`activeWebView = pageOfSelected == null ? null : pageOfSelected.webView`，`page.root.bringToFront()`。
- `applyThemeInPlace()`：`detachWebView(page.root)`。
- `createPage(ServerProfile profile)`：创建 `AutofillWebView`，调 `configureWebView(view, profile)`，设背景色；`View root = view;` 当 `profile.pageScrollMode == PageScrollMode.MODE_NATIVE` 时 `root = new PageScrollHost(this, view)`；返回 `new ServerPage(view, root)`。
- `ensureWebView(ServerProfile)`：存在返回已有，否则 `createPage(profile)` 放入 map。
- `attachWebView(View view)` 签名改为 `View`（原逻辑不变）。
- `releaseWebView(String)`：`ServerPage page = profileWebViews.remove(profileId)`，`detachWebView(page.root)`，`page.webView.stopLoading()`、`destroy()`，`activeWebView == page.webView` 时置空。
- `restoreWebState`：用 `ensureWebView(selected)` 返回的 `page`，`attachWebView(page.root)`、`page.root.setVisibility(VISIBLE)`、`activeWebView = page.webView`，`restoreState` 仍调 `page.webView.restoreState(...)`。
- `showProfile(ServerProfile profile, boolean forceReload, String initialUrl)`：`String targetUrl = TextUtils.isEmpty(initialUrl) ? profile.url : initialUrl;`；新建分支 `createPage` → `put` → `attachWebView(page.root)` → `page.webView.loadUrl(targetUrl)`；已有分支 `attachWebView(page.root)`，`forceReload` 时 `loadUrl(targetUrl)`；切走旧页时通过 `profileWebViews.get(previousId)` 取旧页 `root` 做 `GONE`，`activeWebView = page.webView`、`page.root.setVisibility(VISIBLE)`、`page.root.bringToFront()`；其余逻辑保持。保留 2 参 `showProfile(profile, forceReload)` 委托 `showProfile(profile, forceReload, null)`。

- [ ] **Step 2: 按模式配置 WebView**

`configureWebView(WebView webView, ServerProfile profile)` 在原有公共设置之后追加：
- `MODE_ZOOM` 或 `MODE_AUTO`：`settings.setSupportZoom(true)`、`settings.setBuiltInZoomControls(true)`、`settings.setDisplayZoomControls(false)`；`webView.setHorizontalScrollBarEnabled(true)`、`setVerticalScrollBarEnabled(true)`、`setScrollbarFadingEnabled(false)`。
- `MODE_AUTO`：`settings.setLoadWithOverviewMode(false)`。
- `MODE_NATIVE`：`settings.setLoadWithOverviewMode(false)`，并关闭 WebView 自身滚动条（`setHorizontalScrollBarEnabled(false)`、`setVerticalScrollBarEnabled(false)`），不开启缩放。
- 脚本注入：`auto` 用 `page_scroll_adapt.js`，`native` 用 `page_size_report.js`；在 `WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)` 时 `WebViewCompat.addDocumentStartJavaScript(webView, script, Collections.singleton("*"))`（异常时吞掉并标记未注册）；`onPageFinished` 中若未注册成功则 `view.evaluateJavascript(script, null)`。脚本文本通过 `readAsset(name)` 读取并缓存到字段 `pageScrollAdaptScript` / `pageSizeReportScript`，读取失败返回空串。
- `onPageStarted` 中当 `profile.pageScrollMode == PageScrollMode.MODE_NATIVE` 时取 `profileWebViews.get(profile.id)`，若其 `root` 是 `PageScrollHost` 则调 `resetForNewPage()`。

- [ ] **Step 3: 构建**

Run: `ANDROID_HOME=/tmp/android-sdk /home/sorc/tools/gradle-8.7/bin/gradle --offline --console=plain assembleDebug`
Expected: `BUILD SUCCESSFUL`

---

### Task 5: 服务器编辑对话框的模式选择与切换逻辑

**Files:**
- Modify: `app/src/main/res/values/strings.xml`
- Modify: `app/src/main/res/layout/dialog_edit_server.xml`
- Modify: `app/src/main/java/com/magicbox/webview/MainActivity.java`（`showEditServerDialog`）

**Interfaces:**
- Consumes: `PageScrollMode`、`showProfile(profile, forceReload, initialUrl)`、`profileWebViews`。
- Produces: 界面控件 `R.id.pageScrollSpinner`、资源 `R.array.page_scroll_options`、`R.string.server_page_scroll`、`R.string.server_page_scroll_helper`；辅助方法 `private String currentPageUrl(ServerProfile profile)`。

- [ ] **Step 1: 加资源**

`strings.xml` 新增 `server_page_scroll`（`网页显示`）、`server_page_scroll_helper`（`默认保持现有行为；自动适配会识别未适配移动端的页面并按桌面宽度展开；仅缩放只开启双指缩放和滚动条；外层双向滚动由外壳把页面完整铺开并提供滚动条。`），以及 `page_scroll_options` 数组，顺序固定为 `默认（当前行为）`、`自动适配`、`仅缩放与滚动条`、`外层双向滚动`。

- [ ] **Step 2: 改布局**

`dialog_edit_server.xml` 最外层改为 `ScrollView`（`match_parent` × `wrap_content`），里面保留原 `LinearLayout`（背景、padding、orientation 不变）。在 URL 说明文字之后插入“网页显示”字段标签、`Spinner`（id `pageScrollSpinner`，样式照 `sessionTimeoutSpinner`：高 44dp、`bg_input` 背景、`popupBackground="?attr/mbColorSurfaceRaised"`、`spinnerMode="dropdown"`、14sp 文字色 `?attr/mbColorTextPrimary`）、以及说明文字。

- [ ] **Step 3: 接入对话框**

`showEditServerDialog`：
- 找到 `pageScrollSpinner`，用 `ArrayAdapter.createFromResource(this, R.array.page_scroll_options, android.R.layout.simple_spinner_item)` 设置适配器，`setSelection(PageScrollMode.indexOf(profile == null ? PageScrollMode.MODE_DEFAULT : profile.pageScrollMode), false)`。
- 保存时 `int pageScrollMode = PageScrollMode.modeAt(pageScrollSpinner.getSelectedItemPosition());`；新建 profile 传入该值。
- 编辑时 `boolean modeChanged = profile.pageScrollMode != pageScrollMode; profile.pageScrollMode = pageScrollMode;`。
- 当前服务器分支：`if (urlChanged || modeChanged) { String reloadUrl = urlChanged ? profile.url : currentPageUrl(profile); releaseWebView(profile.id); showProfile(profile, true, reloadUrl); } else { saveProfiles(); }`。
- 非当前分支：`if (urlChanged || modeChanged || !profile.keepSession) releaseWebView(profile.id);`，其余（`idleTracker.updateTimeout` + `expireIdleSessions`）不变。
- `currentPageUrl(ServerProfile profile)`：`activeWebView != null ? activeWebView.getUrl() : null`，为空或等于 `about:blank` 时返回 `profile.url`。

- [ ] **Step 4: 构建**

Run: `ANDROID_HOME=/tmp/android-sdk /home/sorc/tools/gradle-8.7/bin/gradle --offline --console=plain assembleDebug`
Expected: `BUILD SUCCESSFUL`

---

### Task 6: 全量验证

**Files:**
- 无新增；核对前述任务产物。

- [ ] **Step 1: 运行全部检查**

Run: `javac -d /tmp/magicbox-scroll-test tools/PageScrollModeCheck.java app/src/main/java/com/magicbox/webview/PageScrollMode.java && java -cp /tmp/magicbox-scroll-test com.magicbox.webview.PageScrollModeCheck && node tools/page_scroll_adapt_check.js && node --check app/src/main/assets/page_size_report.js`
Expected: `PageScrollModeCheck passed`、`page_scroll_adapt_check passed`、退出码 0

- [ ] **Step 2: 构建 APK**

Run: `ANDROID_HOME=/tmp/android-sdk /home/sorc/tools/gradle-8.7/bin/gradle --offline --console=plain assembleDebug`
Expected: `BUILD SUCCESSFUL`，`app/build/outputs/apk/debug/app-debug.apk` 存在

- [ ] **Step 3: 真机手工核对清单（交给用户）**

- 默认模式打开宽页面：与改动前表现一致，无滚动条、无缩放。
- 自动适配打开宽页面：出现双向滚动条，可左右拖动到右侧内容，可点右侧控件；已适配页面不变形。
- 仅缩放：可双指缩放，滚动条常显，页面未改写。
- 外层双向滚动：可拖到页面最右和最下，滚动条常显；输入框可点击。
- 页面内导航到子页后切换模式：重载的是子页地址而不是服务器地址。
- 旧配置升级：原有服务器模式显示为“默认（当前行为）”。
