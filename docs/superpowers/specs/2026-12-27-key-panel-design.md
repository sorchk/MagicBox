# 侧边功能键面板设计（2026-12-27）

## 意图

MagicBox 常被用来打开网页终端（例如 Netcatty）和需要精确按键的网页，但手机软键盘
没有 Esc、方向键、Del、Insert、Ctrl、Alt、Shift、Cmd 等键，也没有方便的
`/ : . | !` 等符号。
用户希望从屏幕右侧滑出一个浮动面板，直接发送这些按键；Ctrl、Alt、Shift 和 Cmd
都是“一次性”的，只作用于紧接着的下一个键（面板键或软键盘输入），不需要一直按住。

## 目标

- 在网页区域右侧边缘提供一个窄把手，可轻点或向左拖出功能键面板；面板滑出/滑入，
  不重载网页、不改变页面布局，也不主动收起软键盘或抢走输入框焦点。
- 面板展开且系统把 Back 交给 Activity 时，先收起面板，不触发网页后退；面板收起后
  Back 仍按现有逻辑处理。软键盘正在显示时，Android 可能先用 Back 隐藏键盘，
  此时面板保留（见“已知限制”）。
- 面板与顶栏互不遮挡：把手和面板只覆盖网页区域，不覆盖服务器选择栏。
- 面板键：
  - 一次性修饰键：`Ctrl`、`Alt`、`Shift`、`Cmd`。轻点切换开关状态，高亮显示；
    四者可按任意组合同时点亮。下一个被面板或软键盘发送的键同时带上已点亮的修饰，
    发送后四者都自动熄灭。再次轻点已点亮的修饰键可取消；关闭面板、切换页面、锁屏、
    打开对话框、页面开始导航、应用退到后台时清除已点亮状态。
  - 编辑/导航键：`Esc`、`Tab`、`Del`（向前删除，不是退格）、`Insert`、
    `←`、`↑`、`↓`、`→`、`Home`、`End`、`PgUp`、`PgDn`。
  - 符号键：`/`、`:`、`.`、`|`、`!`、`,`、`;`、`"`、`'`、`` ` ``、`~`、
    `@`、`#`、`$`、`%`、`^`、`&`、`*`、`(`、`)`、`[`、`]`、`{`、`}`、
    `<`、`>`、`-`、`_`、`=`、`+`、`?`、`\`。
  - `Fn` 开关：默认隐藏，展开后显示 `F1`–`F12`；`Fn` 本身不是发送键，不消耗修饰键。
- 发送的是 WebView 能识别的真实按键事件（带 Ctrl/Alt/Shift/Cmd 状态），因此网页终端
  按自己的键盘规则收到 Ctrl+C、Alt+B、Ctrl+Shift+C、Cmd+字母、方向键序列等，
  不依赖页面脚本或终端实现。
- 仅在有活动网页时显示把手；锁屏覆盖层、对话框显示期间隐藏面板并清除修饰状态。
  跟随系统深色/浅色主题和现有配色。
- 不新增依赖、权限、服务器配置字段；不改变会话保持、自动填充、换肤、锁屏和
  现有页面加载行为。

## 非目标

- 不做完整虚拟键盘：不添加字母、数字、Enter、Backspace、空格等软键盘已有键，
  也不做按键自定义、按服务器配置、最近使用等扩展功能。
- 不提供修饰键锁定或长按保持（例如 Caps Lock）；`Ctrl`/`Alt`/`Shift`/`Cmd`
  都是单次生效。
- 不拦截物理键盘的一次性修饰。外接键盘上的 Ctrl/Alt/Shift/Cmd 本来就能直接按住使用。
- 不主动聚焦网页输入框、不自动弹出软键盘。网页没有获得输入焦点时，面板键按
  浏览器默认行为处理（例如滚动页面），需要用户先点一下终端输入区。
- 不实现长按连发、组合键宏、文本片段粘贴，也不自动切换到网页的某个输入框。
- 不支持不认识键盘事件的网页（例如只监听触摸的游戏），也不保证所有网页终端的
  Alt/Cmd（Meta）行为；能否收到取决于网页自身的键盘处理。

## 约束

- minSdk 26，compileSdk 35，Java 17；只使用 Android 框架组件，不引入新依赖。
- 所有页面共用 `MainActivity` 内部的 `AutofillWebView`（当前没有覆盖
  `onCreateInputConnection`），它是拦截软键盘输入的唯一切入点。
- 页面视图保存在 `profileWebViews` 中。换肤时 `applyThemeInPlace()` 会
  `setContentView()` 重建布局、重新绑定视图并重新挂载已有 WebView；旋转、
  键盘显隐不重建 Activity（`configChanges` 已包含相关项）。面板必须适应这个
  生命周期：换肤重建后重新创建，页面对象与键盘焦点链路不因面板而改变。
- `webViewContainer` 内会按需 `addView(page.root)`；`reattachWebViews()` 还会
  `bringToFront()`。面板不能直接放进 `webViewContainer`，否则会被页面盖住。
- 现有 UI 对话框全部经 `createStyledDialog()` 创建，且 `setOnDialogDismissed()`
  会覆盖 dismiss 监听；面板的显示/隐藏必须集中处理这些对话框，以及锁屏、
  页面切换、JS 对话框、文件选择器、权限弹窗和前后台路径。新增对话框不得绕过
  这个统一入口。
- 手机软键盘在 Android 上通过 `InputConnection` 提交文本/按键。不能在修饰键
  点亮时直接把提交文本放给网页，否则会插入普通字符；也不能吞掉非单字符输入。
- 软键盘弹出时 `adjustResize` 会缩小网页区域，面板只能在剩余高度内显示。
- 当前环境没有连接真机；逻辑检查与编译能自动完成，真实 IME 和 xterm 按键行为
  需要用户在手机上确认。

## 方案

### 可选方案

1. **向页面注入 JavaScript，监听输入并合成 `KeyboardEvent`**：改动小，但合成事件
   不可信，部分网页会忽略；输入法组词、光标和焦点仍要另做处理，且违背“不注入
   页面脚本”的目标。不采用。
2. **WebView 原生分发 `KeyEvent`，并包装 `InputConnection` 接住软键盘输入**：
   事件是可信的原生按键，沿用页面现有的 keydown 处理和焦点；只需在修饰键点亮时
   接管软键盘输入。采用。
3. **自建完整虚拟键盘并替换系统 IME**：能力最强，但工程量和权限要求都远超需求，
   也会与用户常用输入法冲突。不采用。

### 界面与交互

- 在 `activity_main.xml` 中，把现有的 `webViewContainer` 包进一个
  `webArea` 的 `FrameLayout`（原容器仍接收页面），再把 `KeyPanelOverlay`
  作为 `webArea` 中位于它之上的同级视图，宽高填满网页区域。这样顶栏、
  锁屏覆盖层和页面切换的 z 序都不受影响。
- 把手贴在网页区域右侧边缘、垂直居中：可点击区域约 28dp 宽、56dp 高，
  实际可见部分是一条 4dp 宽的圆角短条，颜色取主题强调色并带轻微透明。
  Android 10（API 29）及以上把把手区域加入系统手势排除区域，减少从右边缘
  拖动时被系统返回手势抢走的情况。
- 轻点把手切换展开/收起；从把手向左拖动时面板跟随手指，松手按拖出距离和速度
  吸附到展开或收起；展开动画约 200ms。面板展开后把手隐藏，避免与面板重叠。
- 面板是贴右侧的浮动卡片：宽 `min(300dp, webArea 宽度 - 16dp)`，上下各留 8dp，
  右侧留 8dp，圆角约 18dp，带阴影；内部为竖向 `ScrollView`，内容超出时滚动。
  旋转或窗口尺寸变化时重新计算宽度；软键盘弹出时高度随网页区域缩小。
- `KeyPanelOverlay` 根布局只负责放置把手卡片与面板，自身不设点击背景、不消费
  空白区域的触摸；只有把手、面板和键帽范围内的事件被接管，其余事件透传到下方
  的 `webViewContainer`，保证页面仍可点击、滚动。
- 面板头部：标题“功能键”、提示文字“Ctrl / Alt / Shift / Cmd 只对下一个键生效”、
  关闭按钮
  `×`。关闭方式为轻点 `×` 或在面板上向右滑过阈值的水平手势；页面其余区域
  保持可点，轻点页面不会收起面板——这样用户可以在面板打开时点终端输入区，
  不丢输入框焦点。
- 按键区使用统一的可点击圆角键帽，最小高度 44dp；普通键 4 列，符号键和 F 键
  6 列；`Fn` 是独占整行宽度的开关。按键顺序见下方目录。`Ctrl`、`Alt`、`Shift`、
  `Cmd` 选中时使用强调色背景/边框/文字并设置 `selected`；再次轻点取消。
- 所有面板视图（把手、面板、键帽）都不可获取焦点，且面板容器设置
  `FOCUS_BLOCK_DESCENDANTS`，点键不会把输入焦点从 WebView 拿走，也不会
  触发软键盘收起。点击只触发按键发送，不调用 `requestFocus()` 或
  `hideKeyboard()`。
- 颜色沿用主题里的 `mbColorSurface*`、`mbColorAccent*`、`mbColorText*`、
  `mbColorRipple` 等属性；增加对应的圆角背景选择器。把手、关闭按钮和键帽提供
  中文 `contentDescription`，选中状态通过 `selected` 暴露给无障碍服务。
- 默认收起；`Fn` 展开状态只在当前面板实例内保留，关闭/重建后回到收起。

### 按键目录

把按键表做成不依赖 Android 的纯 Java 目录，界面构建、测试和“哪些键存在”的
约定都以它为准。每项包含稳定 id、显示文本和类型（修饰键、功能键、符号、
`Fn` 开关）。目录顺序：

- 主键区（普通键 4 列，`Fn` 独占整行）：
  - `Ctrl` `Alt` `Shift` `Cmd`
  - `Esc` `Tab` `Home` `End`
  - `←` `↑` `↓` `→`
  - `Del` `Insert` `PgUp` `PgDn`
  - `Fn`（整行开关）
- 符号区（6 列）：
  - `/` `:` `.` `|` `!` `,`
  - `;` `"` `'` `` ` `` `~` `@`
  - `#` `$` `%` `^` `&` `*`
  - `(` `)` `[` `]` `{` `}`
  - `<` `>` `-` `_` `=` `+`
  - `?` `\`
- 展开的功能键区（6 列、默认隐藏）：`F1`–`F6`、`F7`–`F12`。

`Del` 对应 Android 的向前删除（`KEYCODE_FORWARD_DEL`），不是退格；
`Insert` 对应 `KEYCODE_INSERT`。`Shift` 是一次性修饰键，不改变下方符号目录；
`Cmd` 也按修饰键处理，发送 Android 的 Meta 状态（`META_META_ON`），没有单独的
Command 键码。

### 一次性修饰状态

- 用一个独立的小状态对象保存 `Ctrl`、`Alt`、`Shift`、`Cmd` 四个标志；
  四者可按任意组合同时为真。
  `toggle` 翻转单个标志，`consume` 返回当前组合并立即清零，`clear` 只清零。
- 输入法正在页面上显示组词时，轻点修饰键不会点亮；需要先结束这次组词。不弹
  提示、不打断组词。本功能自己暂存、尚未交给网页的组词不算在内。
- 轻点修饰键只切换状态，不发送按键、不消耗另一个已点亮的修饰键。
- 轻点普通面板键时先按“组词暂存与释放”处理当前输入连接；没有组词时才读取并
  立即清空修饰状态，再用该组合发送这次按键。
- 软键盘输入被判定为“下一个键”时同样读取并清空；判定规则见下一节。
- 面板上 Ctrl/Alt/Shift/Cmd 的高亮实时反映状态；因多字符提交、取消、找不到
  映射或硬中断而放弃这次修饰时，高亮对应熄灭，不额外弹提示。用户可通过高亮
  判断是否还亮着。
- `Fn` 开关、展开动画、滚动、面板打开和修改修饰状态本身都不算发送键。
- 软键盘输入、导航、关面板、换页、锁屏、对话框显示、应用退到后台时按上述规则
  清空；仍有暂存组词时的释放方式见“软键盘拦截”和“组词暂存与释放”。

### 发送面板按键

- 面板键由控制器直接向当前活动 WebView 调用 `dispatchKeyEvent()`，发送一对
  `ACTION_DOWN`/`ACTION_UP`，不带长按重复标志。应用不能伪造“输入法来源”或
  主动发送文本到页面时，这条原生按键路径不会触发输入框插入，而是让页面按
  keydown 处理。
- 固定键使用 Android 键码：`Esc`、`Tab`、方向键、`Del`、`Insert`、`Home`、
  `End`、`PgUp`、`PgDn`、`F1`–`F12` 各自对应同名键码。
- 符号键没有独立的 Android 键码。用 `KeyCharacterMap` 的虚拟键盘映射把目标字符
  转成带 Shift 的完整按键序列，再按位或已点亮的 Ctrl/Alt/Shift/Cmd；没有映射时
  退回显式的 ASCII 键码表（字母/数字/常用符号的物理键 + Shift）。两条路径都只在
  映射成功时发送；映射失败时清空修饰状态、不发送，避免输入乱码。
- 已点亮的修饰用按位或并入 `metaState`，不翻转事件或字符映射中已经需要的
  Shift。例如字符映射为了得到 `!` 已带 Shift，此时再点亮一次性的 Shift 仍发送
  `!`；普通字母 `a` 则会变成大写。`Ctrl`/`Alt`/`Cmd` 同样按位或；`Cmd` 对应
  `META_META_ON`。软键盘单字符映射复用这套规则。
- 固定键和符号键都经过同一个“附加修饰 + 发送 down/up”入口，避免两条路径行为
  不一致。目标 WebView 是当前活动页且面板可用时才发送；否则忽略并清空状态。
- 发普通面板键前先应用“组词暂存与释放”中的组词优先规则；只有没有暂存或可见
  组词时，才把已点亮的修饰附加到这次按键。
- 不调用 `evaluateJavascript()`，不向页面注入任何符号映射代码。模态/锁屏期间
  WebView 仍可能存在，但控制器不发送。

### 软键盘拦截

- `AutofillWebView` 覆盖 `onCreateInputConnection(EditorInfo outAttrs)`；先让父类
  创建，父类返回非 null 时再包一层 `KeyPanelInputConnection`。包装层由外层
  Activity 动态取当前控制器，换肤重建后仍使用新控制器。
- 每个包装层只记录本连接的“已交给网页、正在显示的组词”
  （visibleComposition）和“本功能暂存、尚未交给网页的组词”
  （heldComposition，连同光标位置）。没有修饰键点亮时，除同步
  visibleComposition 外，所有调用原样转发，不改变普通输入、中文组词、剪贴板
  和自动填充。
- 点亮修饰键前，控制器查看当前活动 WebView 的输入连接：如果已有
  visibleComposition，本次点亮不生效，避免把修饰加到已经显示在页面上的组词。
  之后若发现可见组词而修饰仍亮着，清空修饰并原样转发。
- 修饰键点亮时：
  - `setComposingText` 的非空文本先存为 heldComposition，不交给网页，也不消费
    修饰；后续 `setComposingText` 覆盖暂存内容。空文本表示输入法取消组词：
    丢掉暂存，修饰继续亮着。
  - `commitText`（以及 `finishComposingText` 时仍有暂存）是组词的最终结果。
    结果正好是一个可打印 ASCII 字符（0x20–0x7E）时，消费修饰，把它转成带修饰
    的原生按键发送，并吞掉原文本；否则清空修饰，把结果完整交给网页，不拆分、
    不改写。单字符使用与符号键相同的字符到按键映射（含所需的 Shift，修饰按位或，
    不取消已有 Shift）；映射失败时清空修饰并原样放行。空的 `commitText` 不消费
    修饰。没有暂存时的 `finishComposingText` 原样转发，不消费修饰。
  - 有暂存组词时，`sendKeyEvent`、`deleteSurroundingText`、
    `deleteSurroundingTextInCodePoints`、`performEditorAction`、
    `commitCompletion`、`commitCorrection`、`replaceText`、
    `setComposingRegion` 以及其它会改动文本或触发编辑动作的调用，视为组词先到
    的动作：先把暂存组词用 `setComposingText` 交还给网页，清空修饰，再原样执行
    该调用。发送普通面板键也按同样顺序处理。
  - 没有暂存组词时，`sendKeyEvent` 若携带可识别的单个键（可用的 keyCode，或能
    由单个 ASCII 字符映射），就在原事件上加修饰并转发完整 down/up 序列，消费
    修饰；不能识别时清空修饰并原样转发。不额外合成重复的 down/up。
  - 没有暂存组词时，`deleteSurroundingText` /
    `deleteSurroundingTextInCodePoints` 仅在恰好“光标前 1 个字符”或“光标后
    1 个字符”时才当作下一个键，分别转成带修饰的退格（`KEYCODE_DEL`）或向前
    删除（`KEYCODE_FORWARD_DEL`）并消费。批量删除、选区替换等不算，清空修饰
    后原样转发。
  - `performEditorAction` 不映射成 Enter/Tab：清空修饰后原样转发，保持
    Go/Done/Next 等表单语义。`commitCompletion`、`commitCorrection`、
    `replaceText`、`setComposingRegion` 也不当作单字符按键：清空修饰后原样
    转发。
  - 读取文本、读取选区、`setSelection`、请求光标更新等查询或光标操作原样
    转发，不改暂存状态。其余未列出的、会改变文本或触发编辑动作的调用，先清空
    修饰再原样转发，避免留下悬挂状态。
- 只拦截软键盘；物理键盘事件走 View 的按键分发，不经过包装层，因此不会被
  一次性修饰影响。
- 修饰键点亮时若一次提交无法映射为单个键，优先保证原始输入不丢失并清空修饰；
  额外的一次性按键机会被放弃，而不是留下悬挂状态。

### 组词暂存与释放

- 取消最后一个亮着的修饰键、关闭面板（×、右滑、系统 Back）：把暂存组词用原
  连接的 `setComposingText(文本, 光标)` 交还给网页/输入法，再清空修饰。这里
  不调用自己的 `commitText`，让输入法继续拥有这次组词，之后提交时不会重复插入。
- 这类释放发生时如果按的是普通面板键：先交还组词、清空修饰，再发送该面板键，
  且**该面板键不带修饰**。理由是组词先于面板键到达，并且它是在修饰点亮期间产生
  的输入。`×`、Back、修饰键切换不发送普通键，不适用这一条。
- 页面上已经有 visibleComposition 而修饰仍亮着时（正常路径下点亮时已被拒绝），
  普通面板键同样不带修饰：清空修饰后原样发送，不主动改动这个组词。
- 硬中断（切换页面/服务器、`onPageStarted` 导航、应用对话框、JS 对话框、文件
  选择器或权限弹窗等系统模态、锁屏、应用退到后台、换肤重建、活动输入连接关闭）：
  直接丢弃 heldComposition，不主动把未提交组词写入网页，并清空修饰。输入法之后
  若仍向尚存的连接提交这次组词，就按普通文本转发，不丢用户已输入的内容。

### 与主界面的集成

- 新建 `KeyPanelController` 持有状态、面板回调、当前活动 WebView 的获取方式和
  发送逻辑；`KeyPanelOverlay` 只负责视图、手势、动画和回调，不直接操作 WebView。
  `InputConnectionWrapper` 通过控制器查询并消费修饰状态、调用统一的发送入口。
- 组词状态由每个连接的包装层持有，修饰状态由控制器持有。`AutofillWebView`
  保存自己当前的包装连接，控制器通过当前活动 WebView 取到它：关面板、最后一个
  修饰被取消、系统 Back 时据此交还暂存组词，点亮修饰前据此检查可见组词。
  连接关闭、所在 WebView 不再是活动页、换肤重建时按硬中断丢弃该连接的暂存并
  清空修饰；包装层不缓存控制器对象，始终通过外层 Activity 取当前控制器。
- `MainActivity` 在 `bindShellViews()` 中创建控制器并绑定新的 overlay；
  `showProfile()`、页面释放/切换、`applyThemeInPlace()` 之后、对话框显示/消失、
  `lockApp()`/`unlockApp()` 时调用统一的“刷新面板可用性”方法。
- 系统 Back 沿用现有 `onBackPressed()` → `handleBackPressed()` 入口。面板展开时
  先收起面板、交还暂存组词并清空修饰，然后返回；不触发网页后退、不 `finish()`。
  只有把手可见时仍按原有逻辑处理网页后退或退出。目标 SDK 34 且 Manifest 已设置
  `enableOnBackInvokedCallback="false"`，无需新回调路径。注意软键盘可见时 IME
  可能先消费 Back；此路径只在 Back 实际到达 Activity 时生效。
- 应用前后台：`onPause()` 先收起面板、清空修饰并丢弃暂存组词，再执行现有逻辑；
  `onResume()` 只刷新面板可用性，不自动展开。不监听 `onWindowFocusChanged`，
  通知栏、音量条等临时覆盖不视为退到后台，不清状态。
- 应用对话框：`createStyledDialog()` 显示的对话框在 show 时清空/收起并刷新，在
  dismiss 回调中恢复把手并保持收起。所有 UI 对话框继续走该入口。
- JS 对话框：`WebChromeClient` 覆盖 `onJsAlert`/`onJsConfirm`/`onJsPrompt`，用应用自己的
  对话框显示，显示前清空/收起，关闭后刷新；确认/取消结果回填给 `JsResult`。
  标题显示来源主机（`网页消息 · host`）；取不到主机时使用通用标题。
- 文件选择器和权限弹窗：`onShowFileChooser` 发起前、`requestPermissions` 发起前
  清空/收起；`onActivityResult` 回调 `filePathCallback` 后、以及新增的
  `onRequestPermissionsResult` 中刷新。其它系统模态按同一对“发起前 / 返回后”
  接入。
- 锁屏：`lockApp()` 收起面板、清空并隐藏把手（`appLockOverlay` 同时可见）；
  `unlockApp()` 只恢复把手，不自动展开。锁屏相关的密码/图案/指纹对话框也走
  清空与刷新。
- 面板仅在存在活动页面、未锁屏、没有活动对话框时可用；不可用时收起、清空状态、
  丢弃暂存组词并隐藏把手。页面切换和对话框打开时先收起再切换；关闭对话框后把手恢复，
  但面板保持收起。
- 页面开始导航（现有 `onPageStarted` 路径）时清空修饰、丢弃暂存组词，但不强制
  收起面板；
 页面 object 和 WebView 保持原样，面板不参与加载。
- 换肤重建前先把旧控制器标记为 detached，停止响应输入连接和对话框回调；旧
  overlay 随旧布局一起销毁，重建后新控制器/面板默认收起，修饰和组词状态清零；
  已有 WebView 的输入连接继续通过外层 Activity 取得新控制器。旋转或键盘显隐
  不重建面板，只按尺寸变化调整。
- 不改 `ServerProfile` 或保存格式，不增加设置项，不改变启动时已保存页面恢复
  和空闲监听的既有顺序。

### 新增/修改文件

- 新增纯 Java（可用 `javac` 直接检查）：
  - `app/src/main/java/com/magicbox/webview/KeyPanelState.java`：修饰状态。
  - `app/src/main/java/com/magicbox/webview/KeyPanelCatalog.java`：按键目录。
  - `app/src/main/java/com/magicbox/webview/KeyPanelInput.java`：单字符/不可映射
    输入的判定规则（纯逻辑）。
- 新增 Android 层：
  - `app/src/main/java/com/magicbox/webview/KeyPanelOverlay.java`：把手、面板、
    按键构建、手势和动画。
  - `app/src/main/java/com/magicbox/webview/KeyPanelController.java`：状态、
    发送、生命周期与可用性协调。
  - `app/src/main/java/com/magicbox/webview/KeyPanelInputConnection.java`：
    软键盘 InputConnection 包装层。
- 修改：
  - `MainActivity.java`：布局装配、控制器生命周期、统一可用性刷新、
    `AutofillWebView.onCreateInputConnection`、对话框/锁屏/页面回调。
  - `activity_main.xml`：增加 `webArea` 和 `KeyPanelOverlay`。
  - `strings.xml`：面板标题、提示、无障碍文案。
  - `res/drawable`：面板、把手、键帽/选中态背景；必要时复用现有形状。

### 测试与验证

- `tools/KeyPanelStateCheck.java`：初始为空、Ctrl/Alt/Shift/Cmd 各自切换与取消、
  任意组合同时点亮、`consume` 返回并清零、`clear`、重复切换。
- `tools/KeyPanelCatalogCheck.java`：要求的全部键和符号存在且无重复 id；
  `Del` 是向前删除；`F1`–`F12` 位于隐藏组；`Shift`/`Cmd` 是修饰键；
  `Fn` 不作为普通键。
- `tools/KeyPanelInputCheck.java`：单 ASCII 字符可映射并消费；空格可映射；
  空串不消费；中文、emoji、多字符、换行文本清空修改并原样放行；边界字符。
- `tools/KeyPanelInputCheck.java` 还覆盖删除动作判定：恰好单字符向前/向后删除
  才映射，批量删除和同时前后都有内容时不映射；`performEditorAction` 与查询类
  调用不消费修饰。
- 运行现有 `tools/` 检查并新增检查；`gradle assembleDebug` 生成 APK。
- 真机手工验证（用户执行）：
  - 把手位置、轻点开关、左拖展开、右滑/关闭按钮收起、动画、横向旋转和键盘
    弹起后的宽度/高度、系统手势不与把手冲突。
  - 点键后面板保持打开、软键盘不收起、终端继续有焦点；不点终端输入区时键的
    浏览器默认行为；页面滚动/缩放下仍可用。
  - 每个主键、每个符号、F1–F12 在网页终端和普通输入框中的结果；`Del` 与
    `Insert` 行为；Ctrl+C、Alt+B、Ctrl+Alt、Ctrl+Shift、Cmd+C、Cmd+字母、
    Ctrl+Alt+Shift+Cmd 组合。
  - Shift+普通字母发送大写；Shift+已经需要 Shift 的面板符号（如 `!`）仍发送该
    符号而不是翻转成基础字符；Shift+方向键/F 键带 Shift 修饰。
  - Ctrl/Alt/Shift/Cmd 单次生效、重复轻点取消、任意组合同时生效、发送后面板
    高亮清除；用系统输入法/Gboard 在点亮各修饰后输入单个字母、组词、中文、退格、
    回车；关闭面板/换页/锁屏/打开对话框后状态清零；组词期间点亮修饰被拒、
    组词在中途取消/提交/按普通面板键时的文本不丢不重。
  - 键盘隐藏时，面板展开按系统 Back 只收面板；键盘可见时确认平台是先用 Back
    隐藏键盘还是让 Activity 收到 Back，并记录实际行为。只显示把手时仍能网页
    后退/退出。切到后台、
    打开 JS 弹窗、文件选择器、权限弹窗时把手隐藏，返回后恢复且面板保持收起。
  - 通知栏等临时覆盖不清状态；面板展开时仍可点露出的页面输入区并保持面板打开。
  - 锁屏、主题切换、对话开关、服务器切换、页面导航、自动填充不影响已有功能。

## 已知限制

- 需要用户先让网页中的输入区获得键盘焦点。面板不主动聚焦或打开软键盘；
  没有可编辑焦点时，Esc、Tab、方向键等可能被浏览器用于页面导航/滚动。
- 一次性修饰只对“一次单 ASCII 字符或离散实体键”生效。中文/emoji/多字符词
  提交或整词组词时不会拆开应用修饰，而是清空状态并正常输入。
- 部分输入法会在本地组词很久才提交；此时 Ctrl/Alt/Shift/Cmd 要等到提交时才生效，
  中间不显示暂存文本。这是为了不把普通字符误送进终端。
- Ctrl/Alt/Shift/Cmd 都是单次修饰，不提供按住、锁定或 Caps Lock 语义；需要连续
  多键修饰时，请在每键前重新点亮，或在外接键盘上直接使用真实修饰键。
- 不拦截物理键盘的一次性修饰；外接键盘请直接使用真实 Ctrl/Alt/Shift/Cmd。
- `Cmd` 以 Android 的 Meta 状态发送，没有独立的 Command 键码。网页是否把它当作
  macOS 的 Command、Meta，还是忽略，取决于 WebView 版本和网页/终端实现；
  一些终端可能把 Meta 解释为 Alt/ESC 前缀。
- 输入法是否把某个键上报为单字符、按键事件还是删除动作由键盘应用决定；
  不能映射的动作会放弃这次修饰，但原始输入仍会保留。
- 面板是应用的浮层，无法覆盖系统对话框、浏览器全屏视频控件或系统输入法窗口。
- 面板状态不持久化，换肤重建、进程重建后默认收起。
- 自动化检查只覆盖纯 Java 规则；`InputConnection` 包装层、输入法兼容和
  Android 生命周期交互依赖真机手工验证。
- 软键盘显示时，Android 可能先把系统 Back 交给输入法用于隐藏键盘，Activity
  收不到这次 Back；面板不会因此自动收起，用户可再用 ×、右滑或第二次 Back
  收起。不同输入法和系统版本的行为可能不同。
