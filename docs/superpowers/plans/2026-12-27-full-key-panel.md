# 独立全键盘面板 Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use executing-plans to implement this plan task-by-task.

**Goal:** 在完全不改变旧按键面板三组行为的前提下，新增一个可独立呼出、与旧面板互斥显示的固定四行全键盘；支持 Fn 层数字/半角符号/导航、右侧修饰键、瞬时 Cmd、Caps Lock、Insert 长按、青色手柄与边条。新面板打开时抑制系统输入法，旧面板保持原行为。

**Architecture:** 新增纯 Java 的 `FullKeyPanelCatalog` 与 `FullKeyPanelState`；新增独立 `FullKeyPanelOverlay` 和 `FullKeyPanelController`；`MainActivity` 只做双控制器生命周期接线。旧 `KeyPanelCatalog`、`KeyPanelOverlay`、`KeyPanelController`、`KeyPanelInputConnection` 和旧设置弹窗保持原有行为。

**Tech Stack:** Android 原生 Java 17，现有主题/资源，SharedPreferences，纯 Java `javac` 检查，Gradle 8.7。

**Spec:** `docs/superpowers/specs/2026-12-27-key-panel-full-keyboard-design.md`

## Global Constraints

- minSdk 26 / compileSdk 35 / targetSdk 34；不新增第三方依赖。
- 旧三个分组、旧键位、旧输入连接、旧设置弹窗保持不变；只新增独立面板。
- 新面板修饰键不接入旧 `KeyPanelInputConnection`；只通过 `WebView.dispatchKeyEvent` 作用于新面板自己的按键。
- 新面板固定四行，不读取旧分组列数/行数/顺序；不透明度固定不透明，不复用旧透明度设置。
- 新面板手柄位置使用独立偏好 `full_key_panel_handle_center_dp`，默认可用高度 1/3。
- 新增的手柄/边条/徽标等界面文案放入 `values/strings.xml`；键面固定字符及沿用旧样式的
  图标功能键标签由纯 Java Catalog 提供。手柄/边条固定亮青 `#22D3EE`，键帽/文字/选中态
  用现有主题资源。
- 先写失败测试，再写生产代码；现有 `tools/KeyPanel*Check.java` 必须继续通过。
- 当前无 Android 真机/模拟器；最终只声明编译、纯 Java 检查和签名 APK 结果，不声明真机交互已验证。

## Review Focus

- 字母层 / Fn 层行数、权重、居中行、32 个半角符号、123 移除、无中文全角。
- Fn 层 Ctrl/Shift/Alt 的右侧 Meta 位、Cmd 瞬时事件、Shift 双击 Caps Lock、图层切换和关闭清状态。
- Insert / Home / End / PgUp / PgDn 长按优先级和修饰键组合。
- 两个 overlay 同时存在时的触摸、返回键、模态/后台/切页隐藏与恢复、各自手柄位置。
- 新面板不改变旧面板和系统软键盘输入。

## 构建与检查命令

```bash
rm -rf /tmp/magicbox-full-key-check && mkdir -p /tmp/magicbox-full-key-check
javac -d /tmp/magicbox-full-key-check -sourcepath app/src/main/java:tools tools/FullKeyPanelCatalogCheck.java
java -cp /tmp/magicbox-full-key-check com.magicbox.webview.FullKeyPanelCatalogCheck
```

```bash
ANDROID_HOME=/tmp/android-sdk /home/sorc/tools/gradle-8.7/bin/gradle --console=plain assembleDebug
```

---

### Task 1: 纯 Java 全键盘目录与检查

**Files:**
- Create: `app/src/main/java/com/magicbox/webview/FullKeyPanelCatalog.java`
- Create: `tools/FullKeyPanelCatalogCheck.java`

**Interfaces:**
```java
public final class FullKeyPanelCatalog {
    public enum Layer { LETTERS, FN }
    public enum Action { CHARACTER, CTRL, ALT, SHIFT, CMD_TOGGLE, CMD_TAP,
        BACKSPACE, ENTER, SPACE, TAB, ESC, MENU, FN,
        DELETE_FORWARD, ARROW_LEFT, ARROW_RIGHT, ARROW_UP, ARROW_DOWN }
    public enum LongPress { NONE, HOME, END, PAGE_UP, PAGE_DOWN, INSERT }
    public static final class Row { List<Key> keys(); boolean centered(); }
    public static final class Key {
        String id(); String label(); String hint(); String icon();
        char mainChar(); char shiftedChar(); char longPressChar(); float weight();
        Action action(); LongPress longPress(); String badge();
    }
    public static List<Row> rows(Layer layer);
    public static List<Key> keys(Layer layer);
}
```

**Steps:**
- [x] 写 `FullKeyPanelCatalogCheck`：字母层 4 行（10/9/9/7）、Fn 层 4 行（10/10/10/7）；字母层第 2 行 centered；123 不存在；Fn 层包含 10 数字、20 个成对符号、`/ ?`，统计 32 个半角符号且没有全角字符；Fn 层 Tab/Esc/Del/四个方向键/Menu、长按 Ins/Home/End/PgUp/PgDn；Fn 层底行 Ctrl/Alt/Cmd/Space/Fn/Menu/Enter；字母长按字符为大写、Fn 字符长按字符为上方 Shift 字符；每层 id 唯一；权重和徽标符合设计。
- [x] 运行检查命令，期望编译失败（新类尚不存在）。
- [x] 实现 `FullKeyPanelCatalog`，按设计文档生成两层键位和 Row；字符键存主字符与 Shift 字符，菜单/功能键存 Action 和 LongPress。
- [x] 重跑检查，期望输出 `FullKeyPanelCatalogCheck passed`。

---

### Task 2: 全键盘状态模型与检查

**Files:**
- Create: `app/src/main/java/com/magicbox/webview/FullKeyPanelState.java`
- Create: `tools/FullKeyPanelStateCheck.java`

**Interfaces:**
```java
public final class FullKeyPanelState {
    public static final int CTRL = 1, ALT = 2, SHIFT = 4, CMD = 8, ALL = 15;
    public static final int META_CTRL = 1, META_ALT = 2, META_SHIFT = 4,
        META_CMD = 8, META_RIGHT = 16;
    public FullKeyPanelCatalog.Layer layer();
    public void toggleLayer();
    public int modifiers();
    public boolean hasModifier(int bit);
    public boolean hasAnyModifier();
    public void toggleModifier(int bit);
    public int consumeModifiers();
    public void clearModifiers();
    public boolean isCapsLock();
    public boolean effectiveUppercase();
    public boolean onShiftTap(long nowMs, long timeoutMs);
    public void noteNonShiftKey();
    public int metaFlags();
    public void resetForClose();
}
```

**Steps:**
- [x] 写 `FullKeyPanelStateCheck`：一次性修饰消费；`toggleLayer` 清修饰但保留 Caps Lock；字母层 Ctrl/Alt/Shift/CMD 为左/普通 Meta；Fn 层 Ctrl/Alt/Shift 带 `META_RIGHT` 且不产生 CMD；Caps Lock XOR Shift 大小写；双击若在超时内切换 Caps Lock 并清 Shift，超时则切换 Shift；非 Shift 按键重置双击计时；`resetForClose` 回字母层并清所有状态。
- [x] 运行检查，期望编译失败。
- [x] 实现 `FullKeyPanelState`，不引入 Android 类，使用本类 Meta 位供控制器映射。
- [x] 重跑检查，期望 `FullKeyPanelStateCheck passed`。

---

### Task 3: 全键盘 overlay 与资源

**Files:**
- Create: `app/src/main/java/com/magicbox/webview/FullKeyPanelOverlay.java`
- Modify: `app/src/main/java/com/magicbox/webview/KeyPanelSettingsStore.java`
- Modify: `app/src/main/res/values/strings.xml`

**Interfaces:**
```java
public final class FullKeyPanelOverlay extends FrameLayout {
    public interface Listener {
        void onKey(FullKeyPanelCatalog.Key key, boolean longPress);
        void onPanelOpened();
        void onPanelClosed();
    }
    public interface HandlePositionListener {
        void onHandleCenterChanged(int centerDp);
    }
    public FullKeyPanelOverlay(Context context);
    public void setListener(Listener listener);
    public void setHandlePositionListener(HandlePositionListener listener);
    public void setHandleCenterDp(Integer centerDp);
    public void setAvailable(boolean available);
    public boolean isOpen();
    public void close(boolean animate);
    public void setState(FullKeyPanelState state);
}
```

**Steps:**
- [x] 给 `KeyPanelSettingsStore` 增加 `getFullKeyPanelHandleCenterDp()` /
  `setFullKeyPanelHandleCenterDp(int)`，键 `full_key_panel_handle_center_dp`。
- [x] 在 `strings.xml` 增加全键盘手柄、关闭边条和瞬时徽标的文案。
- [x] 实现 overlay：青色 handle、左右 close grip、面板、两层四行；`KeyView` 支持 text/icon、hint、徽标、selected、long click；权重布局和居中行；状态刷新；200ms 开关动画；复用 `KeyPanelHandlePosition`；手柄垂直拖动和左拉打开；边条 tap/drag 关闭与垂直拖动；系统手势排除；独立手柄位置。
- [x] 面板背景 `bg_key_panel`、键 `bg_key_cap`；辅助色 `#22D3EE`；图标复用 `ic_key_*`。
- [x] 运行 `assembleDebug`，确认编译通过。

---

### Task 4: 全键盘 controller

**Files:**
- Create: `app/src/main/java/com/magicbox/webview/FullKeyPanelController.java`

**Interfaces:**
```java
public final class FullKeyPanelController implements FullKeyPanelOverlay.Listener {
    public interface Host {
        WebView activeWebView();
        boolean canShowPanel();
    }
    public FullKeyPanelController(Host host, FullKeyPanelOverlay overlay);
    public void onKey(FullKeyPanelCatalog.Key key, boolean longPress);
    public void onPanelOpened();
    public void onPanelClosed();
    public boolean handleBackPressed();
    public void refreshAvailability();
    public void onPageSwitch();
    public void onActivePageStarted();
    public void onModalUiShown();
    public void onHostPaused();
    public void onHostResumed();
    public void detach();
}
```

**Steps:**
- [x] 实现字符映射：复用/移植旧 `asciiKeySpec` 的 ASCII 映射；发送前按图层/Shift/Caps Lock 决定大小写/Shift 字符；字母层发送字符时清除 SHIFT 位，Fn 层保留 SHIFT 位以携带右 Shift Meta。
- [x] 实现修饰键：字母层一次性 Ctrl/Alt/Cmd/Shift；Fn 层 Ctrl/Alt/Shift 一次性右侧；Fn 层 Cmd 只发一次 `KEYCODE_META_LEFT` down/up，不设置 CMD 位，不保留。
- [x] 实现 Shift 双击 Caps Lock（使用 `ViewConfiguration.getDoubleTapTimeout()`）；普通按键调用 `noteNonShiftKey`；消费修饰位并同步 overlay。
- [x] 实现长按：字母层字母→对应大写；Fn 层数字/符号字符→键帽上方字符；Del→INSERT，←→HOME，→→END，↑→PAGE_UP，↓→PAGE_DOWN；Fn 切换、Backspace、Enter、Space、Tab、Esc、Menu、方向键和 Cmd 瞬时发送。
- [x] 实现打开状态/关闭复位、返回键、切页、active page、模态、前后台、可用性刷新、detach；边条关闭通知 `onPanelClosed`。
- [x] 检查旧 controller/输入连接未改；运行 `assembleDebug`。

---

### Task 5: 主界面与布局接线

**Files:**
- Modify: `app/src/main/res/layout/activity_main.xml`
- Modify: `app/src/main/java/com/magicbox/webview/MainActivity.java`

**Steps:**
- [x] 在旧 `KeyPanelOverlay` 后添加新 `FullKeyPanelOverlay`（`fullKeyPanelOverlay`，match_parent，初始 gone 由 overlay 控制）。
- [x] `MainActivity` 新增字段；`bindShellViews` 查找/创建/绑定新旧两个 overlay、Host、手柄位置监听、设置。
- [x] 在 `refreshKeyPanelAvailability`、`applyKeyPanelSettings`、切页、active page、系统模态、前后台、销毁、返回键等现有调用点加入新控制器；返回键先处理新面板。输入连接关闭保持只通知旧控制器。
- [x] `applyKeyPanelSettings` 只给新面板传独立手柄位置，不传旧 settings/opacity；新控制器 Host 使用 `activeWebView()` 与 `canShowPanel()`。
- [x] 全项目构建并运行所有 `tools/KeyPanel*Check.java` 和新增检查。

---

### Task 6: 文档、版本与签名 APK

**Files:**
- Modify: `CHANGELOG.md`
- Modify: `README.md`
- Modify: `app/build.gradle`

**Steps:**
- [x] 运行全部键位面板相关检查、`assembleDebug` 与 `assembleRelease`，修复到全绿。
- [x] 更新 CHANGELOG：新增独立全键盘及 Fn 层按键、长按/双击手势、青色手柄/边条、与旧面板互斥显示。
- [x] 更新 README 的按键面板功能说明。
- [x] 版本号修订号升级至 1.3.8（versionCode 24，含长按输入与面板铺满宽度修复）；按现有签名流程打 release APK，确认 APK 输出路径。
- [x] 检查 git diff，确保未覆盖用户原有未提交改动；不要把 `.codegraph/` 或无关文件纳入提交。
