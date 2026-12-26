# 服务列表拖拽排序 Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 在“服务”弹窗中长按拖动服务行调整顺序，松手后保存，并在过滤、状态刷新和弹窗关闭时保持现有行为。

**Architecture:** 服务列表从 `ScrollView` + 线性添加行改为 `RecyclerView` + 私有 `ServerListAdapter`，用 `ItemTouchHelper` 实现拖动、换位动画和边缘自动滚动。`profiles` 仍是唯一权威列表；拖动只调整它与 Adapter 可见列表的顺序，松手或关闭弹窗时调用现有 `saveProfiles()` 写入 JSON。

**Tech Stack:** Android 原生 Java 17，AndroidX `recyclerview:1.4.0`，`ItemTouchHelper`，`SharedPreferences` + JSON。

**Spec:** `docs/superpowers/specs/2026-12-26-server-drag-sort-design.md`

## Global Constraints

- 新增依赖只能是 `androidx.recyclerview:recyclerview:1.4.0`。
- minSdk 26，compileSdk 35，Java 17；中文界面，沿用现有样式。
- 不改变 `server_profiles` JSON 字段或格式，不改当前选中服务，不销毁或重载 WebView。
- 过滤框 trim 后非空时禁止拖动；可见服务少于 2 个时不启动拖动；过滤状态下长按显示提示“清除筛选后可拖动排序”。
- 工作区已有与本次无关的未提交改动（README、strings.xml、图标）。本次只修改任务列出的内容，不触碰图标，不执行 `git add` / `git commit`，全部改动留给用户检查后提交。
- 构建命令（本机没有 `gradlew`，recyclerview 尚未缓存，首次需联网）：
  `ANDROID_HOME=/tmp/android-sdk /home/sorc/tools/gradle-8.7/bin/gradle --console=plain assembleDebug`

## Review Focus

- 过滤生效时（trim 后非空）长按和拖动都必须无效，隐藏服务的顺序不能被改动；`ServerOrderCheck` 覆盖 `canDrag`，适配器在长按和 `getMovementFlags` 两处都检查。
- 拖动结束后顺序必须写入 `server_profiles`，拖到一半关闭弹窗也不能丢失；由 `clearView` 和弹窗 dismiss 两处调用 `saveOrderIfDirty()` 保证，最终由真机验收。
- 排序不能改变当前选中的服务，也不能触发任何 WebView 切换、重载或销毁；适配器只移动列表并保存，真机验收确认当前标记和会话保持不变。
- 过滤、状态刷新和空列表时不能崩溃或把顺序重置；`setQuery` 每次从 `profiles` 重建可见列表，状态刷新只带 payload 重绑可见行，真机验收确认滚动位置和顺序稳定。
- 只有一个服务或过滤后只有一个结果时长按不能触发拖动，也不显示“清除筛选”提示（只有过滤生效时才显示）；由 `canDrag` 检查和真机验收覆盖。

---

### Task 1: 排序与拖动资格工具

**Files:**
- Create: `app/src/main/java/com/magicbox/webview/ServerOrder.java`
- Create: `tools/ServerOrderCheck.java`

**Interfaces:**
- Consumes: 无。
- Produces:
  - `static <T> boolean move(List<T> list, int from, int to)`：合法且 `from != to` 时把 `from` 元素移到 `to` 并返回 `true`；`list == null`、下标越界或 `from == to` 时不修改并返回 `false`。
  - `static boolean canDrag(String query, int visibleCount)`：`query == null` 或 trim 后为空，且 `visibleCount > 1` 时为 `true`。

- [ ] **Step 1: 写失败检查**

```java
package com.magicbox.webview;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public final class ServerOrderCheck {
    public static void main(String[] args) {
        List<String> order = new ArrayList<>(Arrays.asList("a", "b", "c", "d"));
        check(ServerOrder.move(order, 0, 2) && order.equals(Arrays.asList("b", "c", "a", "d")), "move down");
        check(ServerOrder.move(order, 3, 1) && order.equals(Arrays.asList("b", "d", "c", "a")), "move up");
        check(!ServerOrder.move(order, 1, 1), "same index");
        check(!ServerOrder.move(order, -1, 0), "negative from");
        check(!ServerOrder.move(order, 0, order.size()), "to out of bounds");
        check(order.equals(Arrays.asList("b", "d", "c", "a")), "failed moves leave list unchanged");
        List<String> nullList = null;
        check(!ServerOrder.move(nullList, 0, 1), "null list");
        check(ServerOrder.canDrag("", 2), "empty query, two rows");
        check(ServerOrder.canDrag(null, 2), "null query, two rows");
        check(ServerOrder.canDrag("   ", 2), "blank query, two rows");
        check(!ServerOrder.canDrag("web", 2), "active filter blocks drag");
        check(!ServerOrder.canDrag("", 1), "single row cannot drag");
        System.out.println("ServerOrderCheck passed");
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
```

- [ ] **Step 2: 运行检查确认先失败**

Run: `rm -rf /tmp/magicbox-server-order-check && mkdir -p /tmp/magicbox-server-order-check && javac -d /tmp/magicbox-server-order-check tools/ServerOrderCheck.java`
Expected: 编译失败，提示找不到符号 `ServerOrder`。

- [ ] **Step 3: 实现 `ServerOrder`**

新增包级私有 final 类 `com.magicbox.webview.ServerOrder`，构造器私有。`move` 用 `List.remove(int)` 取出元素，再 `List.add(int, T)` 插入；先判断 `list == null`、`from`/`to` 对 `list.size()` 越界和 `from == to`。`canDrag` 用 `query == null || query.trim().isEmpty()` 判断无过滤，并要求 `visibleCount > 1`。

- [ ] **Step 4: 运行检查确认通过**

Run: `rm -rf /tmp/magicbox-server-order-check && mkdir -p /tmp/magicbox-server-order-check && javac -d /tmp/magicbox-server-order-check app/src/main/java/com/magicbox/webview/ServerOrder.java tools/ServerOrderCheck.java && java -cp /tmp/magicbox-server-order-check com.magicbox.webview.ServerOrderCheck`
Expected: 输出 `ServerOrderCheck passed`。

---

### Task 2: 服务列表改用 RecyclerView

**Files:**
- Modify: `app/build.gradle`
- Modify: `app/src/main/res/layout/dialog_servers.xml`
- Modify: `app/src/main/java/com/magicbox/webview/MainActivity.java`

**Interfaces:**
- Consumes: 现有 `profiles`、`selectedProfileId`、`bindServerStatus(ServerProfile, View)`、`selectServer(ServerProfile)`、`showEditServerDialog(ServerProfile)`、`saveProfiles()`、`dp(int)`、`createStyledDialog(int)`、`setOnDialogDismissed(Dialog, OnDismissListener)`。
- Produces（Task 3 会用到这些名字）:
  - 布局控件 `R.id.serverList`（`RecyclerView`），替换原 `serverListScroll` / `serverListContainer`。
  - `private final class ServerListAdapter extends RecyclerView.Adapter<ServerListAdapter.ServerViewHolder>`。
  - Adapter 字段 `private final List<ServerProfile> visibleProfiles`、`private String keyword`。
  - Adapter 方法 `void setQuery(String query)`、`void refreshStatuses()`、`private void updateEmptyState()`；状态刷新 payload 常量 `private static final int PAYLOAD_STATUS = 0`。
  - `ServerViewHolder` 的 `bind(ServerProfile profile)` 设置名称、地址、当前标记、状态、行点击选择并关闭、编辑点击关闭并打开编辑弹窗。

- [ ] **Step 1: 添加依赖**

`app/build.gradle` 的 `dependencies` 中增加：
`implementation "androidx.recyclerview:recyclerview:1.4.0"`

- [ ] **Step 2: 替换弹窗列表布局**

`dialog_servers.xml` 删除 `ScrollView` 及其中的 `LinearLayout`，改为：

```xml
<androidx.recyclerview.widget.RecyclerView
    android:id="@+id/serverList"
    android:layout_width="match_parent"
    android:layout_height="wrap_content"
    android:layout_marginTop="12dp"
    android:fadeScrollbars="false"
    android:overScrollMode="never"
    android:scrollbars="vertical" />
```

保留 `serverFilterInput`、`serverEmptyView`、`closeServersButton`、`addServerButton` 和原有外边距/间距。

- [ ] **Step 3: 增加 imports**

`MainActivity.java` 增加：
`androidx.recyclerview.widget.LinearLayoutManager`、`androidx.recyclerview.widget.RecyclerView`，并删除不再使用的 `android.widget.ScrollView`。

- [ ] **Step 4: 在 `showServerListDialog()` 接入 Adapter**

把 `showServerListDialog()` 改为：
- `RecyclerView list = dialog.findViewById(R.id.serverList);`
- 保留 `empty`、`filterInput`、`closeButton`、`addButton`。
- 创建 `final ServerListAdapter adapter = new ServerListAdapter(dialog, list, empty);`
- `list.setLayoutManager(new LinearLayoutManager(this));`、`list.setAdapter(adapter);`
- `filterInput.setVisibility(profiles.isEmpty() ? View.GONE : View.VISIBLE);`
- `adapter.setQuery("");`
- 过滤 `afterTextChanged` 调用 `adapter.setQuery(s.toString());`
- 状态 ticker 每次调用 `adapter.refreshStatuses();`
- `setOnDialogDismissed(dialog, dismissed -> statusHandler.removeCallbacks(statusTicker));`
- 关闭、添加按钮和 `dialog.show()` 逻辑不变。

- [ ] **Step 5: 添加 `ServerListAdapter` 并删除旧方法**

在 `MainActivity` 内新增私有内部类 `ServerListAdapter`：
- `setQuery(String query)`：`keyword` 取 `query == null ? "" : query.trim().toLowerCase(Locale.ROOT)`；`visibleProfiles.clear()` 后按现有匹配规则遍历 `profiles`（名称或 URL 包含 keyword，不区分大小写）填充可见列表；调用 `notifyDataSetChanged()` 和 `updateEmptyState()`。
- `updateEmptyState()`：没有可见项时隐藏 RecyclerView、按 `profiles.isEmpty()` 选择 `R.string.server_empty` 或 `R.string.server_search_empty` 并显示空状态；否则隐藏空状态、显示 RecyclerView，并把 RecyclerView 高度设为 `Math.min(dp(380), visibleCount * dp(88) + dp(4))`。
- `refreshStatuses()`：`itemCount > 0` 时调用 `notifyItemRangeChanged(0, itemCount, PAYLOAD_STATUS)`。
- `onCreateViewHolder` inflate `R.layout.item_server` 并返回 `ServerViewHolder`；`onBindViewHolder(holder, position)` 调 `holder.bind(visibleProfiles.get(position))`；`onBindViewHolder(holder, position, payloads)` 在 `payloads` 包含 `PAYLOAD_STATUS` 时只调用 `bindServerStatus(visibleProfiles.get(position), holder.itemView)`，否则调用默认两参数版本。
- `ServerViewHolder.bind(profile)` 复用原 `createServerRow` 的绑定逻辑：设置 serverRowName、serverRowUrl、serverRowCurrent、`bindServerStatus`、行点击 `selectServer(profile); listDialog.dismiss()`、编辑点击 `listDialog.dismiss(); showEditServerDialog(profile)`。不再需要给行 `setTag(profile)`。
- 删除旧的 `refreshServerList(...)`、`refreshServerStatuses(LinearLayout)`、`createServerRow(...)` 方法；`refreshServerStatuses` 改名为 Adapter 的 `refreshStatuses`。

- [ ] **Step 6: 构建验证**

Run: `ANDROID_HOME=/tmp/android-sdk /home/sorc/tools/gradle-8.7/bin/gradle --console=plain assembleDebug`
Expected: 下载 `androidx.recyclerview:recyclerview:1.4.0`，最终 `BUILD SUCCESSFUL`。

- [ ] **Step 7: 静态确认旧列表代码已移除**

Run: `grep -n "serverListScroll\|serverListContainer\|refreshServerList\|createServerRow\|refreshServerStatuses" app/src/main/java/com/magicbox/webview/MainActivity.java app/src/main/res/layout/dialog_servers.xml`
Expected: 没有输出。

---

### Task 3: 拖拽排序、保存与文档

**Files:**
- Modify: `app/src/main/java/com/magicbox/webview/MainActivity.java`
- Modify: `app/src/main/res/values/strings.xml`
- Modify: `README.md`

**Interfaces:**
- Consumes: Task 1 的 `ServerOrder.move(...)`、`ServerOrder.canDrag(...)`；Task 2 的 `visibleProfiles`、`keyword`、`setQuery`、`refreshStatuses`、`ServerViewHolder`。
- Produces:
  - 字符串资源 `servers_subtitle` 更新为“选择要访问的 Web 服务地址，长按拖动排序”；新增 `server_drag_filtered_hint` 为“清除筛选后可拖动排序”。
  - Adapter 字段/方法：`private ItemTouchHelper touchHelper`、`private boolean dragging`、`private boolean orderDirty`、`void attachTouchHelper(ItemTouchHelper helper)`、`void saveOrderIfDirty()`、`private boolean canDrag()`、`private boolean moveRow(int from, int to)`、`final ItemTouchHelper.Callback dragCallback`。
  - `showServerListDialog()` 创建 `new ItemTouchHelper(adapter.dragCallback)`、`attachToRecyclerView(list)`、`adapter.attachTouchHelper(touchHelper)`。

- [ ] **Step 1: 更新文案**

- `servers_subtitle` 改为 `选择要访问的 Web 服务地址，长按拖动排序`。
- 新增 `<string name="server_drag_filtered_hint">清除筛选后可拖动排序</string>`。

- [ ] **Step 2: 在 Adapter 中接入拖动资格与顺序保存**

- `canDrag()` 返回 `ServerOrder.canDrag(keyword, visibleProfiles.size())`。
- `attachTouchHelper(ItemTouchHelper helper)` 保存 `touchHelper`。
- `moveRow(int from, int to)`：`!canDrag()` 时返回 `false`；调用 `ServerOrder.move(visibleProfiles, from, to)`，失败返回 `false`；再调用 `ServerOrder.move(profiles, from, to)`，调用 `notifyItemMoved(from, to)`，设 `orderDirty = true`，返回 `true`。
- `saveOrderIfDirty()`：`orderDirty` 为 `true` 时先置 `false`，再调用 `saveProfiles()`。
- `refreshStatuses()` 开头增加 `if (dragging) return;`。

- [ ] **Step 3: 定义 `dragCallback` 与行内长按**

`dragCallback` 为 `new ItemTouchHelper.SimpleCallback(ItemTouchHelper.UP | ItemTouchHelper.DOWN, 0)`：
- `getMovementFlags(...)`：`canDrag()` 为 `false` 时返回 `0`；否则返回 `makeMovementFlags(UP | DOWN, 0)`。
- `isLongPressDragEnabled()` 返回 `false`（长按由行自己处理，便于显示过滤提示）。
- `onMove(...)`：取两个 `ViewHolder` 的 `getBindingAdapterPosition()`，均非负时返回 `moveRow(from, to)`。
- `onSwiped(...)`：空实现。
- `onSelectedChanged(viewHolder, actionState)`：调用父类；`actionState == ItemTouchHelper.ACTION_STATE_DRAG` 且 `viewHolder != null` 时设 `dragging = true`，并给 `viewHolder.itemView` 设 `setElevation(dp(6))`、`setAlpha(0.96f)`。
- `clearView(recyclerView, viewHolder)`：调用父类；把 `viewHolder.itemView` 的 `elevation` 恢复为 `0f`、`alpha` 恢复为 `1f`；若 `dragging` 为 `true` 则设 `dragging = false` 并调用 `saveOrderIfDirty()`。

`ServerViewHolder.bind(profile)` 中设置 `row.setOnLongClickListener(...)`：
- 若 `canDrag()` 为 `true` 且 `touchHelper != null`，调用 `touchHelper.startDrag(this)`（`this` 为当前 ViewHolder）。
- 若 `canDrag()` 为 `false` 且 `keyword` 非空，用 `Toast.makeText(MainActivity.this, R.string.server_drag_filtered_hint, Toast.LENGTH_SHORT).show()` 提示。
- 始终返回 `true`，避免长按后触发行点击或编辑。

- [ ] **Step 4: 在弹窗中创建并连接 `ItemTouchHelper`**

`showServerListDialog()` 中，在 `list.setAdapter(adapter)` 之后：
```java
final ItemTouchHelper touchHelper = new ItemTouchHelper(adapter.dragCallback);
touchHelper.attachToRecyclerView(list);
adapter.attachTouchHelper(touchHelper);
```
把 `setOnDialogDismissed` 回调改为同时做三件事：
```java
setOnDialogDismissed(dialog, dismissed -> {
    statusHandler.removeCallbacks(statusTicker);
    touchHelper.attachToRecyclerView(null);
    adapter.saveOrderIfDirty();
});
```

- [ ] **Step 5: 更新 README**

- 第一条 Features 中补充：列表可长按拖动排序，顺序会保存；过滤生效时不能拖动。
- Requirements 里把 “AndroidX WebKit and Credential Manager libraries” 改为包含 RecyclerView 的表述，说明它同样声明在 `app/build.gradle`。

- [ ] **Step 6: 运行全部检查与构建**

Run:
```bash
rm -rf /tmp/magicbox-server-order-check && mkdir -p /tmp/magicbox-server-order-check
javac -d /tmp/magicbox-server-order-check app/src/main/java/com/magicbox/webview/ServerOrder.java tools/ServerOrderCheck.java
java -cp /tmp/magicbox-server-order-check com.magicbox.webview.ServerOrderCheck
ANDROID_HOME=/tmp/android-sdk /home/sorc/tools/gradle-8.7/bin/gradle --console=plain assembleDebug
```
Expected: `ServerOrderCheck passed`，Gradle `BUILD SUCCESSFUL`，APK 位于 `app/build/outputs/apk/debug/app-debug.apk`。

- [ ] **Step 7: 静态检查关键接线**

Run: `grep -n "ItemTouchHelper\|SaveOrderIfDirty\|saveOrderIfDirty\|server_drag_filtered_hint\|ServerOrder.canDrag\|ServerOrder.move" app/src/main/java/com/magicbox/webview/MainActivity.java app/src/main/res/values/strings.xml`
Expected: 能看到 `dragCallback`、`attachTouchHelper`、dismiss 保存、`canDrag`、`moveRow` 和文案引用。

- [ ] **Step 8: 真机验收（当前环境无法执行，交给用户）**

用新构建的 debug APK 覆盖安装后在手机确认：
- 长按任意行出现抬起效果，拖动时有实时换位动画，靠近列表上下边缘会自动滚动。
- 松手后重开弹窗顺序保持；彻底关闭并重启应用后顺序仍保持。
- 过滤框有内容时长按显示“清除筛选后可拖动排序”，不能拖动；清空过滤后恢复拖动。
- 只有一个服务或只有一个过滤结果时长按不拖动，也不显示过滤提示。
- 拖动过程中及之后，当前服务标记不变，已保持的会话不掉线、不重载，空闲时间和“会话保持”标签继续刷新。
- 列表高度、空状态、点击选择、编辑、关闭、添加服务行为与改动前一致。
- 取消或清空过滤后列表顺序与拖动后的权威顺序一致，没有隐藏项丢失或重复。
