# 服务器会话空闲超时 Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 为每个服务器的“会话保持”增加独立的最长空闲时间，离开后计时，超时自动销毁 WebView。

**Architecture:** 用纯 Java 的 `SessionTimeoutPolicy` 集中校验超时选项，用 `SessionIdleTracker` 记录隐藏页面及其 `elapsedRealtime` 起点；`MainActivity` 在主线程 Handler 上按最近截止时间唤醒，到期释放对应 WebView，切回未到期页面时清零计时。

**Tech Stack:** Android 原生 Java 17、`WebView`、`SharedPreferences` + JSON、`Handler`/`Looper`、`SystemClock.elapsedRealtime()`。

**Spec:** `docs/superpowers/specs/2026-12-26-session-idle-timeout-design.md`

## Global Constraints

- minSdk 26，compileSdk 35，Java 17。
- 不新增依赖，不改变 KeepAliveService。
- 默认超时 480 分钟；选项固定为 5、15、30、60、120、240、480、1440、4320、10080 分钟及 -1（永不过期）。
- 当前显示的服务器不进入空闲集合；只有切走已开启会话保持的服务器才记录 `hiddenAt`。
- 仓库没有 `.git` 元数据，不执行 git commit；每个任务以编译/检查命令验证。

## Review Focus

- 隐藏服务器到期后再选中它：必须先销毁旧 WebView 再按地址重新加载，不能把过期页面恢复出来。
- 当前显示服务器超过截止时间：不能被销毁。
- 主题切换或旋转后：隐藏页面的 `hiddenAt` 与 Handler 调度不能被重置。
- 应用后台停留后回到前台：已过期的隐藏页面必须在 `onResume` 被清理。
- 编辑隐藏服务器超时：改短可能立即到期，改“永不过期”要取消调度，关闭会话保持要销毁页面。

---

### Task 1: 纯 Java 超时策略与跟踪器

**Files:**
- Create: `app/src/main/java/com/magicbox/webview/SessionTimeoutPolicy.java`
- Create: `app/src/main/java/com/magicbox/webview/SessionIdleTracker.java`
- Create: `tools/SessionIdleTimeoutCheck.java`

**Interfaces:**
- Consumes: 无。
- Produces:
  - `SessionTimeoutPolicy.DEFAULT_MINUTES = 480L`，`SessionTimeoutPolicy.NEVER_MINUTES = -1L`
  - `long[] optionMinutes()`（返回副本），`long normalize(long minutes)`，`int indexOf(long minutes)`，`long minutesAt(int index)`
  - `long deadlineMillis(long hiddenAt, long minutes)`，`boolean isExpired(long hiddenAt, long now, long minutes)`
  - `SessionIdleTracker.hide(String profileId, long now, long timeoutMinutes)`、`show(String)`、`remove(String)`、`updateTimeout(String, long)`、`List<String> expire(long now)`、`long nextDeadline(long now)`、`boolean isHidden(String)`

- [ ] **Step 1: 写失败的检查程序**

创建 `tools/SessionIdleTimeoutCheck.java`：

```java
package com.magicbox.webview;

import java.util.Arrays;

public final class SessionIdleTimeoutCheck {
    private static final long MINUTE = 60_000L;

    public static void main(String[] args) {
        check(Arrays.equals(SessionTimeoutPolicy.optionMinutes(),
                new long[] {5, 15, 30, 60, 120, 240, 480, 1440, 4320, 10080, -1}),
                "option order");
        check(SessionTimeoutPolicy.normalize(0) == 480, "zero -> default");
        check(SessionTimeoutPolicy.normalize(999) == 480, "unknown -> default");
        check(SessionTimeoutPolicy.normalize(-1) == -1, "never");
        check(SessionTimeoutPolicy.normalize(15) == 15, "valid");
        check(SessionTimeoutPolicy.minutesAt(SessionTimeoutPolicy.indexOf(1440)) == 1440,
                "index roundtrip");
        check(SessionTimeoutPolicy.indexOf(480) == 6, "default index");
        check(!SessionTimeoutPolicy.isExpired(1_000L, 1_000L + 479 * MINUTE, 480),
                "before deadline");
        check(SessionTimeoutPolicy.isExpired(1_000L, 1_000L + 480 * MINUTE, 480),
                "at deadline");
        check(!SessionTimeoutPolicy.isExpired(1_000L, Long.MAX_VALUE / 2, -1),
                "never expires");

        SessionIdleTracker tracker = new SessionIdleTracker();
        long t0 = 100_000L;
        tracker.hide("a", t0, 5);
        tracker.hide("b", t0 + MINUTE, 30);
        check(tracker.isHidden("a") && tracker.isHidden("b"), "both hidden");
        check(tracker.nextDeadline(t0) == t0 + 5 * MINUTE, "earliest deadline");
        check(tracker.expire(t0 + 4 * MINUTE).isEmpty(), "none due");
        check(tracker.expire(t0 + 5 * MINUTE).equals(Arrays.asList("a")), "a due");
        check(!tracker.isHidden("a") && tracker.isHidden("b"), "a removed");
        tracker.updateTimeout("b", 2);
        check(tracker.expire(t0 + 5 * MINUTE).equals(Arrays.asList("b")),
                "shorter timeout expires immediately");
        tracker.hide("c", t0, -1);
        check(tracker.nextDeadline(t0 + 10_000 * MINUTE) == Long.MAX_VALUE,
                "never has no deadline");
        check(tracker.expire(t0 + 10_000 * MINUTE).isEmpty(), "never not expired");
        tracker.show("c");
        check(!tracker.isHidden("c"), "show clears");
        tracker.hide("d", t0, -1);
        tracker.updateTimeout("d", 10);
        check(tracker.expire(t0 + 10 * MINUTE).equals(Arrays.asList("d")),
                "never -> finite uses original hiddenAt");
        System.out.println("SessionIdleTimeoutCheck passed");
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
```

- [ ] **Step 2: 运行检查，确认编译失败**

Run: `javac -d /tmp/magicbox-timeout-test tools/SessionIdleTimeoutCheck.java app/src/main/java/com/magicbox/webview/SessionTimeoutPolicy.java app/src/main/java/com/magicbox/webview/SessionIdleTracker.java`
Expected: 编译失败，提示找不到 `SessionTimeoutPolicy` / `SessionIdleTracker`。

- [ ] **Step 3: 实现策略类**

`SessionTimeoutPolicy` 中按顺序定义选项数组 `{5, 15, 30, 60, 120, 240, 480, 1440, 4320, 10080, -1}`；`normalize` 只接受数组中的值，其他值返回 480；`indexOf` 对归一化后的值查找，找不到返回默认项下标 6；`minutesAt` 下标越界返回 480；`deadlineMillis` 对“永不过期”返回 `Long.MAX_VALUE`，否则返回 `hiddenAt + normalizedMinutes * 60_000L`；`isExpired` 在截止时间 `<= now` 时为 true，但“永不过期”始终 false。构造器私有。

- [ ] **Step 4: 实现跟踪器**

`SessionIdleTracker` 内部用 `LinkedHashMap<String, Entry>` 保存 `hiddenAt` 与 `timeoutMinutes`；`hide` 覆盖已有记录；`show`/`remove` 删除记录；`updateTimeout` 只更新已存在的隐藏记录，不改 `hiddenAt`；`expire(now)` 删除并返回所有 `SessionTimeoutPolicy.isExpired` 为 true 的 id；`nextDeadline(now)` 返回所有有限截止时间的最小值，没有则返回 `Long.MAX_VALUE`；`isHidden` 判断是否存在记录。不得依赖 Android API，便于用 `javac`/`java` 直接检查。

- [ ] **Step 5: 运行检查，确认通过**

Run: `javac -d /tmp/magicbox-timeout-test tools/SessionIdleTimeoutCheck.java app/src/main/java/com/magicbox/webview/SessionTimeoutPolicy.java app/src/main/java/com/magicbox/webview/SessionIdleTracker.java && java -cp /tmp/magicbox-timeout-test com.magicbox.webview.SessionIdleTimeoutCheck`
Expected: `SessionIdleTimeoutCheck passed`。

- [ ] **Step 6: 记录结果**

仓库无 git，跳过 commit；在任务记录中记下检查输出。

### Task 2: 服务器配置、持久化与编辑界面

**Files:**
- Modify: `app/src/main/java/com/magicbox/webview/MainActivity.java`
- Modify: `app/src/main/res/layout/dialog_edit_server.xml`
- Modify: `app/src/main/res/values/strings.xml`

**Interfaces:**
- Consumes: Task 1 的 `SessionTimeoutPolicy`。
- Produces:
  - `ServerProfile.keepSessionTimeoutMinutes`（`long`）；构造器 `ServerProfile(String id, String name, String url, boolean keepSession, long keepSessionTimeoutMinutes)`
  - JSON 键 `keepSessionTimeoutMinutes`
  - 布局控件 `R.id.sessionTimeoutGroup`、`R.id.sessionTimeoutSpinner`
  - 文案 `R.string.server_keep_session_timeout`、`R.string.server_keep_session_timeout_helper`、`R.array.session_timeout_options`

- [ ] **Step 1: 增加文案和选项数组**

在 `strings.xml` 增加标签“最长保留时间”、说明“离开该服务器后开始计时，超时自动销毁页面”，并增加 `session_timeout_options` 字符串数组，顺序严格为：5 分钟、15 分钟、30 分钟、1 小时、2 小时、4 小时、8 小时、1 天、3 天、7 天、永不过期。

- [ ] **Step 2: 增加时间选择控件**

在 `dialog_edit_server.xml` 的会话保持说明下方增加垂直 `LinearLayout`，id 为 `sessionTimeoutGroup`，默认 `gone`。里面放标签 `TextView`（`@style/MagicBoxFieldLabel`）和 `Spinner`（id `sessionTimeoutSpinner`，高度 44dp，`marginTop=6dp`，背景 `@drawable/bg_input`，`spinnerMode="dropdown"`，popup 背景 `?attr/mbColorSurfaceRaised`，文字颜色 `?attr/mbColorTextPrimary`，字号 14sp）。

- [ ] **Step 3: 扩展模型与持久化**

`ServerProfile` 增加 `long keepSessionTimeoutMinutes` 字段和构造参数；`loadServerProfiles` 用 `item.optLong("keepSessionTimeoutMinutes", SessionTimeoutPolicy.DEFAULT_MINUTES)` 读取并调用 `normalize`；旧迁移服务器使用默认 480；`saveProfiles` 写入归一化后的值。新建和编辑路径的所有 `new ServerProfile(...)` 调用都补上超时参数。

- [ ] **Step 4: 接入编辑对话框**

在 `showEditServerDialog` 中找到 `sessionTimeoutGroup` 和 `sessionTimeoutSpinner`；用 `ArrayAdapter.createFromResource(this, R.array.session_timeout_options, android.R.layout.simple_spinner_item)` 设置适配器，设置下拉布局 `android.R.layout.simple_spinner_dropdown_item`；按 `SessionTimeoutPolicy.indexOf(initialMinutes)` 选中当前值（新建或旧数据缺失时为 8 小时）。会话保持复选框初始化和 `setOnCheckedChangeListener` 都调用统一方法切换整组可见性。保存时用 `SessionTimeoutPolicy.minutesAt(spinner.getSelectedItemPosition())` 取得值，写入新建或编辑的 `ServerProfile`；本任务只保存配置，不启动计时器。

- [ ] **Step 5: 编译验证**

使用本机手动工具链（`/tmp/android-build-tools-35/android-15`、`/tmp/android-platform-35/android-35/android.jar`）做 aapt2/javac/d8 构建，或使用可用的 Gradle 执行 `assembleDebug`。
Expected: 构建成功，无资源或 Java 编译错误。

### Task 3: 空闲计时与 WebView 释放

**Files:**
- Modify: `app/src/main/java/com/magicbox/webview/MainActivity.java`

**Interfaces:**
- Consumes: Task 1 的 `SessionIdleTracker`、`SessionTimeoutPolicy`；Task 2 的 `ServerProfile.keepSessionTimeoutMinutes`。
- Produces: Activity 字段 `SessionIdleTracker idleTracker`、`Handler idleHandler`、`Runnable idleTimeoutRunnable`；方法 `expireIdleSessions()`、`scheduleNextIdleExpiry(long now)`。所有对 `profileWebViews` 的销毁仍走 `releaseWebView(String)`。

- [ ] **Step 1: 添加导入与字段**

导入 `android.os.Handler`、`android.os.Looper`、`android.os.SystemClock`；在 Activity 中初始化 `private final SessionIdleTracker idleTracker = new SessionIdleTracker();`、`private final Handler idleHandler = new Handler(Looper.getMainLooper());`、`private final Runnable idleTimeoutRunnable = this::expireIdleSessions;`。

- [ ] **Step 2: 实现扫描与调度**

`expireIdleSessions()` 用 `SystemClock.elapsedRealtime()` 调 `idleTracker.expire(now)`，对每个返回的 id 调 `releaseWebView(profileId)`，最后调 `scheduleNextIdleExpiry(now)`。`scheduleNextIdleExpiry(long now)` 先 `removeCallbacks(idleTimeoutRunnable)`，取 `idleTracker.nextDeadline(now)`，若不为 `Long.MAX_VALUE` 则 `postDelayed(idleTimeoutRunnable, Math.max(0L, deadline - now))`。

- [ ] **Step 3: 接入切换流程**

`showProfile` 在空值判断后先调 `expireIdleSessions()`，再查找/创建目标 WebView，确保已过期目标被释放后重新加载。旧活动页与目标不同时：旧服务器不存在或未开启会话保持则 `releaseWebView(previousId)`；否则把旧页面设为 `GONE`，调用 `idleTracker.hide(previousId, SystemClock.elapsedRealtime(), previous.keepSessionTimeoutMinutes)`。目标显示后调用 `idleTracker.show(profile.id)` 清除其空闲记录，并在保存/更新选择器后调用 `scheduleNextIdleExpiry(SystemClock.elapsedRealtime())`。`releaseWebView` 中调用 `idleTracker.remove(profileId)`，但不要在 `releaseWebView` 内部调度 Handler。

- [ ] **Step 4: 接入删除、编辑和生命周期**

- `deleteServer` 在释放页面、移除配置后调用 `scheduleNextIdleExpiry(SystemClock.elapsedRealtime())`。
- 编辑保存时：非当前且 URL 未变、会话保持仍开启且该服务器存在 WebView 的情况下，调用 `idleTracker.updateTimeout(profile.id, profile.keepSessionTimeoutMinutes)` 后调 `expireIdleSessions()`；若 URL 变化或关闭会话保持，走原 `releaseWebView` 路径。保存配置后调用 `scheduleNextIdleExpiry(SystemClock.elapsedRealtime())`。当前显示的服务器只更新配置，不启动计时。
- `onResume` 在恢复 `activeWebView` 后调用 `expireIdleSessions()`。
- `onDestroy` 在销毁所有 WebView 前调用 `idleHandler.removeCallbacksAndMessages(null)`，避免 Activity 销毁后仍有回调。
- `applyThemeInPlace()` 不改动 `idleTracker`、`idleHandler` 或任何 `hiddenAt`。

- [ ] **Step 5: 编译验证**

用与 Task 2 相同的构建命令验证。
Expected: 构建成功，无 Java 编译错误。

### Task 4: 文档与最终验证

**Files:**
- Modify: `README.md`

**Interfaces:**
- Consumes: Task 2、Task 3 的最终行为。无新增代码接口。

- [ ] **Step 1: 更新 README**

在“会话保持”功能说明中补充：每个服务器可独立设置最长保留时间，默认 8 小时，可选 5 分钟到 7 天或永不过期；离开后计时，切回未到期页面不重载，超时销毁页面、下次选择重新加载；当前显示的服务器不自动销毁；主题切换不重置计时。在 Limits 中补充进程被杀和后台 Handler 延迟的限制。

- [ ] **Step 2: 运行纯 Java 检查**

Run: `javac -d /tmp/magicbox-timeout-test tools/SessionIdleTimeoutCheck.java app/src/main/java/com/magicbox/webview/SessionTimeoutPolicy.java app/src/main/java/com/magicbox/webview/SessionIdleTracker.java && java -cp /tmp/magicbox-timeout-test com.magicbox.webview.SessionIdleTimeoutCheck`
Expected: `SessionIdleTimeoutCheck passed`。

- [ ] **Step 3: 最终构建**

使用 aapt2/javac/d8 手动构建（工具链位于 `/tmp/android-build-tools-35/android-15` 与 `/tmp/android-platform-35/android-35/android.jar`），或可用的 `gradle assembleDebug`。
Expected: 构建退出码 0，APK 生成成功。

- [ ] **Step 4: 按 Review Focus 自查**

逐条核对 `docs/superpowers/specs/2026-12-26-session-idle-timeout-design.md` 与 `MainActivity` 的 `showProfile`、`expireIdleSessions`、`scheduleNextIdleExpiry`、编辑保存和 `onResume`/`onDestroy` 路径；确认没有在 `releaseWebView` 内调度、没有重置 `hiddenAt`、没有销毁当前 `activeWebView`。
