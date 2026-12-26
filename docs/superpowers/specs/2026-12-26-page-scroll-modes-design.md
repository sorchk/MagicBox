# 每服务器网页显示模式设计（2026-12-26）

## 意图

MagicBox 里有些网页没有做移动端适配：网页按桌面宽度排版，但自己用
`viewport width=device-width` 配合固定宽度或 `overflow: hidden` 把超出屏幕的
内容裁掉。WebView 认为文档宽度就等于屏幕宽度，最外层没有可滚动范围，用户只能
看到左上角一部分，既不能左右拖动，也不能操作被裁掉的控件。

用户希望在添加/编辑服务器的对话框里，为每个服务器单独选择网页显示方式：
保留现在的行为作为默认，另外提供三种解决方式（自动识别并改写视口、只开缩放与
滚动条、用外壳的原生双向滚动容器完整铺开页面）。

## 目标

- 每个服务器独立保存“网页显示模式”，四个选项：
  1. **默认（当前行为）**：完全不改变现有 WebView 设置。
  2. **自动适配**：开启双指缩放和常显双向滚动条；页面加载后识别内容宽度，
     若页面比屏幕宽（含被 `overflow: hidden` 裁掉的情况），改写 viewport 为
     桌面宽度，让页面按桌面布局完整展开，由 WebView 原生滚动。
  3. **仅缩放与滚动条**：只开启双指缩放和常显双向滚动条，不改网页。
  4. **外层双向滚动**：把 WebView 按桌面宽度（默认 1280 CSS px，内容更宽时
     取内容宽度）和内容高度完整铺开，外面套原生横向 + 纵向滚动容器，由外壳
     提供最外层双向滚动和滚动条。
- 默认值为“默认（当前行为）”；旧版本保存的服务器没有该字段时也按默认处理。
- 在添加/编辑服务器对话框里切换；切换当前正在显示的服务器模式时，按新模式
  重载该页面；已保留但未显示的服务器只销毁旧 WebView，下次选中时按新模式重建。
- 四种模式互不影响：默认模式的行为与改动前逐字节一致。

## 非目标

- 不改动会话保持、空闲超时、主题换肤、锁屏、自动填充、文件上传等已有功能。
- 不引入新依赖，不接入第三方浏览器内核。
- 不保证修复所有页面：由网页内部滚动容器裁掉、或需要点击特定按钮才能展开的
  内容，不在自动适配的保证范围内。
- 不提供全局统一模式、按域名自动记忆模式、云同步。

## 约束

- minSdk 26，compileSdk 35，Java 17；只使用框架组件与现有 AndroidX WebKit。
- 中文界面文案，沿用现有圆角对话框和主题颜色。
- 仓库没有 `.git` 元数据；当前环境没有连接真机或模拟器，验证以纯 Java/Node
  检查和 `gradle assembleDebug` 编译打包为准，最终滑动效果由用户在手机上确认。
- `configureWebView` 当前不区分服务器（`createWebView()` 无参数），需要把
  模式随服务器配置传入。

## 方案

### 可选方案

1. **自动识别 + 桌面宽度视口，配合 WebView 原生缩放/滚动**（采用为“自动适配”）。
   - 不改 WebView 尺寸，页面自己的固定页头、输入框、内部滚动容器都保持正常；
     和 Chrome“桌面版网站”的思路一致。
   - 代价：识别是启发式的；被页面内部容器裁掉的内容可能识别不到。
2. **只开缩放和滚动条**（采用为“仅缩放与滚动条”）。
   - 零风险、不碰网页；对被页面自己裁掉的内容无效，作为最保守的选项保留。
3. **原生外层双向滚动容器**（采用为“外层双向滚动”）。
   - 把 WebView 按桌面尺寸铺开，外壳负责两个方向的拖动和滚动条；任何页面都能
     拖到全部内容。
   - 代价：`position: fixed` 的页头会随内容滚走；页面高度需要脚本回报并动态
     调整；输入框获得焦点时不会自动滚入视野。
4. 只做其中一种。
   - 用户明确要求三种都能在服务器编辑页切换，另加“默认”，故不采用。

### 数据与配置

- 新增纯 Java 类 `PageScrollMode`（无 Android 依赖，便于 `tools/` 检查）：
  - 常量 `MODE_DEFAULT = 0`、`MODE_AUTO = 1`、`MODE_ZOOM = 2`、`MODE_NATIVE = 3`。
  - 与 `strings.xml` 中 `page_scroll_options` 数组顺序一致的选项键：
    `"default"`、`"auto"`、`"zoom"`、`"native"`。
  - `normalize(String key)`：`null`、空串、未知键一律返回默认；
    `keyOf(int mode)`、`modeAt(int index)`、`indexOf(int mode)` 用于 JSON 与
    Spinner 互转。
- `ServerProfile` 增加 `int pageScrollMode`。
- 持久化 JSON 键为 `pageScrollMode`，存字符串键；读取时缺省或非法值归一化为
  `MODE_DEFAULT`。旧配置不受影响。
- 新建服务器时模式为默认。

### 界面

- 添加/编辑服务器对话框在“地址”说明下方新增一组“网页显示”控件：
  字段标签 + `Spinner`（`pageScrollSpinner`）+ 一行说明文字。
- `page_scroll_options` 文案依次为：`默认（当前行为）`、`自动适配`、
  `仅缩放与滚动条`、`外层双向滚动`。
- 说明文字：`默认保持现有行为；自动适配会识别未适配移动端的页面并按桌面宽度
  展开；仅缩放只开启双指缩放和滚动条；外层双向滚动由外壳把页面完整铺开并
  提供滚动条。`
- 对话框根布局由 `LinearLayout` 改为 `ScrollView` 包一层，避免新增控件后在
  小屏或弹出键盘时按钮被挤出屏幕。
- 编辑服务器时回显已保存的模式；保存时写入新值。

### 模式的应用

- `createWebView()` 改为按 `ServerProfile` 创建（或创建后立即按模式配置）。
- `default`：不调用任何新的 WebView 设置，不注入任何脚本，不包容器。
- `zoom`：`setSupportZoom(true)`、`setBuiltInZoomControls(true)`、
  `setDisplayZoomControls(false)`；WebView `setHorizontalScrollBarEnabled(true)`、
  `setVerticalScrollBarEnabled(true)`、`setScrollbarFadingEnabled(false)`。
- `auto`：在 `zoom` 的基础上，额外关闭 `setLoadWithOverviewMode(false)`、
  保持 `setUseWideViewPort(true)`，使改写后的页面以 1:1 显示首屏（见下方
  “首屏显示”），并通过 `WebViewCompat.addDocumentStartJavaScript` 注册
  `assets/page_scroll_adapt.js`（不支持时退回 `onPageFinished` 时
  `evaluateJavascript`）。
- `native`：不开启 WebView 缩放；创建 `PageScrollHost` 包住 WebView，
  WebView 固定为桌面宽度与内容高度，外壳使用横向 + 纵向滚动容器并常显滚动条。
- `profileWebViews` 的值由 `WebView` 改为持有 `webView` 与 `root`（`root` 是
  WebView 本身或 `PageScrollHost`）的小对象；挂载、隐藏、显示、销毁都作用于
  `root`，`reload`、`goBack`、`saveState`、`evaluateJavascript` 等仍作用于
  `webView`。
- 编辑保存时若模式发生变化：销毁该服务器的 WebView（无论是否开启会话保持、
  是否正在显示）；未变化时不重建。只改名称或地址的既有逻辑不变。
  - 该服务器正在显示：销毁前记录 `webView.getUrl()`，若为非空且不是
    `about:blank` 则重载该地址，否则重载服务器配置地址。重载通过给
    `showProfile` 增加可选初始地址参数完成，不产生两次加载。
  - 该服务器已保留但未显示：只销毁，不立即重建、不在后台加载；下次选中该
    服务器时再按新模式创建。空闲计时等既有状态不变。

### 自动适配的识别规则

- 脚本在 `load` 事件后执行一次（并做一次 1 秒延迟复检，覆盖懒加载内容）。
- 仅当页面带有移动端 viewport 声明（`width=device-width`）时才处理；没有
  viewport 声明的页面在 `useWideViewPort(true)` 下本来就是桌面宽度布局。
- 计算：`innerWidth`、`document.documentElement.scrollWidth`、
  `document.body.scrollWidth`，以及扫描元素 `getBoundingClientRect().right`
  的最大值（覆盖 `overflow: hidden` 裁掉的情况）。
- 若 `max(scrollWidth, maxRight) > innerWidth + 8`，判定为未适配；目标宽度为
  `clamp(ceil(max(scrollWidth, maxRight)), 980, 1600)`。
- 把页面原有的 viewport meta 替换为
  `width=<目标宽度>, initial-scale=1`（只保留一个，并打上标记属性防止重复处理）。
- 改写后如果页面宽度已小于等于屏幕宽度，或页面已是桌面布局，不做任何事。
- 判定逻辑抽成纯函数（如 `decideViewport(info)`）放在脚本文件里；脚本在浏览器
  环境执行，同时在 Node 下可 `require` 以进行单元检查。

### 首屏显示

- 自动适配与“仅缩放与滚动条”模式下，页面首屏按 1:1 显示左上角，立即可左右
  拖动；双指缩小可看整幅页面，双指放大可阅读细节。这由
  `setLoadWithOverviewMode(false)` 加 viewport 里的 `initial-scale=1` 保证，
  不采用“整页缩放到屏幕宽度”的 overview 效果。
- 默认模式保持原有的 `setLoadWithOverviewMode(true)`，行为不变。

### 外层双向滚动的实现

- 新增 `PageScrollHost`：内部由 `HorizontalScrollView` 包 `ScrollView` 包
  `WebView` 组成，两个滚动容器均常显滚动条、不淡出；`root` 为该宿主。
- 桌面宽度固定为 1280 CSS px（换算为 `1280 * density` 像素）；WebView 高度先
  设为容器高度。
- 页面加载后通过 JS 接口回报内容尺寸（`document.documentElement.scrollHeight`
  与 `scrollWidth` 的最大值），宿主在主线程把 WebView 宽设为
  `max(1280, 内容宽)` CSS px、高设为 `max(内容高, 容器高)` CSS px。回报在
  `load` 后立即执行，并用 `ResizeObserver`（不可用时退化为 1 秒轮询）在内容
  变化时更新。
- WebView 自身尺寸等于内容尺寸，内部不再有可滚动范围，所有拖动由外层滚动容器
  处理；WebView 内原有的内部滚动容器仍可自己滚动。
- 页面高度变化、键盘弹出导致容器变矮时，只调整容器，不重载页面。
- 该模式不开启 WebView 双指缩放，避免与外层滚动争夺手势。

### 测试与验证

- `tools/PageScrollModeCheck.java`：检查默认值、未知值归一化、键与下标往返、
  四个选项顺序。
- `tools/page_scroll_adapt_check.js`（Node 运行）：覆盖适配页面不处理、宽桌面
  内容改写为 980/内容宽度、被 `overflow: hidden` 裁掉时用元素右边界、超过上限
  截断为 1600、无 viewport 声明不处理、已标记不重复处理。
- 编译并打包：`gradle assembleDebug`，确认 APK 生成。
- 真机手工验证清单（由用户执行）：四种模式切换、宽页面左右/上下拖动、滚动条
  可见、输入框可点、切回默认模式行为不变。

## 已知限制

- 自动适配只处理横向超出；纵向被页面用固定高度裁掉的内容需要选“外层双向滚动”。
- 外层双向滚动下 `position: fixed` 元素会随页面滚走；输入框不会自动滚入视野。
- 切换模式会重载该页面，未保存的页面内状态会丢失。
- 动态页面（加载后继续渲染）的高度依赖脚本回报；回报失败时高度停在初始值。
