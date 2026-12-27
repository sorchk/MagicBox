# MagicBox 侧边功能键面板改版设计（2026-12-27）

本设计改版现有的侧边功能键面板。旧设计
`docs/superpowers/specs/2026-12-27-key-panel-design.md` 中，按键注入、软键盘
`InputConnection` 拦截、一次性修饰键、组词暂存与释放、焦点保持、以及锁屏/对话框/换肤
等生命周期规则继续有效；本设计取代旧设计里的面板布局、按键目录、`Fn` 开关和
“不新增依赖、不提供 Enter/Backspace/空格或按键自定义”的限制。

## 意图

旧面板只有一组按键，`F1`–`F12` 收在 `Fn` 后面，面板头部和关闭按钮也占空间；手机软键盘
仍然缺少 PC 上常用的 Enter、Backspace、空格和 Context Menu 键。用户希望：

- 把按键固定分成功能、符号、`F1`–`F12` 三组，用上下滑动切换；每组可以单独设置每行键数和
  最多显示行数，放不下的键左右滑动翻页。
- 面板更紧凑：不要标题、说明文字和关闭按钮；面板左侧边缘加一条略粗的强调色拖动条，
  按住向右拖动即可关闭。
- 在设置里增加键盘设置，支持面板底色透明度、每组列数/行数和组内拖拽排序。
- 补上 Enter、Backspace、空格和 Context Menu（CM）键；`Fn` 不再需要。
- 保留现有的按键注入和输入法协作行为，不改变网页焦点、软键盘、会话保持和页面生命周期。

## 目标

- 面板固定为三组，顺序为功能、符号、`F1`–`F12`。默认显示功能组第一页；上下滑动切换
  分组，左右滑动在当前分组内翻页。组/页切换不循环。
- 每页显示 `每行键数 × 每页实际行数` 个键；默认每组每行 10 键、最多 1 行，即默认每页
  10 个键。最后一页保留空槽位，不在翻页时改变面板高度。
- 面板不再显示标题“功能键”、说明文字、`Fn` 开关或 `×` 关闭按钮。关闭方式为：
  拖动面板左侧边缘向右关闭，或在系统把 Back 交给 Activity 时先关闭面板。
- 保留右侧边缘的打开把手。面板从右侧滑入，贴网页区域右侧和底部；软键盘弹出、
  `adjustResize` 缩小网页区域时，面板位于剩余网页区域的底部（软键盘上方）。
- 面板背景可设透明度，键帽和左侧拖动条不跟随变透明。
- 设置入口放在现有设置面板里，打开独立的键盘设置弹窗；每组分别设置列数和行数，
  面板底色透明度为全局设置。拖拽排序只改变同一组内按键的顺序，不允许跨组拖拽。
- 按键目录增加 Enter、Backspace、空格和 CM；`F1`–`F12` 单独成组，`Fn` 删除。
- Context Menu 通过原生 `KeyEvent.KEYCODE_MENU` 发送。它是给网页/远程桌面客户端的
  PC Menu 键，不等于 Android 原生文本长按菜单。
- 除 `androidx.viewpager2:viewpager2:1.1.0` 外不新增依赖、权限或服务器配置字段。

## 非目标

- 不提供添加、隐藏、删除按键，不改变按键所属分组，不支持跨组拖拽排序。
- 不增加 Caps Lock、Print Screen、Scroll Lock、Pause、Num Lock 键，也不恢复 `Fn` 键。
- 不做面板内的拖拽排序；排序只在键盘设置里完成，避免和翻页、上下切组手势冲突。
- 不实现复制/粘贴菜单，不尝试用一次点击模拟 Android 文本长按菜单。
- 不做按服务器保存的键盘配置；键盘设置对整个应用生效。
- 不改变软键盘输入拦截、自动填充、会话保持、锁屏、换肤和页面加载逻辑。

## 约束

- minSdk 26、compileSdk 35、targetSdk 34、Java 17。应用已依赖 RecyclerView 1.4.0；
  本次新增 ViewPager2 1.1.0。当前 Gradle 缓存中没有 ViewPager2，首次构建需要联网。
- 面板仍只存在于网页区域 `webArea` 的覆盖层中，不能放进接收页面视图的
  `webViewContainer`，否则会被页面盖住。
- 现有面板键通过 `KeyPanelController` 向活动 WebView 发送原生 `KeyEvent`；软键盘输入
  通过 `KeyPanelInputConnection` 按旧规则协作。新布局不得改变这条链路。
- 所有面板视图都不可获取焦点，点击、滑动和翻页都不能拿走 WebView 的输入焦点，也不能
  主动收起软键盘。修饰键一次性的规则不变。
- 新弹窗统一通过 `MainActivity.createStyledDialog()` 创建，弹窗显示期间面板不可用；
  键盘设置、排序弹窗都必须走这个入口，不能绕过 `activeDialogs` / 面板可用性刷新。
- 当前环境没有连接真机。ViewPager2 嵌套滑动、软键盘上方的面板位置、不同机型的手势
  冲突和排序拖拽都需要在真机上人工确认。

## 方案

### 可选方案

1. **继续扩展现有的自定义 `KeyPanelOverlay`**：不增加依赖，但分页、纵向切组、网格
   回收和拖拽排序都要自己维护触摸与状态，后续改动也容易和已有滑块手势交叉。未采用。
2. **ViewPager2 + RecyclerView**：用 ViewPager2 负责纵向分组和横向翻页，用 RecyclerView
   承载每页网格与设置里的排序列表；手势、回收和 `ItemTouchHelper` 都使用成熟实现。
   代价是新增一个 AndroidX 依赖，且需要真机验证嵌套滑动。用户选择此方案。

### 面板结构与交互

- `KeyPanelOverlay` 仍作为 `webArea` 的覆盖视图，根布局不设不透明背景、不消费空白区域
  的触摸。关闭状态下只在网页区域右侧边缘显示打开把手：位置、轻点和拖动逻辑、系统手势
  排除区域沿用旧实现；面板打开后把手隐藏。
- 面板视为贴着网页区域右下角的浮动卡片：
  - 左右各留 8dp，宽度为网页区域宽度减去两侧边距；底部留 8dp，高度随当前分组计算。
  - 面板从右侧滑入/滑出，不使用不透明遮罩。旋转或网页区域尺寸变化时重新计算尺寸；
    软键盘弹出时 `webArea` 缩小，面板仍在网页区域底部。
  - 整个面板不再有标题栏、关闭按钮、`Fn` 行或任何说明文字。
  - 面板左侧是一条从顶部到底部的强调色竖向拖动条，可见宽度约 10dp，触摸区域约
    20dp；它属于面板，不覆盖键帽。按住它向右拖动时面板跟随手指，松手后按拖动距离/
    速度吸附；达到阈值关闭，未达到则回弹。只在这个拖动条上才触发“右滑关闭”，
    在键帽区域右滑是翻页，不会关闭面板。
  - API 29 及以上的系统手势排除区域同时覆盖打开把手和左侧关闭拖动条，减少系统边缘
    返回手势抢占拖动的情况。
- 面板主体是纵向 `ViewPager2`，固定 3 个分组页；每组内部是横向 `ViewPager2`，页内是
  `RecyclerView` 网格。水平滑动只翻当前组的页，垂直滑动只切换分组。
- 面板每次从关闭状态打开时，回到功能组第 0 页；三组各自的当前页也重置为第 0 页。
  同一次打开期间，切换分组会保留每个分组上次停留的页，再切回时回到该页；该页索引
  由覆盖层显式保存，不依赖外层 ViewPager2 的页面回收。关闭/隐藏后再次打开仍从
  功能组第 0 页开始。翻页、切组都不算“发送下一个键”：已点亮的一次性修饰键保持不变；
  只有发送键、关闭面板和其他生命周期中断才按旧规则清除。
- 组内页数大于 1 时，在面板底部显示居中的小页点（无文字、不可点击，当前页用强调色）；
  只有一页时不显示。分组本身不显示文字标签或组指示。
- 面板的打开/关闭回调、返回键处理、修饰键高亮和可用的 WebView 判断继续复用
  `KeyPanelController` 的旧约定。外部点击不会关闭面板，页面其余区域仍可点击。

### 每组的列数、行数和面板高度

- 每组分别保存 `每行键数`（列数）和 `最多显示行数`。列数范围 4–10，默认 10；行数范围
  1–4，默认 1。三组互不影响。`F1`–`F12` 组同样遵守这些设置。
- 对某一组，记按键数为 `T`、每行键数为 `C`、设置为最多 `R` 行、当前可用高度能容纳
  `A` 行，则：
  - 每页行容量 `capacityRows = min(R, A)`，每个完整页最多显示 `C × capacityRows` 个键；
  - 页数 `ceil(T / (C × capacityRows))`；
  - 面板实际显示行数不超过 `min(capacityRows, ceil(T / C))`，即一个组的全部按键一页
    放得下时不为了凑满行数显示空行；最后一页可以只有部分键，也可以有空槽位。
- 当前组的面板高度按实际显示行数计算；切换分组后，新组高度生效（只在组切换完成后
  调整面板高度，不在滑动中间改变）。同一组内翻页不改变高度。可用高度不足时先减少
  每页行容量并增加页数，保证面板不超出网页区域；极端情况下至少保留 1 行。
- 左右上下滑动到首尾后不回绕。页点数量随列数、行数和可用高度重新计算。
- 旋转、软键盘出现/收起或网页区域尺寸变化但面板仍可用时，保留当前分组和各组当前页；
  若重新计算后某组页数变少，把该组保存的页索引限制到最后一页
  （`page = min(page, pageCount - 1)`）；页数变多时保持原页。尺寸变化不会把分组或页
  重置为第 0 项。

### 按键目录

按键目录仍是纯 Java 的静态表。每个键保留稳定 id、显示文本、种类和动作；把 `Fn` 及相关
状态删掉。三个固定分组和默认顺序：

- **功能组**（20 键）：
  `Ctrl` `Alt` `Shift` `Cmd` `Esc` `Tab` `Enter` `Backspace` `Space` `CM`
  `Home` `End` `←` `→` `↑` `↓` `Del` `Insert` `PgUp` `PgDn`
- **符号组**（32 键，保持旧顺序）：
  `/` `:` `.` `|` `!` `,` `;` `"` `'` `` ` `` `~` `@`
  `#` `$` `%` `^` `&` `*` `(` `)` `[` `]` `{` `}`
  `<` `>` `-` `_` `=` `+` `?` `\`
- **F1–F12 组**（12 键）：`F1` 到 `F12`。

说明：

- `Enter`、`Backspace`、`Space`、`CM` 是普通功能键，不是修饰键，不改变一次性修饰
  规则；它们和旧键一样读取并消耗当时已点亮的修饰，随后的原生按键事件携带这些状态。
- `CM` 的稳定 id 可用 `cm`，显示为 `CM`，动作为 `CONTEXT_MENU`，发送
  `KeyEvent.KEYCODE_MENU`。Chromium 的 Android 键码映射把 `AKEYCODE_MENU` 转为
  `DomKey::CONTEXT_MENU`；因此在远程桌面/VNC 网页客户端能识别该 DOM 键事件时，它等效
  于 PC 的 Menu/Apps 键。它不会打开 Android 自带的长按文本菜单。
- `Enter` → `KEYCODE_ENTER`；`Backspace` → `KEYCODE_DEL`；`Space` →
  `KEYCODE_SPACE`。旧有的 `Del` 仍是向前删除 `KEYCODE_FORWARD_DEL`，`Insert` 仍是
  `KEYCODE_INSERT`。
- 旧 `Fn` 开关、`FN_TOGGLE` 种类/动作和 `F1`–`F12` 的展开逻辑删除。`F1`–`F12` 现在
  始终作为第三个分组存在。
- 修饰键仍为 `Ctrl`、`Alt`、`Shift`、`Cmd` 四个一次性开关，显示方式仍用键帽选中态。
  按键顺序改变只影响显示顺序；按键 id 和动作保持不变。

### 设置

- 现有 `dialog_settings.xml` 在关闭按钮上方增加“键盘设置”入口按钮。点击后在主设置
  弹窗之上打开键盘设置弹窗（不先关闭主设置），因此返回时自然回到主设置；所有弹窗
  仍经 `createStyledDialog()` 创建。
- 键盘设置弹窗（`dialog_keyboard_settings.xml`）包含：
  - 全局“面板底色透明度”滑杆：0–100%，默认 0%（不透明）。只调整面板卡片背景
    圆角底板的 alpha，键帽、文字、打开把手和左侧关闭条保持不透明。
  - 三个分组区块：功能、符号、`F1`–`F12`；每组有“每行键数”的减/数值/加控件和
    “最多显示行数”的减/数值/加控件，分别受 4–10 和 1–4 范围约束，达到边界时对应
    按钮禁用。
  - 每组的“调整按键顺序”按钮。点击后在该弹窗之上打开排序弹窗；排序只包含当前组
    的全部键，长按拖动调整。排序弹窗使用垂直 `RecyclerView` + `ItemTouchHelper`，
    在组内移动并在每次移动落位后立即写回；不允许跨组移动。
  - 键盘设置和排序弹窗各有“返回/完成”按钮，也允许系统 Back 关闭顶层弹窗。
- 设置没有确认/取消两态，也不做快照回滚：数值按钮每次点按、透明度滑杆每次产生新的
  用户值、排序每次落位，都立即写入 `SharedPreferences`。因此“返回/完成”和系统 Back
  只关闭当前弹窗，已经产生的改动全部保留；没有取消修改的路径。滑杆在拖动过程中即可
  写入当前值，不要求松手或按确认。
- 设置值保存到现有 `magicbox_shell` SharedPreferences，全局生效。列数、行数和透明度
  用整数保存；组内顺序用按键 id 的换行分隔字符串保存（键 id 可能包含逗号等符号，不能
  用逗号分隔）。缺失、越界、未知 id、重复 id 一律按默认值/安全顺序回退：先去重，
  再补回缺失的默认键，未知 id 丢弃。
- 面板在弹窗/锁屏/页面切换等情况下本来就不显示；键盘设置写入后不需要即时预览，
  面板下一次可用时按最新设置重建。设置弹窗全部关闭后，面板仍按旧规则只显示把手，
  不自动展开。

### 实现

- 新增纯 Java 设置模型（建议名 `KeyPanelSettings`）：
  - 保存三组列数、三组行数、底色透明度和三组按键 id 顺序；
  - 提供默认值、范围限制、规范化和“某组某设置被修改”的不可变更新方法；
  - 不依赖 Android，便于在 `tools/` 中做纯 Java 检查。
- 新增 SharedPreferences 读写类（建议名 `KeyPanelSettingsStore`）：
  - 从 `magicbox_shell` 读取、校验并写回上述值；
  - 只负责存取，不负责绘制或手势。
- 新增纯 Java 分页计算（建议名 `KeyPanelPageModel`）：
  - 按组顺序、按键目录和设置计算每页按键列表、页数、实际显示行数和每页行容量；
  - 纯 Java 检查覆盖“默认 10 列 1 行”和“一组 32 个符号设置 4 行”等边界。
- 更新 `KeyPanelCatalog`：
  - 去掉 `FN_TOGGLE`、`fnKey()` 和旧 `Fn` 目录项；增加新键和 `CONTEXT_MENU` 动作；
  - 提供按分组取默认键列表的方法，以及按键 id 到 `Key` 的查找；
  - 保持 `KeyPanelState` 的四个修饰位和旧按键 id 不变（新键另起 id）。
- 更新 `KeyPanelController`：
  - 去掉 `Fn` 分支，新增 Enter/Backspace/Space/CM 的动作到键码映射；
  - 不改变 `sendCharacter`、`sendKeyCode`、组合键、一次性修饰和 `onPanelClosed` 的
    现有逻辑；`KeyPanelInputConnection` 不因本次改版修改。
- 重写 `KeyPanelOverlay`：
  - 用外层纵向 `ViewPager2` 承载三组、内层横向 `ViewPager2` 承载页、每页用
    `RecyclerView` 网格（`GridLayoutManager`，列数来自设置）显示键帽；
  - 每个键帽和适配器视图不可获取焦点，适配器绑定键帽时要按当前修饰掩码恢复高亮，
    避免 View 回收后选中态丢失；点击只回调 `Listener.onKey(Key)`；
  - 左侧关闭拖动条独立于 ViewPager2 接收触摸，并在拖动时翻译面板；右侧打开把手保留；
    页点用独立小视图绘制，不参与 pager 手势；
  - `setAvailable`、`isOpen`、`close`、`setModifiers`、`setListener` 等旧方法保留，
    供 `KeyPanelController`/`MainActivity` 复用；新增设置应用/重建入口，让当前设置
    在面板下一次可用或切换分组时生效。
  - 覆盖层显式保存当前分组和每组当前页索引，并据此更新内层 pager 与页点；不依赖
    ViewPager2 对外层页回收后留下内部状态。设置或可用高度造成页数变化时立即按上述
    规则限制页索引。
- 更新 `MainActivity`：
  - 在 `showSettingsDialog()` 绑定“键盘设置”按钮；新增键盘设置和排序两个弹窗的
    创建、控件绑定、数值边界和关闭逻辑；两者都经 `createStyledDialog()`，并遵守
    `setOnDialogDismissed()` 的活动弹窗生命周期；
  - 绑定设置读取/写回，并在面板可用性刷新时把最新设置交给控制器/覆盖层；
  - 不改变 `applyThemeInPlace()` 的页面 WebView 保留逻辑；换肤后由现有
    `bindShellViews()` 重建面板并加载当前设置。
- 资源：
  - 修改 `dialog_settings.xml`；新增 `dialog_keyboard_settings.xml` 和排序弹窗布局；
  - 复用 `bg_key_panel.xml`、`bg_key_cap.xml`、`bg_key_handle.xml`，为左侧关闭拖动条
    增加强调色 drawable；新增所需字符串和可选样式；
  - 删除或停止引用旧的标题/提示/关闭字符串（若保留字符串资源，不得在面板上显示）。
- `app/build.gradle` 增加：
  `implementation "androidx.viewpager2:viewpager2:1.1.0"`。
  不新增权限，不修改 Manifest。RecyclerView 已存在，不重复添加。

### 验证

- 更新 `tools/KeyPanelCatalogCheck.java`：三组大小应为 20/32/12，`Fn` 不再存在，
  Enter/Backspace/Space/CM 的 id、标签、动作存在且唯一，默认顺序符合上文。
- 新增纯 Java 检查（命令在实现计划中确定）：
  - 默认列数 10、行数 1、底色透明度 0；
  - 列数 4–10、行数 1–4 的单组独立修改与非法值回退；
  - 顺序字符串的写回、缺失键补回、重复/未知 id 清理；
  - 页数、每页容量、实际显示行数、最后一页内容、切换分组不同行数时的结果；
  - 页数减少时页索引的钳制，以及各组分别保存当前页。
- 旧有 `KeyPanelStateCheck`、`KeyPanelInputCheck`、`AppLock*`、`DownloadPolicyCheck`、
  `ServerOrderCheck`、`SessionIdleTimeoutCheck`、`PageScrollModeCheck` 全部保持通过。
- 构建前先联网获取 ViewPager2，再执行 `assembleDebug`；确认 APK 正常生成。
- 真机人工验收（当前无连接设备，需用户配合）：
  1. 打开面板回到功能组第 0 页；左右翻页、上下切组、页点数量正确；首尾不回绕；同一次
     打开中各组记住上次页，重新打开后三组回到第 0 页。
  2. 默认每组 10 列 1 行；分别修改三组列/行后，各自页数、键宽和面板高度都独立变化。
  3. 软键盘打开时面板在网页区域底部、键盘上方；点键不收起键盘、不改变输入焦点。
  4. 左侧拖动条右滑关闭，未到阈值回弹；键帽区横滑只翻页；Back 关闭；无标题、说明、
    关闭按钮；面板关闭后右侧把手仍在。
  5. 透明度滑杆只改变面板底板；设为 100% 时键帽和拖动条仍清晰可见。
  6. 三组各自拖拽排序后立即生效，重启后保持；不能把键拖到其它组；修改列/行/透明度
     后按返回或系统 Back，改动仍保留。
  7. Enter、Backspace、空格、CM 在网页终端和远程桌面网页中发送预期键；CM 不打开
     Android 原生文本长按菜单；修饰键组合仍只生效一次。
  8. 组合操作：修饰键点亮后切页/切组再按键仍是组合键；关闭、锁屏、打开弹窗后修饰清除。
  9. 横竖屏、小高度、软键盘导致高度变化时保留当前分组和页，页数减少时停在最后一页；
     浅色/深色主题、换肤、页面切换和锁屏后面板/设置仍正常。

### 已知限制

- CM 只有在网页自身把 ContextMenu 键事件发给远程桌面/VNC 客户端、且远程端识别该键时
  才有效；它不模拟 Android 的触摸长按菜单。不同远程客户端可能不处理这个键。
- 键盘设置是全局的，不能按服务器或按页面保存；不支持跨组移动或增删按键。
- ViewPager2 嵌套横向/纵向滑动和面板动态高度需要在真机确认，尤其在软键盘刚弹出/
  收起、系统返回手势和拖拽关闭同时存在的场景。
- 面板高度依赖当前组行数和可用高度；小屏幕或横屏加软键盘时每页行容量会被迫减少，
  实际页数可能多于设置时的预期。
- 旧设计里关于软键盘组词、部分 IME 行为和 Back 可能先被软键盘消费的限制仍然存在。
- 由于没有真机，自动化只能覆盖纯 Java 逻辑和编译，不能验证最终触摸体验与真实按键接收。

### 涉及文件

- 新设计文档：`docs/superpowers/specs/2026-12-27-key-panel-redesign-design.md`
- 生产代码：
  - `app/src/main/java/com/magicbox/webview/KeyPanelCatalog.java`
  - `app/src/main/java/com/magicbox/webview/KeyPanelController.java`
  - `app/src/main/java/com/magicbox/webview/KeyPanelOverlay.java`
  - `app/src/main/java/com/magicbox/webview/KeyPanelSettings.java`（新）
  - `app/src/main/java/com/magicbox/webview/KeyPanelSettingsStore.java`（新）
  - `app/src/main/java/com/magicbox/webview/KeyPanelPageModel.java`（新）
  - `app/src/main/java/com/magicbox/webview/MainActivity.java`
  - `app/build.gradle`
- 资源：
  - `app/src/main/res/layout/dialog_settings.xml`
  - `app/src/main/res/layout/dialog_keyboard_settings.xml`（新）
  - `app/src/main/res/layout/dialog_keyboard_reorder.xml`（新）
  - `app/src/main/res/values/strings.xml`
  - `app/src/main/res/drawable/` 下新的左侧关闭条 drawable（如
    `bg_key_close_grip.xml`）
- 测试：
  - `tools/KeyPanelCatalogCheck.java`
  - `tools/KeyPanelSettingsCheck.java`（新）
  - `tools/KeyPanelPageModelCheck.java`（新，名称可按实现计划调整）

## 留给实现计划决定

- 具体布局间距、键帽圆角、字号和自动缩放策略；默认值必须让 10 列在常见手机宽度上可用。
- 适配器类是否拆成单独类、刷新时是否复用 ViewHolder。
- 设置弹窗的具体控件样式和排序列表布局，但行为、边界和持久化格式按本设计。
- 每个编译/检查命令的精确 shell 写法，以及 AndroidX ViewPager2 首次联网解析步骤。
