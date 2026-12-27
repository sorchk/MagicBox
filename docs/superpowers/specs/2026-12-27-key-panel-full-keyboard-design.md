# 独立全键盘面板设计（2026-12-27）

## 意图

在保留现有按键面板（功能组、符号组、F1–F12 组）不变的前提下，新增一个可独立呼出的
悬浮全键盘。它使用四行固定布局，字母层是 QWERTY，Fn 层提供数字、标准半角符号、
导航键和右侧修饰键。面板的亮青色手柄、左右边条与旧面板一致可拖动/可关闭，但两套
面板拥有各自的手柄、控制器和状态，两者互斥显示：打开其中一个会关闭另一个。

## 目标

- 新全键盘是独立悬浮层，不向旧 `KeyPanelCatalog` 增加分组，不改旧面板的布局、
  排序、分页、透明度或输入逻辑；旧三组保持原样。
- 固定四行：字母层 `QWERTYUIOP / ASDFGHJKL / Shift ZXCVBNM Backspace /
  Ctrl Alt Cmd Space Fn Menu Enter`。
- Fn 层包含 10 个数字键（提示 `!@#$%^&*()`，不含中文全角符号）、20 个半角符号
  （含反引号那一行）以及 `/ ?` 一对，共 32 个标准半角符号。
- 数字键与字母键不带常驻数字提示；123 键移除；逗号、句号从字母层底行移到 Fn 层。
- Fn 层第 3 行：右侧 Shift、`/ ?`、Tab、Esc、←（长按 Home）、→（长按 End）、
  ↑（长按 PgUp）、↓（长按 PgDn）、Del（长按 Ins）、Backspace。
- 底行始终为 Ctrl、Alt、Cmd、Space、Fn、Menu、Enter；Fn 键在 Fn 层高亮，
  再次点击返回字母层。
- 新面板的 Cmd 在字母层是一次性 Meta 修饰键；在 Fn 层是瞬时键，按下/松开完成一次
  Meta 键事件，不保持修饰状态，也不作用于下一次按键。Ctrl / Shift / Alt 在 Fn
  层分别使用右 Ctrl / 右 Shift / 右 Alt，且仍为一次性修饰键。
- 新面板的双击 Shift 切换 Caps Lock；Caps Lock 在面板打开期间保持，关闭面板清空。
- 新面板支持独立手柄开关、拖动、左右边条点击/拖动关闭；打开后默认显示字母层，
  关闭、切页、切前后台、进入系统模态时清空临时修饰和图层状态。
- 新面板使用亮青色 `#22D3EE` 手柄与边条；键帽、文字、选中态沿用现有亮/暗主题资源。
- 新增的手柄/边条/徽标等界面文案放入 `strings.xml`；键面固定字母、数字、符号及
  沿用旧样式图标的功能键标签由纯 Java Catalog 提供，保持与旧面板一致。新增手柄
  位置偏好独立于旧手柄位置。

## 非目标

- 不改旧面板的三个分组和旧设置弹窗中的列数/行数/顺序设置；新全键盘不提供自定义
  布局、不加入设置弹窗。
- 不新增中文全角符号、F1–F12、PrintScreen、ScrollLock、Pause、NumLock、表情、
  系统键。
- 不把新全键盘的修饰键接入系统软键盘/远程输入连接；其修饰键只作用于新面板自身的
  按键。旧面板原有的系统软键盘修饰行为不变。
- 不修改服务、WebView、会话、主题、备份等模块。

## 现有结构

- `KeyPanelOverlay` 是单个旧的按键面板，`KeyPanelController` 是与之配对的控制器，
  `MainActivity` 只持有这两个对象并负责可用性、前后台、模态和返回键通知。
- 旧面板的 `KeyPanelCatalog` 只包含功能、符号、F1–F12 三组；不能把新全键盘塞进
  这组旧模型，否则会破坏旧面板的分页、列数和输入连接行为。
- 旧设置由 `KeyPanelSettingsStore` 持久化；旧手柄位置键是
  `key_panel_handle_center_dp`。新面板使用新的独立手柄位置键。

## 方案

### 独立层

新增 `FullKeyPanelOverlay`（视图与手势）和 `FullKeyPanelController`（状态与输入），
在 `activity_main.xml` 中放在旧 overlay 之后，使新面板位于上层。两个 overlay 都是
全屏透明容器，只有实际面板、手柄和边条消费触摸；空白区域继续透给下层和 WebView。
二者各自有：

- 独立的手柄位置和开关状态；
- 独立的 `FullKeyPanelState`（图层、修饰位、Caps Lock、Shift 双击计时）；
- 独立的关闭/返回键处理；
- 共用的宿主可用性判断（弹窗/系统模态/后台时隐藏），但互不关闭对方。

新全键盘不读取旧分组的列数/行数/顺序；其不透明度固定为不透明，避免旧面板的透明度
设置改变新面板的青色手柄和键帽对比度。

### 纯 Java 模型

新增两个可独立测试的纯 Java 类：

- `FullKeyPanelCatalog`：定义 `Layer`、`Action`、`LongPress`、`Key`、`Row`，构造四行
  的字母层和 Fn 层；键以稳定的 id、字符、提示、图标、权重和手势元数据描述。
- `FullKeyPanelState`：保存当前图层、Ctrl/Alt/Shift/Cmd 位、Caps Lock、上次 Shift
  点击时间；提供一次性修饰消费、图层切换清空临时状态、Shift 双击判定、有效大小写
  和右侧修饰键的 Meta 状态计算。

按键的 `Action` 覆盖：字符、上/下修饰键、Cmd 开关、Cmd 瞬时、Backspace、Enter、
Space、Tab、Esc、Menu、Fn、前向删除和四个方向键。长按动作覆盖：Home、End、
PgUp、PgDn、Insert；字符键另有长按字符：字母层为对应大写字母，Fn 层为键帽上方
的 Shift 字符。

### 字母层

- QWERTYUIOP：10 键。
- ASDFGHJKL：9 键居中，两侧用半权重占位。
- Shift、ZXCVBNM、Backspace；Shift 与 Backspace 各占 1.5 份权重。
- Ctrl、Alt、Cmd、Space、Fn、Menu、Enter。
- 字母输出的大小写由 `有效大写 = Shift 修饰位 XOR CapsLock` 决定。Shift 是一次性
  的；Caps Lock 是面板打开期间保持的状态。Shift 双击检测使用系统双击超时；双击后
  切换 Caps Lock 并清掉当前 Shift 位。
- 字母模式长按字母键时输出该字母的大写形式，不依赖当前 Shift/CapsLock 状态。

### Fn 层

- 第 1 行：1–0，主字符是数字，顶部提示为 `!@#$%^&*()`。
- 第 2 行：10 对半角符号：`` `~ -_ =+ [{ ]} \\| ;: '" ,< .> ``。
- 第 3 行：Shift（右 Shift 徽标）、`/ ?`、Tab、Esc、四个方向键（分别带
  Home/End/PgUp/PgDn 长按提示）、Del（带 Ins 提示）、Backspace。
- 底行：Ctrl（右）、Alt（右）、Cmd（瞬时）、Space、Fn（高亮）、Menu、Enter。
- Shift 在 Fn 层仍参与选择 Shift 字符，但使用右 Shift Meta。Ctrl / Alt / Shift
  在 Fn 层都计算为右侧修饰位；Cmd 在 Fn 层不设置 CMD 位，作为独立的 Meta 键事件发送。
- Fn 层长按数字或符号字符键时输出键帽上方提示字符；方向键和 Del 仍优先执行
  Home/End/PgUp/PgDn/Insert 长按动作。
- Fn 键改变图层时清空所有临时修饰位；Caps Lock 保持。关闭面板、切页、进入模态、
  前后台切换清空全部临时状态并回到字母层。

### 视图与手势

- 面板：宽度铺满屏幕可用宽度（屏幕宽度减两侧 8dp，与旧面板同宽）、高 168dp、
  4 行 36dp、行间距 4dp；左右内边距 6dp，上下内边距 4dp；键帽使用
  `bg_key_cap`，面板使用 `bg_key_panel`。
- 新键视图按权重伸缩；提示文字在键顶部，主字符在底部，右侧徽标用于 `R`/瞬时，
  键选中态使用现有 `bg_key_cap` 的 selected 状态和主题 accent。
- 手柄：40dp 触区、56dp 高、6×36dp 亮青色条；初始位置在可用高度的 1/3 处，
  与旧面板中心手柄避开；可垂直拖动、点击开关、从右边缘向外拖动打开。
- 边条：左右各 6dp 可见亮青色条、14dp 触区；点击关闭，拖动向外关闭，垂直拖动移动
  面板位置；位置变化写入独立偏好。
- 新面板复用旧 `KeyPanelHandlePosition` 的夹取逻辑；打开/关闭动画约 200ms；
  系统手势排除区域只覆盖手柄和边条。

### 主界面集成

- `MainActivity` 新增新 overlay、控制器和宿主对象；`bindShellViews` 查找并初始化解绑；
  `refreshKeyPanelAvailability`、`applyKeyPanelSettings`、页面切换、active page、
  系统模态、前后台、销毁等回调同时通知新旧控制器。输入连接关闭只通知旧控制器，
  因为新面板不接入 IME。两个控制器通过宿主回调互相关闭，保证新旧面板互斥。
- 返回键优先关闭新面板；新面板关闭后再处理旧面板。
- `KeyPanelSettingsStore` 新增独立的 `full_key_panel_handle_center_dp` 读写方法。
- 新面板的可用性条件与旧面板一致；系统模态出现时两者都隐藏，恢复时只要仍满足
  可用条件就重新显示手柄，不自动重开面板。
- 新面板的修饰键不接入 `KeyPanelInputConnection`，因此旧面板的修饰键与输入连接行为
  保持原样；系统输入法只在新面板打开期间被抑制。新面板内部所有按键通过
  `WebView.dispatchKeyEvent` 的 down/up 对发送。

## 关键边界与验收

- 两个面板互斥：打开一个会关闭另一个；两个手柄位置偏好互相独立。
- 新面板打开时给 Activity 窗口添加 `FLAG_ALT_FOCUSABLE_IM`，并隐藏已经显示的系统
  输入法；关闭、切页、系统模态、前后台切换或销毁时清除该 flag。旧面板不设置该
  flag，仍可使用系统输入法。
- 新面板打开期间 `AutofillWebView.onCheckIsTextEditor()` 返回 false，降低系统输入法
  被 WebView 再次唤起的机会；同时监听窗口布局，若系统输入法仍重新出现则立即隐藏。
- 旧面板三个分组、设置弹窗、旧测试和旧输入连接行为无回归。
- 字母层 123 键、逗号、句号不存在；Fn 层可以输入 32 个标准半角符号和 10 个数字。
- Fn 层 Ctrl/Shift/Alt 的 Meta 位为右侧；Cmd 在 Fn 层只发送一次 Meta down/up，
  不保持选中，不影响下一次按键。
- Del 长按 Insert；四个方向键长按分别 Home/End/PgUp/PgDn；Shift 双击 Caps Lock；
  字母模式长按字母输出大写，Fn 层长按字符键输出上方字符；关闭/切页/模态/前后台后
  状态复位。
- 新面板手柄/边条为亮青色；打开、关闭、拖动、边条关闭、返回键关闭均可操作。

## 验证

- 为 `FullKeyPanelCatalog` 增加纯 Java 检查：层/行数、32 个符号、键唯一性、文本和
  手势映射、权重和居中行。
- 为 `FullKeyPanelState` 增加纯 Java 检查：修饰位一次性消费、图层切换清空、
  Caps Lock 与 Shift 组合大小写、Shift 双击超时、左右 Meta 位、Cmd 瞬时状态。
- 运行现有 `tools/KeyPanel*Check.java`，确保旧模型检查不回归。
- Gradle 编译，确认新类接入 Android 构建。
- 更新 `CHANGELOG.md`、`README.md`，版本修订号升级，使用 release 密钥签名打包 APK。
