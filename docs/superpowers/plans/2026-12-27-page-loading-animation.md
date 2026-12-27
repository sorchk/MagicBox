# 页面加载动效 Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use subagent-driven-development or executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 打开或刷新网页时显示顶部紫→橙渐变进度条与网页区域正中的白色圆形加载圈。

**Architecture:** 新增纯 Java 的 `PageLoadingState` 管理加载生命周期与最短显示时间；新增自定义 `View` `PageLoadingOverlay` 负责进度条、加载圈绘制与淡入淡出；`MainActivity` 用 `WebChromeClient.onProgressChanged`、`WebViewClient` 回调驱动指示器，且只在 `view == activeWebView` 时更新。

**Tech Stack:** Android 原生 Java 17、自定义 `View`/`Canvas`、`ValueAnimator`、`Handler`、`javac` 纯 Java 检查。

**Spec:** `docs/superpowers/specs/2026-12-27-page-loading-animation-design.md`

## Global Constraints

- minSdk 26，compileSdk 35，Java 17；不新增依赖；不向网页注入脚本。
- 进度条：高 3dp，横向渐变 `#8B5CF6` → `#F97316`，位于网页区域最上沿；不随主题变色。
- 加载圈：白色实心圆 `#FFFFFF` 直径 44dp，柔和阴影（下移 3dp 的径向渐变，不用软件层），中心深色小点 `#111827` 直径 6dp，绕中心 10dp 半径旋转，周期 900ms；位于网页区域正中；不随主题变色。
- 状态参数：进度 clamp 到 0–100；最短显示 300ms；淡入 120ms；淡出 180ms。
- 指示器仅在 `view == activeWebView` 时更新；不设 clickable，不拦截触摸。
- 当前环境没有真机或模拟器：视觉与触控由用户在手机上确认。
- 验证构建：`ANDROID_HOME=/tmp/android-sdk /home/sorc/tools/gradle-8.7/bin/gradle --offline --console=plain assembleDebug`（期望 `BUILD SUCCESSFUL`）。
- 工作区有无关未跟踪文件；每个任务只按路径提交本任务涉及的文件。

## Review Focus

- `onProgressChanged(10)` 先于 `onPageStarted` 到达：仍要显示并停在 10%（状态检查 `progress before start`）。
- 隐藏/复位后残留的进度回调与完成回调：不得重新点亮指示器（状态检查 `hidden 100 ignored`、`idle finish ignored`；Activity 侧用 active 过滤，手工切换服务确认）。
- 重复的 `onPageFinished` 或从未开始就完成：不得延长或凭空显示（状态检查）。
- 进度越界（负数、超过 100）：进度条不得反向或超出右边界（状态检查 clamp）。
- 极快加载（<300ms）：至少显示 300ms 再淡出；期间新导航重新开始最短计时（状态检查）。
- 加载圈显示时网页仍可点击（手工确认）。

---

### Task 1: 加载状态机与纯 Java 检查

**Files:**
- Create: `app/src/main/java/com/magicbox/webview/PageLoadingState.java`
- Create: `tools/PageLoadingStateCheck.java`

**Interfaces:**
- Produces（不依赖 Android）：
  - `public final class PageLoadingState`
  - `public static final int COMPLETE_PROGRESS = 100`
  - `public static final long MIN_VISIBLE_MS = 300L`
  - `public void reset()`
  - `public void pageStarted(long nowMs)`
  - `public boolean progress(int percent, long nowMs)`
  - `public boolean pageFinished()`
  - `public boolean isVisible()`
  - `public boolean isLoading()`
  - `public int progress()`
  - `public long millisUntilFade(long nowMs)`
  - `public void hide()`

- [ ] **Step 1: 写失败的检查脚本**

`tools/PageLoadingStateCheck.java`：

```java
package com.magicbox.webview;

public final class PageLoadingStateCheck {
    public static void main(String[] args) {
        PageLoadingState state = new PageLoadingState();
        check(!state.isVisible() && !state.isLoading() && state.progress() == 0,
                "fresh hidden");
        check(state.millisUntilFade(1000L) == -1L, "hidden has no fade delay");
        check(!state.progress(100, 1000L), "idle 100 ignored");
        check(!state.pageFinished(), "idle finish ignored");

        state.pageStarted(1000L);
        check(state.isVisible() && state.isLoading() && state.progress() == 0,
                "started visible loading at 0");
        check(state.millisUntilFade(1000L) == 300L, "minimum at start");
        check(state.millisUntilFade(1299L) == 1L, "one ms before minimum");
        check(state.millisUntilFade(1300L) == 0L, "minimum elapsed");
        check(state.millisUntilFade(5000L) == 0L, "long elapsed clamps to zero");
        check(state.progress(37, 1100L) && state.progress() == 37, "mid progress");
        check(state.isLoading() && state.millisUntilFade(5000L) == -1L,
                "loading never fades");
        check(state.progress(-5, 1200L) && state.progress() == 0, "negative clamps");
        check(state.progress(250, 1300L) && state.progress() == 100, "over 100 clamps");
        check(!state.isLoading() && state.isVisible(), "100 finishes while visible");
        check(state.millisUntilFade(1300L) == 0L, "min fell while loading");
        check(!state.pageFinished(), "finish after 100 ignored");
        state.hide();
        check(!state.isVisible() && state.progress() == 0, "hide resets");
        check(!state.progress(100, 2000L), "hidden 100 ignored");
        check(!state.pageFinished(), "hidden finish ignored");

        state.pageStarted(3000L);
        check(state.pageFinished() && state.progress() == 100, "finish fills to 100");
        check(!state.isLoading() && state.isVisible(), "finish stays visible");
        check(state.millisUntilFade(3100L) == 200L, "finish waits minimum");
        check(!state.pageFinished(), "second finish ignored");
        check(state.progress(100, 3200L), "late 100 while visible");
        check(state.millisUntilFade(3200L) == 100L, "late 100 keeps timing");

        state.pageStarted(3100L);
        state.progress(60, 3150L);
        state.pageStarted(3200L);
        check(state.isLoading() && state.progress() == 0, "restart resets progress");
        check(state.millisUntilFade(3300L) == 200L, "restart resets minimum");
        state.progress(100, 3300L);
        check(state.millisUntilFade(3400L) == 100L, "restart window after finish");
        state.hide();

        check(state.progress(10, 5000L), "progress before start shows");
        check(state.isVisible() && state.isLoading() && state.progress() == 10,
                "progress starts load");
        check(state.millisUntilFade(5100L) == 200L, "progress start minimum");
        state.hide();

        state.pageStarted(6000L);
        state.progress(100, 6050L);
        check(state.progress(20, 6100L), "below 100 after finish restarts");
        check(state.isLoading() && state.progress() == 20, "restarted loading");
        check(state.millisUntilFade(6400L) == 0L, "restart elapsed minimum");
        state.hide();
        check(!state.isVisible() && state.progress() == 0, "hide after restart");
        check(state.millisUntilFade(7000L) == -1L, "hidden after restart");
        System.out.println("PageLoadingStateCheck passed");
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
```

- [ ] **Step 2: 运行检查确认失败**

Run: `rm -rf /tmp/magicbox-loading-check && mkdir -p /tmp/magicbox-loading-check && javac -d /tmp/magicbox-loading-check tools/PageLoadingStateCheck.java app/src/main/java/com/magicbox/webview/PageLoadingState.java`
Expected: FAIL，`cannot find symbol` 指向 `PageLoadingState`（文件尚不存在）。

- [ ] **Step 3: 实现 `PageLoadingState`**

字段：`boolean loading`、`boolean visible`、`int progress`、`long shownAtMs`。语义：

- `reset()` / `hide()`：`loading=false`、`visible=false`、`progress=0`、`shownAtMs=0L`。
- `pageStarted(nowMs)`：`loading=true`、`visible=true`、`progress=0`、`shownAtMs=nowMs`（已显示时也重置进度和最短显示计时）。
- `progress(percent, nowMs)`：先 clamp 到 0–100。结果为 100 时：若 `!visible` 返回 `false`（不改状态）；否则 `loading=false`、`progress=100`，返回 `true`（不改 `shownAtMs`）。小于 100 时：若 `!loading` 则按 `pageStarted(nowMs)` 重新开始（含 `shownAtMs=nowMs`）；然后 `progress=clamped`，返回 `true`。
- `pageFinished()`：若 `!loading` 返回 `false`（不显示、不延长时间）；否则 `loading=false`、`progress=100`，返回 `true`。
- `millisUntilFade(nowMs)`：`loading || !visible` 时返回 `-1L`；否则返回 `Math.max(0L, shownAtMs + MIN_VISIBLE_MS - nowMs)`。

- [ ] **Step 4: 运行检查确认通过**

Run: `rm -rf /tmp/magicbox-loading-check && mkdir -p /tmp/magicbox-loading-check && javac -d /tmp/magicbox-loading-check app/src/main/java/com/magicbox/webview/PageLoadingState.java tools/PageLoadingStateCheck.java && java -cp /tmp/magicbox-loading-check com.magicbox.webview.PageLoadingStateCheck`
Expected: `PageLoadingStateCheck passed`

- [ ] **Step 5: Commit**

```bash
git add -- app/src/main/java/com/magicbox/webview/PageLoadingState.java tools/PageLoadingStateCheck.java
git commit -m "feat: add page loading state machine" -- app/src/main/java/com/magicbox/webview/PageLoadingState.java tools/PageLoadingStateCheck.java
```

---

### Task 2: 加载动效视图与布局

**Files:**
- Create: `app/src/main/java/com/magicbox/webview/PageLoadingOverlay.java`
- Modify: `app/src/main/res/layout/activity_main.xml`（在 `webArea` 的 `KeyPanelOverlay` 之前加入 overlay）

**Interfaces:**
- Consumes: 无。
- Produces：`public final class PageLoadingOverlay extends View`，两个构造
  `PageLoadingOverlay(Context context)`、`PageLoadingOverlay(Context context, AttributeSet attrs)`，
  以及 `public void showLoading(int progress)`、`public void setProgress(int progress)`、
  `public void fadeOut()`、`public void hideImmediately()`。

- [ ] **Step 1: 实现 `PageLoadingOverlay`**

常量与绘制按 Global Constraints。要点：

- 构造：抗锯齿 `Paint`，`setWillNotDraw(false)`，不设 clickable。
- `onSizeChanged(w, h, oldw, oldh)`：创建/更新 `LinearGradient(0, 0, w, 0, 0xFF8B5CF6, 0xFFF97316, CLAMP)` 给进度条 `Paint`；按 `w/2`、`h/2` 计算加载圈圆心并创建阴影 `RadialGradient(cx, cy + 3dp, 32dp, {0x30000000, 0x00000000}, null, CLAMP)`。
- `onDraw`：`progress > 0` 时画 `Rect(0, 0, w * progress / 100f, 3dp)`；画阴影圆（半径 32dp，圆心下移 3dp）；画白色圆（半径 22dp，圆心正中）；按 `spinnerAngle` 画深色小点（圆心 + 10dp 半径的圆周上，点半径 3dp）。
- 加载动画：`ValueAnimator.ofFloat(0f, 360f)`，`SPIN_MS=900`，`LinearInterpolator`，`INFINITE` + `RESTART`，更新 `spinnerAngle` 后 `invalidate()`。
- `showLoading(int progress)`：`progress` clamp 到 0–100；`animate().cancel()`；若当前 `getVisibility() != VISIBLE` 则 `setVisibility(VISIBLE)`、`setAlpha(0f)` 并 `animate().alpha(1f).setDuration(120)`；否则 `setAlpha(1f)`；启动加载圈动画（若未运行）；`invalidate()`。
- `setProgress(int progress)`：clamp 后仅 `invalidate()`。
- `fadeOut()`：仅在 `getVisibility() == VISIBLE` 时；`animate().cancel()`；`animate().alpha(0f).setDuration(180)`，结束回调里 `setVisibility(GONE)`、`setAlpha(1f)`、`progress=0`、停止加载圈动画并 `invalidate()`。
- `hideImmediately()`：`animate().cancel()`、停止加载圈动画、`setVisibility(GONE)`、`setAlpha(1f)`、`progress=0`、`spinnerAngle=0f`、`invalidate()`。
- `onDetachedFromWindow()`：取消 `animate()` 并停止加载圈动画，再调用 `super`。

- [ ] **Step 2: 加入布局**

在 `app/src/main/res/layout/activity_main.xml` 的 `webArea` `FrameLayout` 内，放在 `webViewContainer` 之后、`KeyPanelOverlay` 之前：

```xml
<com.magicbox.webview.PageLoadingOverlay
    android:id="@+id/pageLoadingOverlay"
    android:layout_width="match_parent"
    android:layout_height="match_parent"
    android:importantForAccessibility="no"
    android:visibility="gone" />
```

- [ ] **Step 3: 构建验证**

Run: `ANDROID_HOME=/tmp/android-sdk /home/sorc/tools/gradle-8.7/bin/gradle --offline --console=plain assembleDebug`
Expected: `BUILD SUCCESSFUL`，且 `app/build/outputs/apk/debug/app-debug.apk` 存在。

- [ ] **Step 4: Commit**

```bash
git add -- app/src/main/java/com/magicbox/webview/PageLoadingOverlay.java app/src/main/res/layout/activity_main.xml
git commit -m "feat: add page loading overlay view" -- app/src/main/java/com/magicbox/webview/PageLoadingOverlay.java app/src/main/res/layout/activity_main.xml
```

---

### Task 3: 接入 MainActivity 的加载回调

**Files:**
- Modify: `app/src/main/java/com/magicbox/webview/MainActivity.java`

**Interfaces:**
- Consumes: Task 1 的 `PageLoadingState` 全部方法；Task 2 的 `PageLoadingOverlay.showLoading`、`setProgress`、`fadeOut`、`hideImmediately`。
- Produces: 无（只接线）。

- [ ] **Step 1: 字段与视图绑定**

在 `MainActivity` 字段区（`activeWebView` 附近）加入：

```java
private PageLoadingOverlay pageLoadingOverlay;
private final PageLoadingState pageLoadingState = new PageLoadingState();
private final Handler pageLoadingHandler = new Handler(Looper.getMainLooper());
private final Runnable pageLoadingFadeRunnable = this::fadeOutPageLoading;
```

在 `bindShellViews()` 中 `webViewContainer = findViewById(R.id.webViewContainer);` 之后加入：

```java
pageLoadingOverlay = findViewById(R.id.pageLoadingOverlay);
pageLoadingHandler.removeCallbacks(pageLoadingFadeRunnable);
pageLoadingState.reset();
if (pageLoadingOverlay != null) {
    pageLoadingOverlay.hideImmediately();
}
```

- [ ] **Step 2: 写更新方法**

在 `MainActivity` 中加入：

```java
private void resetPageLoading() {
    pageLoadingHandler.removeCallbacks(pageLoadingFadeRunnable);
    pageLoadingState.reset();
    if (pageLoadingOverlay != null) {
        pageLoadingOverlay.hideImmediately();
    }
}

private void handlePageLoadStarted(WebView view) {
    if (view != activeWebView || pageLoadingOverlay == null) {
        return;
    }
    pageLoadingHandler.removeCallbacks(pageLoadingFadeRunnable);
    pageLoadingState.pageStarted(SystemClock.elapsedRealtime());
    pageLoadingOverlay.showLoading(pageLoadingState.progress());
}

private void handlePageLoadProgress(WebView view, int percent) {
    if (view != activeWebView || pageLoadingOverlay == null) {
        return;
    }
    if (!pageLoadingState.progress(percent, SystemClock.elapsedRealtime())) {
        return;
    }
    pageLoadingHandler.removeCallbacks(pageLoadingFadeRunnable);
    pageLoadingOverlay.showLoading(pageLoadingState.progress());
    if (!pageLoadingState.isLoading()) {
        schedulePageLoadingFade();
    }
}

private void handlePageLoadFinished(WebView view) {
    if (view != activeWebView || pageLoadingOverlay == null) {
        return;
    }
    if (!pageLoadingState.pageFinished()) {
        return;
    }
    pageLoadingHandler.removeCallbacks(pageLoadingFadeRunnable);
    pageLoadingOverlay.setProgress(pageLoadingState.progress());
    schedulePageLoadingFade();
}

private void schedulePageLoadingFade() {
    long delay = pageLoadingState.millisUntilFade(SystemClock.elapsedRealtime());
    if (delay < 0L) {
        return;
    }
    pageLoadingHandler.removeCallbacks(pageLoadingFadeRunnable);
    if (delay == 0L) {
        fadeOutPageLoading();
    } else {
        pageLoadingHandler.postDelayed(pageLoadingFadeRunnable, delay);
    }
}

private void fadeOutPageLoading() {
    pageLoadingHandler.removeCallbacks(pageLoadingFadeRunnable);
    if (pageLoadingState.isLoading() || !pageLoadingState.isVisible()) {
        return;
    }
    pageLoadingState.hide();
    if (pageLoadingOverlay != null) {
        pageLoadingOverlay.fadeOut();
    }
}
```

- [ ] **Step 3: 接上回调与切换重置**

- `configureWebView` 的 `WebViewClient.onPageStarted` 末尾：`handlePageLoadStarted(view);`
- `WebViewClient.onPageFinished` 末尾：`handlePageLoadFinished(view);`
- `WebViewClient.onReceivedError` 的 `if (request.isForMainFrame())` 分支内（现有 Toast 旁边）：`handlePageLoadFinished(view);`
- `WebChromeClient` 增加：

```java
@Override
public void onProgressChanged(WebView view, int newProgress) {
    super.onProgressChanged(view, newProgress);
    handlePageLoadProgress(view, newProgress);
}
```

- `showProfile(ServerProfile profile, boolean forceReload, String initialUrl)` 开头、`if (profile == null) return;` 之后调用 `resetPageLoading();`（在 `loadUrl` 之前；切回不重新加载的保持会话页面时保持隐藏，新加载由回调重新显示）。
- `onDestroy()` 中 `idleHandler.removeCallbacksAndMessages(null);` 之前加入：

```java
pageLoadingHandler.removeCallbacksAndMessages(null);
if (pageLoadingOverlay != null) {
    pageLoadingOverlay.hideImmediately();
}
```

- [ ] **Step 4: 运行检查与构建**

Run:
```
rm -rf /tmp/magicbox-loading-check && mkdir -p /tmp/magicbox-loading-check && javac -d /tmp/magicbox-loading-check app/src/main/java/com/magicbox/webview/PageLoadingState.java tools/PageLoadingStateCheck.java && java -cp /tmp/magicbox-loading-check com.magicbox.webview.PageLoadingStateCheck
ANDROID_HOME=/tmp/android-sdk /home/sorc/tools/gradle-8.7/bin/gradle --offline --console=plain assembleDebug
git diff --check
```
Expected: `PageLoadingStateCheck passed`；`BUILD SUCCESSFUL`；`git diff --check` 无输出。

- [ ] **Step 5: 手工验收清单（交给用户在手机上确认）**

- 首次打开服务：顶栏下方出现紫→橙细线从 0 延伸，网页正中白色圆点转动，完成后淡出。
- 点顶栏刷新：再次出现；页面内点击链接跳转：出现。
- 切到开启「会话保持」的服务再切回（不重载）：不出现动效。
- 深色主题效果一致；加载圈显示时网页可正常点击。
- 极快加载（缓存页）仍可见短暂动效，不闪一帧就消失。

- [ ] **Step 6: Commit**

```bash
git add -- app/src/main/java/com/magicbox/webview/MainActivity.java
git commit -m "feat: show page loading animation on web load" -- app/src/main/java/com/magicbox/webview/MainActivity.java
```
