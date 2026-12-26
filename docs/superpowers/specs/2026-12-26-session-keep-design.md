# 会话保持设计（2026-12-26）

## 意图

MagicBox 目前只有一个 WebView。切换服务器时直接 `loadUrl`，旧页面被卸载，SSH、WebSocket 等长连接随之断开。用户希望在添加/编辑服务器时按服务器设置“会话保持”：切到别的服务再切回来，页面不重新加载、连接不断。同时切换深/浅主题也不能让已保留的会话断开。

## 目标

- 每个服务器有独立的“会话保持”开关，默认关闭，随服务器持久化。
- 开启时：该服务器持有自己的 WebView；切换服务器只隐藏/显示，切回时保留 JS 状态、滚动位置和连接，不重新加载。
- 未开启时：维持现状——离开即销毁页面，下次进入重新加载。
- 切换主题（深/浅/跟随系统）不重建 Activity，不销毁任何保留的页面。
- 顶部刷新按钮仍是手动重新加载当前显示的页面。

## 非目标

- 应用进程被杀/强退后恢复会话（WebView 与连接只存在进程内存里）。
- 跨设备同步配置。
- 预加载尚未访问过的服务器。

## 约束

- 不使用 AndroidX 或第三方依赖。
- minSdk 26，compileSdk 35，Java 17。
- 界面文案为中文，沿用现有自绘样式。
- 不改变 KeepAliveService 的职责。

## 方案

唯一可行的方案：每个开启会话保持的服务器各自持有一个 WebView，切换只是显示/隐藏；未开启的页面离开时销毁。仅在单 WebView 上保存/恢复页面状态无法保留 WebSocket 连接，因此不采用。

已否决的备选：
- 单 WebView + `saveState`/`restoreState` 或页面内状态恢复：连接仍然会断，不满足目的。
- 把保留页面放到 Service 或常驻全局：效果相同，复杂度更高，且仍会受进程生命周期限制。

## 设计决定

- `activity_main.xml` 把单个 `WebView` 改为 `FrameLayout` 容器 `webViewContainer`，WebView 按服务器由代码懒创建。
- `MainActivity` 维护 `Map<String, WebView> profileWebViews` 与 `activeWebView`：
  - 切走时，若旧服务器开启会话保持，则把它的 WebView 置为 `GONE` 并留在容器中；否则从容器移除并 `destroy()`。
  - 切回开启会话保持的服务器时直接复用其 WebView，不调用 `loadUrl`。
- `ServerProfile` 增加 `boolean keepSession`，JSON 键为 `keepSession`，缺省 `false`（旧数据兼容）。
- 编辑对话框增加复选框 `keepSessionCheckbox`，文案“会话保持”，附一行说明。
- 选择当前已显示的服务器不重新加载（需要重连时用刷新按钮）。
- 编辑已保存地址：当前显示的服务器立即加载新地址并丢弃旧会话；非当前且正被保留的服务器销毁其页面，下次进入按新地址加载。
- 关闭会话保持：对当前服务器不立即清空页面，只是切走后不再保留；对非当前服务器立即销毁其保留页面。
- 删除服务器时销毁其 WebView；若删的是当前服务器，切到剩余服务器的第一个。
- 返回键、文件选择回调都作用于 `activeWebView`。
- 主题切换改为原地换肤，而不是 `recreate()`：
  1. 更新 `appliedDarkTheme`，用全新的 `Resources.Theme` 重建 Activity 主题（`getResources().newTheme()` + `applyStyle` + `getTheme().setTo`）。不能反复 `setTheme`：同一 Theme 的 key 会追加并重排，平台按 key 缓存的主题属性 drawable（ripple/selector/shape）会串到另一套主题，切回浅色/系统后顶栏按钮仍保持深色；
  2. 把现有 WebView 从旧容器摘除（不销毁）；
  3. `setContentView` 重新膨胀壳界面并重新绑定控件与监听；
  4. 把 WebView 重新加入新容器并按当前选中服务器恢复可见性，同时更新 WebView 背景色。
  旋转屏幕等已由 Manifest 的 `configChanges` 避免重建，无需处理。
- `setThemeMode` 和 `onConfigurationChanged` 中有效的深浅变化都走原地换肤，不再调用 `recreate()`。
- `onSaveInstanceState` 仍只保存当前显示的 WebView 状态；进程重建后仅当前服务器恢复页面，其他保留的服务器在被切换到时按地址重新加载。
- 退出 Activity 时销毁所有保留的 WebView。

## 已知限制

- 进程被杀或强退后会话丢失，与现有后台保活限制一致。
- 每个保留的 WebView 都占用内存，只在确实需要长连接的服务器上开启。
- 保留数量不设上限；用户自行控制。
