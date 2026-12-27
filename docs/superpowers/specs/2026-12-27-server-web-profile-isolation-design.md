# 服务级 WebView 数据隔离与清理设计（2026-12-27）

## 意图

目前所有服务共用 WebView 的默认 Profile（一个应用级的 Cookie、缓存和网页存储空间）。
同一个网址下用不同账号登录不同服务时，后登录会覆盖共享 Cookie，切换服务后账号串用；
也无法只清除某一个服务的登录态。

用户希望：

1. 每个服务（服务条目）拥有独立的浏览器数据，同网址不同账号互不影响。
2. 编辑服务页面提供“清除本地数据”，只清空该服务的缓存、Cookie 和网页数据（含登录态）。
3. 删除服务时一并清理它的浏览器数据。

用户已经选定：隔离采用 WebView 多 Profile（方案一），清除入口放在编辑服务页面。

## 目标与边界

### 目标

- 按服务 ID 隔离 Cookie、localStorage/sessionStorage、IndexedDB、HTTP 缓存、
  Service Worker 等 WebView 站点数据。
- 页面被释放（切换服务、会话保持到期、退出页面）不丢登录态；重启应用后仍在。
- 清除数据只影响该服务，其他服务的登录态和页面不受影响。
- 删除服务时清理该服务的 Profile。
- 系统下载请求携带发起下载的 WebView 所属服务的 Cookie，而不是默认 Profile 的 Cookie。
- 不支持多 Profile 的旧 WebView 明确降级，不崩溃。

### 非目标

- 不在单个服务里同时登录多个账号；要多账号就建多个服务条目。
- 不把 WebView 数据放进 JSON 备份；恢复备份后登录态不迁移，需要重新登录。
- 不迁移旧版共享的登录态；升级后各服务从空数据开始。
- 修改服务 URL、名称或分组不自动清数据，需要时用清除按钮。
- 清除服务配置（名称、URL、分组、会话保持等）不属于本功能。
- Android 系统输入法或自动填充保存的账号密码不在 WebView Profile 管理范围内。

## 方案选择

### 隔离方式

考虑过：

1. 继续共用默认 Profile，只靠“每个服务一个 WebView”隔离页面和 DOM。WebView 的
   Cookie、localStorage、HTTP 缓存仍是整个应用共享，换 WebView 不会换这些数据。淘汰。
2. 应用自己保存并在请求中注入 Cookie。只能覆盖 Cookie，覆盖不了 localStorage、
   IndexedDB、缓存和 Service Worker，而且容易遗漏请求。淘汰。
3. 使用 WebView 多 Profile（`androidx.webkit`，`WebViewFeature.MULTI_PROFILE`）。
   WebView 原生按 Profile 隔离全部站点数据；项目已依赖 webkit 1.14.0。采用。

### 清除入口

考虑过：

1. 设置页“清除所有 WebView 数据”：会把所有服务一起登出。淘汰。
2. 只在删除服务时清数据：想保留服务、只换账号时无法重置。淘汰。
3. 在编辑服务页面提供“清除本地数据”（用户选择）：范围明确，只清该服务。采用。

### 清除机制

1. 释放页面后用 `WebStorageCompat.deleteBrowsingData` 就地清理当前 Profile。该 API
   需要 `WebViewFeature.DELETE_BROWSING_DATA`，不是所有支持多 Profile 的 WebView
   都有，跨版本行为也更不确定。
2. 删除旧 Profile，并让该服务改用新的 Profile 名（采用）。只依赖基础的
   MULTI_PROFILE API；清除后立刻得到空数据；旧 Profile 由删除接口异步释放，即使
   一时删不掉，也不会再把旧数据读回来。因此即使设备不支持 DELETE_BROWSING_DATA，
   清除按钮仍然可用。

## 设计

### Profile 命名与状态

- 新增一个管理类（暂定 `ServerWebData`）负责名称生成、代次和孤儿清理，状态存在
  独立的 SharedPreferences 文件（暂定 `server_web_data`），不进入备份白名单。
- Profile 名 = `mb-` + 服务 ID 的 SHA-256 前 16 字节的小写十六进制（32 字符）
  + `-g` + 代次数字，例如 `mb-3f0a...c1-g0`。服务 ID 可能来自备份，任意字符都
  可能出现；哈希避免非法字符、超长名称和冲突，且同一个服务 ID 始终得到同一基名。
- 每个服务 ID 保存一个代次，初始为 0。服务当前使用的 Profile 是“基名 + 当前代次”。
  清除数据或删除服务时先把代次 +1 并保存，再处理旧代次。服务删除后仍保留代次
  记录，避免同一个服务 ID 重新加入（例如恢复备份）时复用旧名而读回旧数据。代次
  记录只随应用数据一起清除。
- Profile 名只由服务 ID 和代次决定，不依赖名称、URL 或分组；修改这些字段不会影响
  已有登录态。
- 每次应用启动后、创建任何页面 WebView 之前，清理孤儿 Profile：通过
  `ProfileStore.getAllProfileNames()` 列出全部名称，只处理以 `mb-` 开头的名称；
  如果它不等于任何当前服务的当前 Profile 名，就调用 `ProfileStore.deleteProfile`
  删除。删除返回 false 或抛异常时忽略并留到下次启动重试。默认 Profile 不属于
  `mb-` 前缀，不会被这里删除。
  - 这同时处理“清除后旧 Profile 删除失败”“删除服务后残留”“恢复备份后不再存在
    的服务”三种情况，不需要额外维护待清理列表。
  - 启动时页面尚未创建，删除最容易成功；运行中删不掉的旧 Profile 也仍处于未引用
    状态，下次启动会再删。
- `setProfile` 会在 Profile 不存在时创建它，不需要启动时预创建所有服务的 Profile，
  也不要用 `ProfileStore.getOrCreateProfile/getProfile`（文档说明会让 Profile 留在
  内存里，导致之后无法删除）。

### WebView 绑定

- 支持多 Profile 时，在页面 WebView 创建后、任何其他 WebView 设置或加载之前调用
  `WebViewCompat.setProfile(webView, name)`。创建页面的路径只有 `createPage`，
  在 `configureWebView` 最开始调用，恢复保存状态的 WebView 也走同一路径。
- 释放页面不会删除 Profile，登录态留在磁盘上，下次打开同一服务仍然存在。
- 用 `WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)` 判断是否支持。
  不支持时不调用任何 Profile API，继续使用默认 Profile（与现在的行为一致）。

### 清除本地数据（编辑服务）

- `dialog_edit_server.xml` 在原有字段下方、底部操作行上方新增“本地数据”区域：
  一句说明“只清除该服务的登录态、Cookie、缓存和网页数据，不影响其他服务”，
  一个“清除本地数据”按钮（使用现有描边按钮样式，避免与保存主按钮抢视觉）。
  新增服务时不显示该区域。
- 点按钮先弹出确认框（复用 `dialog_confirm_delete.xml` 的样式，替换标题和按钮
  文案）：标题“清除本地数据？”，说明将清空该服务的登录态、Cookie、缓存和网页
  数据且不影响其他服务；若该服务正在使用，页面会重新加载。按钮为“取消 / 清除”。
- 确认后按顺序执行：
  1. 释放该服务现有的页面（包括被会话保持保活的页面），确保没有存活的 WebView
     继续引用旧 Profile。
  2. 把该服务的代次 +1 并保存，得到新的 Profile 名。
  3. 尝试删除旧 Profile；删不掉就保持原样，交给下次启动的孤儿清理。
  4. 如果该服务是当前选中的服务，用新 Profile 重新加载当前页面（仍使用已保存的
     服务 URL）；不是当前服务时不重新加载，它下次被打开时自然使用新 Profile。
  5. 关闭确认框，提示“已清除本地数据”。不关闭编辑服务弹窗，也不修改服务名称、
     URL、分组、会话保持等配置。
- 清除是否完成以“应用已经不再使用旧 Profile，新页面是空数据”为准，不以删除接口
  立刻释放磁盘空间为准。
- 不支持多 Profile 时，在“本地数据”区域位置显示“当前系统 WebView 不支持按服务
  隔离数据，无法单独清除该服务的数据”，不显示清除按钮。

### 删除服务

- 编辑弹窗中确认删除服务后，在原有删除逻辑之前先做与清除相同的 Profile 处理：
  释放该服务页面 → 代次 +1（保留代次记录）→ 尝试删除旧 Profile（失败留给下次
  启动孤儿清理）→ 移除服务配置。统一调用同一个“丢弃该服务当前 Profile”的方法。
- 原有删除确认文案可以补充“并清除该服务的浏览器数据”，确认流程不变；不会影响
  其他服务的 Profile。

### 系统下载的 Cookie

- 系统下载（`DownloadManager`）现在从默认 `CookieManager` 读取 Cookie。改为传入
  发起下载的 WebView，在支持多 Profile 时一律用
  `WebViewCompat.getProfile(webView).getCookieManager()` 取这个 WebView 实际所属
  Profile 的 Cookie（个别页面绑定失败退回默认 Profile 时自然取默认 Cookie）；
  不支持多 Profile 时继续用默认 `CookieManager`。
- 页面内 JS 抓取下载由该 WebView 自己发请求，Cookie 随页面 Profile 自动携带，
  无需额外处理。

### 升级迁移与旧共享数据

- 升级后不迁移旧登录态；各服务首次用新 Profile 打开时是空数据，需要重新登录。
- 旧共享默认 Profile 的数据不再被任何页面使用。为避免残留登录态和占用空间，
  升级后首次启动且支持多 Profile 时清理一次默认 Profile：
  - 支持 `WebViewFeature.DELETE_BROWSING_DATA` 时调用
    `WebStorageCompat.deleteBrowsingData(WebStorage.getInstance(), ...)`，清理默认
    Profile 的缓存、Cookie、JS 存储等。
  - 不支持时调用 `CookieManager.getInstance().removeAllCookies(null)` 和
    `WebStorage.getInstance().deleteAllData()`；旧 HTTP 缓存不主动删，但不再使用。
  - 完成后写一个标记，只执行一次；全新安装时执行也无副作用（默认 Profile 本来
    就是空的）。清理在第一个页面 WebView 创建前发起，异步结果不阻塞界面。
- 不支持多 Profile 时不执行上述清理，继续使用默认 Profile（保持现有共享行为）。

### 兼容与降级

- 不支持 MULTI_PROFILE：所有服务继续用默认 Profile；页面不设置 Profile；编辑服务
  页面显示上述不支持提示且没有清除按钮；删除服务只删配置，不能只清一个服务的
  共享数据；系统下载继续用默认 CookieManager；不清理旧默认数据。
- 个别设备上 `setProfile` 意外抛异常时不崩溃：记录日志，只让这一个页面退回默认
  Profile 加载，并提示一次“该服务无法隔离数据，建议更新 Android System
  WebView”。已经绑定到各自 Profile 的其他页面保持原样，不清空、不重建；之后的
  新页面仍会正常尝试隔离（失败时同样退回默认并只提示一次，避免反复弹错）。
  这是“按页面实际绑定”的规则：系统下载取该 WebView 实际所属 Profile 的 Cookie；
  编辑服务的“本地数据”按钮仍按 MULTI_PROFILE 支持情况显示，清除/删除仍按服务
  当前代次的 Profile 操作。绑定失败只影响那个页面当次使用默认 Profile，不代表
  其他页面降级。
- `deleteProfile` 抛异常时忽略并留给孤儿清理；因为已经切换到新代次，页面数据隔离
  不受影响。

### 并发与生命周期

- 清除和删除都先同步释放该服务的所有页面（`releaseWebView`），再切换代次，避免
  新页面和旧页面同时使用旧 Profile。
- 清理孤儿 Profile 只在应用启动、页面创建之前执行，避免误删仍被当前页面使用的
  Profile；恢复备份时先释放全部页面，再按新服务列表重算当前 Profile 名，也可以
  在此时做一次同样的孤儿清理（删除失败留给下次启动）。
- Profile 数据和应用配置一样保存在应用私有目录，卸载应用或清除应用存储会一并
  删除。Activity 重建时重新设置 Profile，登录态不丢。

## 测试与验收

### 自动检查（纯 Java，沿用 tools/*Check.java 的方式）

- 服务 ID 到 Profile 基名的映射稳定、格式统一；中文、空格、斜杠、超长 ID 都能
  生成合法名称；不同 ID 极大概率不同。
- 代次递增、当前 Profile 名计算、删除服务后代次记录保留、同 ID 重新加入不会得到
  旧 Profile 名。
- 孤儿名单计算：只包含 `mb-` 前缀且不属于当前服务当前代次的名称；当前名称不被删，
  非 `mb-` 名称（如默认 Profile）不碰。
- 清除后旧名称进入孤儿名单，新名称成为当前名称。

### 真机手工验证

1. 建两个网址相同、账号不同的服务，分别登录后来回切换、重启应用，两个账号仍然
   各自保持。
2. 当前服务下清除本地数据：确认后页面重新加载为未登录状态，另一个服务仍保持登录。
3. 对非当前（含被会话保持保活的）服务清除数据：它的页面被释放，另一服务不受影响，
   再次打开该服务时是空的。
4. 删除一个服务后，同网址的另一个服务仍保持登录；重新创建同 ID 的服务（若可行）
   或恢复包含旧服务的备份，不会读回旧登录态。
5. 新服务首次打开是空数据，不会继承同网址其他服务的登录态。
6. 从已登录服务下载文件，下载请求带的是该服务账号的 Cookie。
7. 旧 WebView 降级路径：没有清除按钮、显示不支持提示，页面和删除功能不崩溃。
8. 升级后旧默认共享数据被清理一次；之后启动不再重复。

目前没有真机连接，自动检查只能覆盖纯 Java 逻辑；WebView 隔离、Profile 删除和
下载 Cookie 需要打签名 APK 后在手机上验证。

## 相关代码位置

- `app/src/main/java/com/magicbox/webview/MainActivity.java`：WebView 创建与配置、
  释放页面、编辑/删除服务、下载、升级和启动流程。
- `app/src/main/res/layout/dialog_edit_server.xml`：编辑服务弹窗，“本地数据”区域。
- `app/src/main/res/values/strings.xml`：按钮、说明、确认框文案。
- 新增管理类及对应的 `tools/*Check.java` 检查脚本（实现计划中确定具体命名）。
