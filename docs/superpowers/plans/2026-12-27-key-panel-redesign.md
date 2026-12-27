# 侧边功能键面板改版 Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use subagent-driven-development (recommended) or executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 在保持现有按键注入、输入法协作、会话保留和主题重建逻辑不变的前提下，把侧边功能键面板改成三组纵横分页、可配置列数/行数/透明度/组内排序、带纵向手柄和左侧关闭拖动条的新面板，并加入 Enter、Backspace、空格和 CM 键。

**Architecture:** 纯 Java 层新增按键设置、分页计算和手柄几何模型；Android 层用 `KeyPanelSettingsStore` 读写 `magicbox_shell`，`KeyPanelOverlay` 用外层纵向 ViewPager2 + 内层横向 ViewPager2 + RecyclerView 网格重写；`KeyPanelController` 只扩展动作到键码的映射并移除 Fn；`MainActivity` 负责加载设置、保存手柄位置和提供键盘设置/排序弹窗。`KeyPanelInputConnection` 及现有输入法协作逻辑不动。

**Tech Stack:** Android 原生 Java 17，AndroidX ViewPager2 1.1.0，RecyclerView 1.4.0，SharedPreferences，`javac` 纯 Java 检查，Gradle 8.7（本机无 `gradlew`，使用 `/home/sorc/tools/gradle-8.7/bin/gradle`）。

**Spec:** `docs/superpowers/specs/2026-12-27-key-panel-redesign-design.md`

## Global Constraints

- 在产品代码中保持 minSdk 26 / compileSdk 35 / targetSdk 34；除 `androidx.viewpager2:viewpager2:1.1.0` 外不新增依赖。
- 不修改 Manifest、权限、`KeyPanelInputConnection`、修饰键一次性/组合语义、输入法组词释放规则、会话保留和 `applyThemeInPlace` 重建 WebView 的方式。
- 面板只存在于 `webArea` 内、非 App 锁定时、没有可见弹窗时；不拦截面板外点击，不抢占 WebView 焦点，不收起软键盘。
- 所有弹窗继续走 `createStyledDialog`，因此会复用现有的 OnShow/OnDismiss 隐藏与恢复面板逻辑。
- Task 2 必须保留旧的 Fn API 直到 Task 6：旧 Overlay 和 Controller 仍在使用 `fnKey()/FN_TOGGLE`，先加新 API 再统一移除，保证 Task 1–5 的 Android 构建保持绿色。
- 所有新用户可见字符串放 `values/strings.xml`；颜色和圆角继续使用现有主题属性与 drawable 风格；不写死浅色/深色。
- 手动验证需要 Android 设备；当前环境没有可用设备，最终只能声明自动检查和构建结果，不能声明真机行为已通过。
- 界面行高、内边距、圆角、字号自动缩放等细节属于设计文档留给实现计划的部分；本计划给出的具体值在真机检查项中复核。

## Review Focus

- 设置默认值、边界钳制、每组独立修改、顺序清洗、换行序列化和值相等性。
- 分页公式、容量、实际显示行数、尾页空位、翻页后的页码钳制，以及与 `ViewPager2` 页码/页数变化的关系。
- 手柄默认中点、拖动保存、取消还原、窗口尺寸/键盘变化时的只读钳制、面板顶部公式和不可用高度。
- 面板的 3 组纵向切换、组内横向分页、网格列数、页点、动态高度、焦点不转移、粘性键高亮。
- 左缘拖动关闭阈值、右缘手柄的方向锁定、旧的“任意位置右滑关闭”是否完全移除、手势排除区域。
- 设置修改即时落盘、无确认/回滚、排序只发生在当前组、重开排序弹窗顺序保持。
- 回归：Enter/Backspace/空格/CM 的动作映射，旧按键的映射，F1–F12 动态键码，所有既有纯 Java 检查，debug APK 构建。

## 构建与纯 Java 检查约定

- 纯 Java 检查不需要 Android 构建，命令模板：
  ```bash
  rm -rf /tmp/magicbox-key-panel-check && mkdir -p /tmp/magicbox-key-panel-check
  javac -d /tmp/magicbox-key-panel-check -sourcepath app/src/main/java:tools tools/<Check>.java
  java -cp /tmp/magicbox-key-panel-check com.magicbox.webview.<Check>
  ```
- Android 构建命令（首次在线解析 ViewPager2，之后可加 `--offline`）：
  ```bash
  ANDROID_HOME=/tmp/android-sdk /home/sorc/tools/gradle-8.7/bin/gradle --console=plain assembleDebug
  ```
- 任务执行顺序必须保持：Task 1–5 只做增量 API 和纯 Java 模型，Android 构建应保持绿色；Task 6 才移除旧 Fn API 并重写 Overlay/Controller。不要提前删除旧 API。

---

### Task 1: 引入 ViewPager2 依赖并验证构建

**Files:**
- Modify: `app/build.gradle`

**Interfaces:**
- Produces: 运行时依赖 `androidx.viewpager2:viewpager2:1.1.0`，供 Task 6 的 `ViewPager2` 使用。

- [ ] **Step 1:** 在 `dependencies` 末尾追加：
  ```gradle
  implementation "androidx.viewpager2:viewpager2:1.1.0"
  ```
- [ ] **Step 2:** 在仓库根目录执行首次构建（不要加 `--offline`）：
  ```bash
  ANDROID_HOME=/tmp/android-sdk /home/sorc/tools/gradle-8.7/bin/gradle --console=plain assembleDebug
  ```
  期望输出 `BUILD SUCCESSFUL`，并生成 `app/build/outputs/apk/debug/app-debug.apk`。如果依赖解析失败，保留完整错误并停止，不要擅自换版本或换仓库。
- [ ] **Step 3:** 再次执行同一命令并加 `--offline`，确认依赖已缓存、构建仍成功。

---

### Task 2: 扩展按键目录 API（暂时保留 Fn 旧 API）

**Files:**
- Modify: `app/src/main/java/com/magicbox/webview/KeyPanelCatalog.java`
- Modify: `tools/KeyPanelCatalogCheck.java`

**Interfaces:**
- Produces:
  ```java
  public static final int GROUP_FUNCTION = 0;
  public static final int GROUP_SYMBOL = 1;
  public static final int GROUP_FUNCTION_KEYS = 2;
  public static final int GROUP_COUNT = 3;
  public static List<Key> groupKeys(int group);
  public static Key findById(String id);
  ```
- Produces enum additions: `Kind` 仍保留 `FN_TOGGLE`；`Action` 新增 `ENTER`、`BACKSPACE`、`SPACE`、`CONTEXT_MENU`，同时暂时保留 `FN_TOGGLE`。
- 暂不删除 `mainKeys()`、`symbolKeys()`、`functionKeys()`、`fnKey()`、`FN`，供旧 `KeyPanelOverlay` 和 `KeyPanelController` 编译。

**功能组顺序（20 个）：** `ctrl` Ctrl、`alt` Alt、`shift` Shift、`cmd` Cmd、`esc` Esc、`tab` Tab、`enter` Enter、`backspace` Backspace、`space` Space、`cm` CM、`home` Home、`end` End、`left` ←、`right` →、`up` ↑、`down` ↓、`del` Del、`insert` Insert、`pgup` PgUp、`pgdn` PgDn。前四个是 `MODIFIER`，其余为 `NORMAL`；新动作分别映射到 `ENTER/BACKSPACE/SPACE/CONTEXT_MENU`，CM 只表示 `KEYCODE_MENU`。

- [ ] **Step 1:** 先改 `KeyPanelCatalogCheck`，加入对新组大小、顺序、标签、动作、64 个唯一 id、`findById`、未知 id 的断言；保留旧断言，先运行：
  ```bash
  rm -rf /tmp/magicbox-key-panel-check && mkdir -p /tmp/magicbox-key-panel-check
  javac -d /tmp/magicbox-key-panel-check -sourcepath app/src/main/java:tools tools/KeyPanelCatalogCheck.java
  java -cp /tmp/magicbox-key-panel-check com.magicbox.webview.KeyPanelCatalogCheck
  ```
  期望失败（新 API 尚不存在）。
- [ ] **Step 2:** 给 `KeyPanelCatalog` 增加三组键列表、组常量、`groupKeys(int)`、`findById(String)` 和新 Action 常量。新组与旧 `MAIN`、`FN`、`FUNCTIONS` 暂时共存。
- [ ] **Step 3:** 运行 Step 1 的命令，期望输出 `KeyPanelCatalogCheck passed`。
- [ ] **Step 4:** 执行 `assembleDebug`（可加 `--offline`），确认仍是绿色。

---

### Task 3: 新增按键设置模型与检查

**Files:**
- Create: `app/src/main/java/com/magicbox/webview/KeyPanelSettings.java`
- Create: `tools/KeyPanelSettingsCheck.java`

**Interfaces:**
```java
public final class KeyPanelSettings {
    public static final int MIN_COLUMNS = 4, MAX_COLUMNS = 10, DEFAULT_COLUMNS = 10;
    public static final int MIN_ROWS = 1, MAX_ROWS = 4, DEFAULT_ROWS = 1;
    public static final int MIN_OPACITY = 0, MAX_OPACITY = 100, DEFAULT_OPACITY = 0;
    public static KeyPanelSettings defaults();
    public static KeyPanelSettings from(int[] columns, int[] rows, int opacity, List<List<String>> orders);
    public int columns(int group);
    public int rows(int group);
    public int opacity();
    public List<String> order(int group);
    public KeyPanelSettings withColumns(int group, int columns);
    public KeyPanelSettings withRows(int group, int rows);
    public KeyPanelSettings withOpacity(int opacity);
    public KeyPanelSettings withOrder(int group, List<String> ids);
    public static int clampColumns(int value);
    public static int clampRows(int value);
    public static int clampOpacity(int value);
    public static List<String> normalizeOrder(int group, List<String> ids);
    public static String serializeOrder(List<String> ids);
    public static List<String> parseOrder(String raw);
}
```
- `equals`/`hashCode` 按 3×列数、3×行数、透明度和 3 组顺序做值相等。
- 长度不足 3 的数组补默认值；NPE/非法 group 不允许静默成功（抛出 `IllegalArgumentException`）。越界数值按钳制规则处理。
- 顺序清洗：只接受当前组的已知 id；丢弃未知、重复和跨组 id；再把当前组缺失的默认 id 按默认顺序追加到末尾。解析/序列化使用换行分隔，不能用逗号（id 可能包含逗号、引号等）。

- [ ] **Step 1:** 写 `KeyPanelSettingsCheck`，至少覆盖：三组默认列/行/透明度；`clampColumns`/`clampRows`/`clampOpacity` 的边界；单组改动不影响其他组；`from` 处理短数组/越界值/缺失顺序/未知、重复、跨组 id；默认顺序等于目录每组顺序；含逗号引号的 id 往返；`equals`/`hashCode`。
- [ ] **Step 2:** 运行：
  ```bash
  rm -rf /tmp/magicbox-key-panel-check && mkdir -p /tmp/magicbox-key-panel-check
  javac -d /tmp/magicbox-key-panel-check -sourcepath app/src/main/java:tools tools/KeyPanelSettingsCheck.java
  java -cp /tmp/magicbox-key-panel-check com.magicbox.webview.KeyPanelSettingsCheck
  ```
  期望失败。
- [ ] **Step 3:** 实现 `KeyPanelSettings`，保持不可变、返回不可变列表；实现上面的签名。
- [ ] **Step 4:** 重跑命令，期望 `KeyPanelSettingsCheck passed`。
- [ ] **Step 5:** 执行 `assembleDebug`，确认构建仍然成功。

---

### Task 4: 新增分页/可用行数模型与检查

**Files:**
- Create: `app/src/main/java/com/magicbox/webview/KeyPanelPageModel.java`
- Create: `tools/KeyPanelPageModelCheck.java`

**Interfaces:**
```java
public final class KeyPanelPageModel {
    public static final class GroupPages {
        public final List<List<KeyPanelCatalog.Key>> pages;
        public final int pageCapacity;
        public final int visibleRows;
    }
    public static GroupPages compute(
        List<KeyPanelCatalog.Key> orderedKeys, int columns, int maxRows, int availableRows);
    public static int clampPage(int page, int pageCount);
}
```
- `capacityRows = max(1, min(maxRows, availableRows))`。
- `pageCapacity = columns * capacityRows`；按顺序切页，不重排、不换行填充；尾页可以不满。
- `visibleRows = min(capacityRows, ceil(T / columns))`。
- `clampPage` 把页码夹到 `[0, pageCount-1]`；`pageCount` 不大于 0 时返回 0。

- [ ] **Step 1:** 写 `KeyPanelPageModelCheck`，至少覆盖：功能组 20 键、10 列、1 行、可用 10 行→2 页容量 10；符号组 32 键、10 列、最多 4 行、可用 4 行→1 页容量 40、显示 4 行；可用 2 行→2 页容量 20、显示 2 行；可用 1 行→4 页容量 10、显示 1 行；功能组 6 列、最多 2 行、可用 5 行→容量 12、2 页（12+8）、显示 2 行；F1–F12 5 列、最多 3 行、可用 4 行→1 页、显示 3 行；页面内容保持输入顺序；`clampPage` 覆盖负数、越界和多页。
- [ ] **Step 2:** 运行：
  ```bash
  rm -rf /tmp/magicbox-key-panel-check && mkdir -p /tmp/magicbox-key-panel-check
  javac -d /tmp/magicbox-key-panel-check -sourcepath app/src/main/java:tools tools/KeyPanelPageModelCheck.java
  java -cp /tmp/magicbox-key-panel-check com.magicbox.webview.KeyPanelPageModelCheck
  ```
  期望失败。
- [ ] **Step 3:** 实现模型；不依赖 Android。
- [ ] **Step 4:** 重跑，期望 `KeyPanelPageModelCheck passed`。
- [ ] **Step 5:** 执行 `assembleDebug`。

---

### Task 5: 新增手柄位置几何模型与检查

**Files:**
- Create: `app/src/main/java/com/magicbox/webview/KeyPanelHandlePosition.java`
- Create: `tools/KeyPanelHandlePositionCheck.java`

**Interfaces:**
```java
public final class KeyPanelHandlePosition {
    public static int effectiveCenter(
        Integer savedCenterOffsetPx, int webAreaTopPx, int webAreaBottomPx,
        int handleHeightPx, int marginPx);
    public static int panelTop(
        int effectiveCenterPx, int panelHeightPx,
        int webAreaTopPx, int webAreaBottomPx, int marginPx);
}
```
- `savedCenterOffsetPx` 是相对 `webAreaTopPx` 的 px 偏移；`effectiveCenter` 返回绝对 px 中心（用 `top + offset` 后钳制）。`savedCenterOffsetPx == null` 时用可用中点：`(minCenter+maxCenter)/2`，其中 `minCenter=top+margin+handleHeight/2`、`maxCenter=bottom-margin-handleHeight/2`。
- 保存值为 `Integer`，不写回；仅计算显示位置时钳制。
- 无可用高度时退化为 `(webAreaTop+webAreaBottom)/2`。
- `panelTop`：先取 `desired = center - panelHeight/2`，正常空间下返回 `clamp(desired, top+margin, bottom-margin-panelHeight)`；若 `bottom-margin-panelHeight < top+margin`（极端空间不足，Overlay 会优先保留至少 1 行），返回 `top+margin`，让面板从顶部内侧向下延展。

- [ ] **Step 1:** 写 `KeyPanelHandlePositionCheck`，至少覆盖：`savedCenterOffsetPx == null` 时返回中点；保存偏移在范围内时绝对中心不变；偏移小于/大于可用范围时分别返回最小/最大中心；同一 `top`、`bottom`、`margin`、`handleHeight` 下的中点；`panelTop` 的正常居中、中心靠上、中心靠下、面板过高无空间（按上面约定返回 `top+margin`）；不能修改传入值（值语义）。
- [ ] **Step 2:** 运行：
  ```bash
  rm -rf /tmp/magicbox-key-panel-check && mkdir -p /tmp/magicbox-key-panel-check
  javac -d /tmp/magicbox-key-panel-check -sourcepath app/src/main/java:tools tools/KeyPanelHandlePositionCheck.java
  java -cp /tmp/magicbox-key-panel-check com.magicbox.webview.KeyPanelHandlePositionCheck
  ```
  期望失败。
- [ ] **Step 3:** 实现几何模型，全部按同一单位（px）计算。
- [ ] **Step 4:** 重跑，期望 `KeyPanelHandlePositionCheck passed`。
- [ ] **Step 5:** 执行 `assembleDebug`。

---

### Task 6: 重写面板内容视图、分页和动作映射，并移除 Fn

**Files:**
- Modify: `app/src/main/java/com/magicbox/webview/KeyPanelOverlay.java`
- Modify: `app/src/main/java/com/magicbox/webview/KeyPanelController.java`
- Modify: `app/src/main/java/com/magicbox/webview/KeyPanelCatalog.java`
- Modify: `tools/KeyPanelCatalogCheck.java`

**Interfaces:**
- 保留 `KeyPanelOverlay.Listener` 和现有公开方法 `setListener`、`setAvailable`、`isOpen`、`close(boolean)`、`setModifiers`。
- 新增：
  ```java
  public interface HandlePositionListener { void onHandleCenterChanged(int centerDp); }
  public void setHandlePositionListener(HandlePositionListener listener);
  public void setPanelSettings(KeyPanelSettings settings, Integer savedHandleCenterDp);
  ```
- 保持 `KeyPanelController` 的构造参数和 `Host` 接口不变。

**本任务保留旧的右侧手柄打开/关闭交互和面板定位**，只替换内容区与分页；纵向手柄和左缘关闭条在 Task 7 实现。逐项做：

- [ ] **Step 1:** 在 `KeyPanelOverlay` 中建立新的内容结构：面板改为 `FrameLayout`（背景 `@drawable/bg_key_panel`，圆角/边框保留），移掉标题、提示、× 和 Fn 行；内部只保留 `ViewPager2`（纵向、固定 3 页）和底部页点容器，根布局不放任何会抢焦点的控件。
- [ ] **Step 2:** 实现组内 `ViewPager2`（横向）分页，每页是 `RecyclerView` 网格，列数由 `KeyPanelSettings.columns(group)` 决定；每个组保存自己的 `GroupPages` 和当前页 `currentGroup` / `int[3] groupPages`。内层页适配器在绑定/重建时把 `groupPages[group]` 设为当前项并注册页改变回调。外层页回调只记录 `currentGroup`；组切换停止后再更新面板高度（Task 7 一起改面板位置）。
- [ ] **Step 3:** 键帽继续用 `TextView` + `bg_key_cap`，按主题 `mbColorTextPrimary`/`mbColorAccent` 着色，选中状态只由 `modifiers` 决定；`setModifiers` 刷新当前所有存活网格适配器，不在绑定时把旧选中态写入。点击键只调用 `Listener.onKey(key)`，不自行关闭面板。文本使用 `setAutoSizeTextTypeUniformWithConfiguration`（建议 6–13sp）、单行、居中，避免长标签撑破键帽。
- [ ] **Step 4:** 按设计加页点：仅当当前组页数 > 1 时显示，当前页 accent、其他页低对比色；不监听点击。应用分组/页面尺寸规则：`availableRows = max(1, (webAreaHeight - 2*8dp - 8dp - 10dp) / 48dp)`，`panelHeight = visibleRows*48dp + 8dp + (pages>1 ? 10dp : 0)`；使用 `KeyPanelPageModel` 计算，面板宽度改为 `webAreaWidth - 16dp`。保留至少 1 行，不让面板超出可用区域；尾页不补空键。
- [ ] **Step 5:** 生成每组的按键列表：`KeyPanelSettings.order(group)` 的 id 经 `KeyPanelCatalog.findById` 映射后传给 `KeyPanelPageModel.compute`。`setPanelSettings` 保存 `settings`/`savedHandleCenterDp`（此时定位仍可沿用旧逻辑）、按 `KeyPanelSettings.equals` 跳过重复设置、更新面板背景 alpha 为 `100 - opacity`（只作用于 `bg_key_panel`，用 `mutate()`）、必要时重建页面并钳制当前页；不调用 listener。打开时重置到功能组第 0 页、所有组第 0 页；尺寸变化时保留组和页并钳制。
- [ ] **Step 6:** 在 `KeyPanelController`：移除 `onKey` 的 Fn 分支、移除所有 `FN_TOGGLE` 判断；`actionKeyCode` 增加 `ENTER→KEYCODE_ENTER`、`BACKSPACE→KEYCODE_DEL`、`SPACE→KEYCODE_SPACE`、`CONTEXT_MENU→KEYCODE_MENU`。保留 `FUNCTION` 的 F1–F12 动态映射、所有旧动作映射、一次性修饰键和输入法规则不变。
- [ ] **Step 7:** 从 `KeyPanelCatalog` 删除 `FN`、`FN_TOGGLE`、`fnKey()`、`mainKeys()`、`symbolKeys()`、`functionKeys()`；更新 `KeyPanelCatalogCheck` 去掉旧断言并断言不存在 id `fn`、目录为 64 个唯一键；`grep -RIn 'FN_TOGGLE\|fnKey\|mainKeys()\|symbolKeys()\|functionKeys()' app/src/main/java tools` 应无输出。
- [ ] **Step 8:** 执行 `javac` 的 `KeyPanelCatalogCheck` 命令，期望通过；再执行 `assembleDebug`，确认重写后构建恢复绿色。若编译失败，不要通过保留 Fn 来绕过，修到构建通过。

---

### Task 7: 实现纵向手柄、左缘关闭拖动条和面板定位

**Files:**
- Create: `app/src/main/res/drawable/bg_key_close_grip.xml`
- Modify: `app/src/main/java/com/magicbox/webview/KeyPanelOverlay.java`

**资源：**
- `bg_key_close_grip.xml`：矩形 shape，`?attr/mbColorAccent` 填充，约 4dp 圆角。

**交互行为：**
- 右缘手柄 28×56dp，保留现有打开拖动/点击语义；关闭状态下可上下拖动。
- 手柄中心：`savedHandleCenterDp` 按“相对 `webArea` 顶部的偏移”换算成 px（`Math.round(dp * density)`）交给 `KeyPanelHandlePosition.effectiveCenter`；`null` 时由模型取中点。模型返回绝对 px 中心，Overlay 用它定位手柄，并把同一绝对中心交给 `panelTop` 计算面板顶部，左右/上下内距为 8dp。
- 竖向拖动过程中只移动手柄；释放后把新中心相对 `webAreaTop` 的偏移按 `Math.round((centerPx - webAreaTopPx) / density)` 得到整数 dp，仅当与原保存值不同才调用 `HandlePositionListener`；`ACTION_CANCEL` 恢复原位、不回调、不保存。
- 手柄处于打开状态时隐藏；点击/左向拖动打开面板；竖向拖动优先于水平打开，水平右拖不打开。打开时重置组/页，关闭时按保存/钳制后的位置恢复手柄。
- 面板左侧放 20dp 触摸区 + 10dp 可见 `bg_key_close_grip`；只有向右拖动达到阈值或速度阈值才调用 `Listener.onPanelClosed()`，否则弹回。不能从面板空白或页面任意位置右滑关闭。
- 根布局不拦截触摸；只让手柄、左缘拖动条和面板自身消耗所属触摸。API 29+ 将手柄和左缘条的真实矩形加入 `setSystemGestureExclusionRects`。
- 窗口尺寸、系统栏、软键盘导致 `webArea` 变化时：保留当前组和页，仅钳制页索引；不把钳制后的手柄位置写回。`setAvailable(false)` 取消拖动并隐藏，`setAvailable(true)` 重新显示手柄。
- 保留 `panel` 从右侧滑入/滑出的动画和 `close(boolean)` 行为；所有焦点相关属性继续阻止子控件获取焦点。

- [ ] **Step 1:** 添加 `bg_key_close_grip.xml`。
- [ ] **Step 2:** 用 `KeyPanelHandlePosition` 实现有效中心、默认中点和面板顶部；保存 `savedHandleCenterDp` 字段，并在拖动释放时按相对顶部的整数 dp 回传。面板宽度沿用 Task 6 的 `webAreaWidth - 16dp`；这一步移除旧的“面板在中间”的定位逻辑，改用 `panelTop`。
- [ ] **Step 3:** 重做右缘手柄手势/动画和请求父控件不拦截触摸；添加左缘关闭条及其拖动逻辑。移除旧的根布局 `onInterceptTouchEvent` 右滑关闭和多余的状态字段。
- [ ] **Step 4:** 接入组切换停止后的高度更新和顶部重算；实现尺寸变化路径的页码钳制、打开时组/页重置、打开/关闭时手柄可见性和位置恢复。
- [ ] **Step 5:** 在 API 29+ 对 `handle` 和 `closeGrip` 设置手势排除矩形，并在尺寸变化后更新。
- [ ] **Step 6:** 执行 `assembleDebug`；确认 `grep -n 'onInterceptTouchEvent' app/src/main/java/com/magicbox/webview/KeyPanelOverlay.java` 无旧的右滑关闭拦截。

---

### Task 8: 新增 SharedPreferences 设置存储

**Files:**
- Create: `app/src/main/java/com/magicbox/webview/KeyPanelSettingsStore.java`

**Interfaces:**
```java
public final class KeyPanelSettingsStore {
    public KeyPanelSettingsStore(SharedPreferences prefs);
    public KeyPanelSettings load();
    public void setColumns(int group, int columns);
    public void setRows(int group, int rows);
    public void setOpacity(int opacity);
    public void setOrder(int group, List<String> ids);
    public Integer getHandleCenterDp();
    public void setHandleCenterDp(int centerDp);
}
```
- 键名：`key_panel_columns_0..2`、`key_panel_rows_0..2`、`key_panel_order_0..2`、`key_panel_opacity`、`key_panel_handle_center_dp`，全部在传入的 `magicbox_shell` SharedPreferences 中。
- `load()` 读 3 组列/行、透明度和 3 个顺序字符串，交给 `KeyPanelSettings.from` 归一化，返回不可变设置；缺省返回默认值。读取时不主动改手柄键。
- 每个设置 setter 用当前 `load()` 得到值，调用对应的 `with...` 归一化，再用一次 editor 写回全部键盘设置（列、行、透明度、3 组顺序），不写手柄键。手柄 getter 未设置时返回 `null`，setter 只写 `key_panel_handle_center_dp`；写入用 `apply()`。
- 顺序读写使用 `KeyPanelSettings.serializeOrder/parseOrder`。

- [ ] **Step 1:** 实现上述类；除 `SharedPreferences` 外不要引入 Android 视图依赖。
- [ ] **Step 2:** 执行 `assembleDebug`，确认存储类编译通过。

---

### Task 9: MainActivity 加载面板设置并持久化手柄位置

**Files:**
- Modify: `app/src/main/java/com/magicbox/webview/MainActivity.java`

**Interfaces:**
- 新增字段 `private KeyPanelSettingsStore keyPanelSettingsStore;`。
- 新增 `private void applyKeyPanelSettings()`，把 `keyPanelSettingsStore.load()` 和 `getHandleCenterDp()` 交给 `keyPanelOverlay.setPanelSettings(...)`。

- [ ] **Step 1:** 在 `onCreate` 里创建完 `prefs` 后、`bindShellViews()` 前创建 `keyPanelSettingsStore`。
- [ ] **Step 2:** 在 `bindShellViews` 中创建 Overlay/Controller 后注册
  ```java
  keyPanelOverlay.setHandlePositionListener(
      centerDp -> keyPanelSettingsStore.setHandleCenterDp(centerDp));
  ```
  并调用 `applyKeyPanelSettings()`；不要让 Controller 持有设置存储。
- [ ] **Step 3:** 在 `refreshKeyPanelAvailability()` 调用 `keyPanelController.refreshAvailability()` 前先调用 `applyKeyPanelSettings()`，覆盖弹窗关闭、页面切换、前后台和主题重建等所有路径。
- [ ] **Step 4:** 确认 `applyThemeInPlace` 重建 Overlay 后重新加载 store（手柄回调仍写入同一 prefs），且重新绑定不会叠加旧监听器。
- [ ] **Step 5:** 执行 `assembleDebug`。

---

### Task 10: 键盘设置入口、透明度和列/行设置弹窗

**Files:**
- Modify: `app/src/main/res/layout/dialog_settings.xml`
- Create: `app/src/main/res/layout/dialog_keyboard_settings.xml`
- Create: `app/src/main/res/layout/item_keyboard_group.xml`
- Modify: `app/src/main/res/values/strings.xml`
- Modify: `app/src/main/java/com/magicbox/webview/MainActivity.java`

**资源与 ID：**
- 在 `dialog_settings.xml` 的关闭按钮上方加 `Button`，id `keyboardSettingsButton`，文本 `@string/keyboard_settings_entry`，沿用现有 secondary 按钮样式和左右边距。
- `dialog_keyboard_settings.xml`：`ScrollView`（`bg_dialog`、`clipToOutline`、`fillViewport`）→ 垂直 `LinearLayout`（20dp 内边距）；标题、说明、`keyboardOpacitySeekBar` + `keyboardOpacityValue`，三个 `<include>` 分别 id `keyboardGroupFunction`、`keyboardGroupSymbols`、`keyboardGroupFkeys`（布局 `item_keyboard_group`），底部 `keyboardSettingsBackButton`。
- `item_keyboard_group.xml`：`keyboardGroupTitle`，及三列控件：`keyboardColumnsMinus/keyboardColumnsValue/keyboardColumnsPlus`、`keyboardRowsMinus/keyboardRowsValue/keyboardRowsPlus`。数值用 `TextView`（`MagicBoxInput` 样式或原生居中样式，固定宽度），加减按钮用 secondary 样式；此任务**不加**排序按钮。
- 新字符串：`keyboard_settings_entry`、`keyboard_settings_title`、`keyboard_settings_subtitle`、`keyboard_opacity_title`、`keyboard_group_function`、`keyboard_group_symbols`、`keyboard_group_fkeys`、`keyboard_columns_title`、`keyboard_rows_title`、`keyboard_back`。`keyboard_group_fkeys` 用 `F1–F12`。文案避免写死数字；动态值由代码拼接。

**MainActivity 方法：**
- `showSettingsDialog` 中找到 `keyboardSettingsButton` 并绑定到 `showKeyboardSettingsDialog()`。
- 新增 `private void showKeyboardSettingsDialog()`：`createStyledDialog(R.layout.dialog_keyboard_settings)` 创建、绑定控件、`show()`。透明度 `SeekBar` 最大值 100，初始值来自 store；用户拖动时按 `fromUser` 调用 `setOpacity(progress)` 并更新百分比标签，不写其他设置。
- 新增 `private void bindKeyboardGroup(Dialog dialog, int group, int groupRootId, int titleRes)` 和 `private void refreshKeyboardGroup(View groupRoot, int group)`：标题按资源设置；每次改变后重新 `load()`，更新列/行数值和按钮 enabled；点击加减调用 `setColumns/setRows`（store 会钳制），再刷新本组。按钮达到 4/10 列或 1/4 行时禁用。三个组的 include 之间互不同步。
- 返回按钮 `keyboardSettingsBackButton` 只 dismiss 当前弹窗；不设确认/取消/回滚。键盘设置弹窗可以叠在主设置弹窗之上，仍由 `createStyledDialog` 管理面板隐藏状态。

- [ ] **Step 1:** 添加字符串和 `item_keyboard_group.xml`。
- [ ] **Step 2:** 添加 `dialog_keyboard_settings.xml`，按上面的 ID 和顺序包含三个组。
- [ ] **Step 3:** 在 `dialog_settings.xml` 添加入口。
- [ ] **Step 4:** 在 `MainActivity` 实现入口绑定、透明度 SeekBar、三个组的绑定/刷新与加减按钮；初始化时避免 SeekBar 的初始 `setProgress` 触发一次写盘（先设 listener 前初始化，或忽略非 fromUser 事件）。
- [ ] **Step 5:** 执行 `assembleDebug`。若布局缺 ID 或资源，构建会失败，修到成功。

---

### Task 11: 排序弹窗与组内拖拽

**Files:**
- Modify: `app/src/main/res/layout/item_keyboard_group.xml`
- Create: `app/src/main/res/layout/dialog_keyboard_reorder.xml`
- Create: `app/src/main/res/layout/item_keyboard_reorder.xml`
- Modify: `app/src/main/res/values/strings.xml`
- Modify: `app/src/main/java/com/magicbox/webview/MainActivity.java`

**资源与 ID：**
- `item_keyboard_group.xml` 增加 `Button` id `keyboardReorderButton`（secondary 样式，文本使用 `@string/keyboard_reorder_button`）。
- `dialog_keyboard_reorder.xml`：垂直 `LinearLayout`（`bg_dialog`、约 20dp 内边距），标题 `keyboardReorderTitle`、说明 `keyboardReorderHint`、`RecyclerView` id `keyboardReorderList`（固定约 360dp 高，避免依赖 wrap_content 下的 weight），底部 `keyboardReorderBackButton`。
- `item_keyboard_reorder.xml`：一行 `TextView` id `keyboardReorderLabel`（现有键帽样式/主题色）和拖动手柄文本“≡”；行高约 48dp，行间留 6dp 间距。
- 新字符串：`keyboard_reorder_button`、`keyboard_reorder_title`（含 `%1$s` 组名）、`keyboard_reorder_hint`。复用 `keyboard_back`。

**MainActivity 方法：**
- 新增 `private void showKeyReorderDialog(int group, String groupTitle)`：通过 `createStyledDialog(R.layout.dialog_keyboard_reorder)` 创建；从 `keyPanelSettingsStore.load()` 取该组当前顺序，映射成 `List<KeyPanelCatalog.Key>`；设置标题、说明和 RecyclerView。列表布局用 `LinearLayoutManager`。
- 排序适配器（可写成 MainActivity 私有静态类或内部类）只展示传入的 `Key` 列表，`onCreateViewHolder`/`onBindViewHolder` 绑定标签；无需点击事件。`ItemTouchHelper.SimpleCallback(ItemTouchHelper.UP | ItemTouchHelper.DOWN, 0)` 附着到 RecyclerView；`onMove` 校验位置、`Collections.swap`、`notifyItemMoved`，然后把列表 id 顺序交给 `keyPanelSettingsStore.setOrder(group, ids)` 立即保存。禁止横向/跨组/滑出删除；`isLongPressDragEnabled()` 返回 true。
- 在 `bindKeyboardGroup` 中给 `keyboardReorderButton` 绑定 `showKeyReorderDialog(group, 组标题)`；标题字符串从同一个 `titleRes` 获取。排序弹窗关闭后回到键盘设置弹窗，不重置其数值。
- `dialog_keyboard_reorder.xml` 和 `item_keyboard_reorder.xml` 的 RecyclerView 不抢占 WebView 焦点（视图已由 Overlay 之外的 Dialog 展示，但避免主动 requestFocus）。

- [ ] **Step 1:** 添加字符串、排序弹窗布局和行布局。
- [ ] **Step 2:** 给 `item_keyboard_group.xml` 加排序按钮，并在 `bindKeyboardGroup` 绑定。
- [ ] **Step 3:** 实现适配器、ItemTouchHelper 的 onMove 及组内保存；确认没有把整组全部 id 重新随机化，只是交换当前位置。
- [ ] **Step 4:** 执行 `assembleDebug`。

---

### Task 12: 全量自动检查、构建和手动验证清单

**Files:**
- 无生产代码变更；只验证。

- [ ] **Step 1:** 编译并运行所有纯 Java 检查：
  ```bash
  rm -rf /tmp/magicbox-all-checks && mkdir -p /tmp/magicbox-all-checks
  javac -d /tmp/magicbox-all-checks -sourcepath app/src/main/java:tools \
    tools/AppLockCredentialsCheck.java tools/AppLockGracePolicyCheck.java tools/DownloadPolicyCheck.java \
    tools/KeyPanelCatalogCheck.java tools/KeyPanelHandlePositionCheck.java tools/KeyPanelInputCheck.java \
    tools/KeyPanelPageModelCheck.java tools/KeyPanelSettingsCheck.java tools/KeyPanelStateCheck.java \
    tools/PageScrollModeCheck.java tools/ServerOrderCheck.java tools/SessionIdleTimeoutCheck.java
  for c in AppLockCredentialsCheck AppLockGracePolicyCheck DownloadPolicyCheck KeyPanelCatalogCheck \
    KeyPanelHandlePositionCheck KeyPanelInputCheck KeyPanelPageModelCheck KeyPanelSettingsCheck \
    KeyPanelStateCheck PageScrollModeCheck ServerOrderCheck SessionIdleTimeoutCheck; do
    java -cp /tmp/magicbox-all-checks com.magicbox.webview.$c || exit 1
  done
  ```
  期望每个检查都打印自己的 `...Check passed`，进程退出码 0。
- [ ] **Step 2:** 运行既有脚本检查（若保留）：
  ```bash
  node tools/page_scripts_check.js
  node --check app/src/main/assets/page_size_report.js
  ```
- [ ] **Step 3:** 执行在线或离线构建并确认 APK：
  ```bash
  ANDROID_HOME=/tmp/android-sdk /home/sorc/tools/gradle-8.7/bin/gradle --console=plain assembleDebug
  test -f app/build/outputs/apk/debug/app-debug.apk && ls -lh app/build/outputs/apk/debug/app-debug.apk
  ```
- [ ] **Step 4:** 做一次静态回归检查：
  ```bash
  git diff --check
  git status --short
  grep -RIn 'FN_TOGGLE\|fnKey\|mainKeys()\|symbolKeys()\|functionKeys()' app/src/main/java tools
  ```
  最后一条应无输出；`git diff --check` 应无输出。
- [ ] **Step 5:** 本环境没有可用 Android 设备/模拟器，以下真机项只能记为未验证，并在交付说明中明确告知用户：
  1. 聚焦网页输入框时打开面板，点键不抢焦点、不收起软键盘。
  2. Ctrl/Alt/Shift/Cmd 单按选中、再按取消；组合后发送一次即清空；Shift 与 ASCII 符号组合不反转。
  3. 中文输入法组词中按修饰键不丢字、不重复；面板键先于组词；页面切换/弹窗/锁定时释放暂存。
  4. 三组上下滑、组内左右翻页、列数/行数/透明度修改后的分组高度和页码重算。
  5. 默认 10 列、1 行和 4 行上限、面板宽度等于 `webArea-16dp`、左缘拖动关闭、无头部/关闭按钮。
  6. 右缘手柄纵拖改变位置且记住，取消不保存，横滑/点击仍可打开；旋转/键盘弹出后只钳制不写回；重新打开后手单位置保持。
  7. 外部空白点击不触发关闭；面板内空白和键帽点击不关闭；左缘拖动关闭会清理修饰键；面板关闭后修饰键全部清除。
  8. 键盘设置弹窗和排序弹窗即时保存；返回/系统 Back 只关闭弹窗；组内排序重开保持，排序不跨组；重开面板加载新设置。
  9. 打开设置/文件选择/权限请求/JS 弹窗/App 锁/后台/主题切换时面板隐藏，事件结束后按当前状态恢复；主题切换后原有 WebView 会话保持。
  10. 从侧边面板发送 Enter/Backspace/空格/CM 到网页输入框和 xterm 类终端，检查 CM 是否映射到 `KEYCODE_MENU`；远端桌面/VNC 场景另由用户确认。
- [ ] **Step 6:** 若用户后来提供可用设备，再在真机逐项执行；不要把 Step 5 写成“已通过”。

---

## 执行边界

- 计划完成后先让用户确认计划及执行方式（subagent-driven-development 或 executing-plans），再开始改代码。
- Task 2–5 的纯 Java 模型必须保持旧 Fn API 存在；Task 6 一次完成目录清理、Controller 映射和 Overlay 重写后再恢复 Android 构建。
- 所有旧检查（`KeyPanelStateCheck`、`KeyPanelInputCheck`、App 锁、下载策略、会话超时、页面滚动模式、Server 顺序）必须在最终仍通过。
- 不提交、不发布改建 APK，除非用户明确要求。
