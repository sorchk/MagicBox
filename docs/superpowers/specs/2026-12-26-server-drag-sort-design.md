# 服务列表拖拽排序设计（2026-12-26）

## 意图

服务列表里的服务越来越多（用户已有约 50 个）。现在顺序只能在列表里按添加顺序
显示，不能按常用程度调整。用户希望在“服务”弹窗里直接拖动行来调整顺序，并且
调整结果在下次打开应用后仍然保留。

## 目标

- 长按服务行开始拖动，向上/向下移动到目标位置；松手后新顺序保存到现有
  `SharedPreferences` 配置里，重开弹窗和重启应用后保持。
- 使用 AndroidX `RecyclerView` + `ItemTouchHelper` 实现拖动，获得现成的实时
  换位动画、边缘自动滚动和松手落位。
- 拖动只改变 `profiles` 的排列顺序；不改变当前选中的服务、不销毁或重载任何
  WebView、不影响会话保持、空闲超时和每 5 秒的状态刷新。
- 过滤、空列表提示、列表高度和“当前”标记等现有行为保持不变。
- 过滤框有内容时禁用拖动，避免只重排可见子集造成误解；长按时给出提示。

## 非目标

- 不增加排序菜单、上移/下移按钮、分组、置顶、按名称/时间自动排序或跨设备同步。
- 不修改配置 JSON 的字段和格式；顺序仍由 `server_profiles` 数组中的元素顺序表示。
- 不修改添加/编辑/删除、主题、应用锁、下载、会话保持等已有功能。
- 不引入除 `androidx.recyclerview:recyclerview` 之外的新依赖。

## 约束

- minSdk 26，compileSdk 35，Java 17；界面文案为中文。
- 仓库使用 AndroidX（已有 WebKit、Credentials），Gradle 可访问 Google Maven。
  新增依赖固定为 `androidx.recyclerview:recyclerview:1.4.0`。
- 弹窗列表高度仍限制在约 380dp，行高约 88dp，列表超过约 4 行时可滚动。
- 当前环境没有连接真机或模拟器，验证以纯 Java 检查、Gradle 构建和静态检查
  为准，最终拖动手感由用户在手机上确认。

## 方案

### 可选方案

1. **RecyclerView + ItemTouchHelper**（采用）。
   - 长按拖动、实时换位、拖动到边缘时自动滚动和落位动画由 AndroidX 提供，
     后续给列表增加功能也更方便。
   - 代价：新增一个依赖，行创建、过滤、状态刷新和空状态需要从现有的
     `ScrollView`/`LinearLayout` 改接到 Adapter。
2. **保留 ScrollView + LinearLayout，自行实现长按拖动**。
   - 不新增依赖、改动范围小。
   - 代价：需要手写拖动反馈、边缘自动滚动，并处理与列表滚动、行点击和编辑
     按钮的手势冲突，体验和稳定性更难保证，故不采用。
3. **编辑弹窗里提供上移/下移按钮**。
   - 实现简单且可访问性更好，但不是用户要求的拖拽交互，故不采用。

### 界面与交互

- `dialog_servers.xml` 把 `serverListScroll`（`ScrollView`）和
  `serverListContainer`（`LinearLayout`）替换为 `RecyclerView`（id 改为
  `serverList`）；对应代码改从新 id 查找。保留常显纵向滚动条和滚动高度
  计算：`min(380dp, 可见行数 * 88dp + 4dp)`。
- 服务副标题追加拖动提示：“选择要访问的 Web 服务地址，长按拖动排序”。
- 行布局 `item_server.xml` 不变。点击行仍然选择并关闭弹窗，点击“编辑”仍然
  打开编辑弹窗；长按整行开始拖动，拖动时不触发选择和编辑。
- 被拖动的行在拖动期间有轻微抬起效果（elevation 与透明度变化），松手恢复。
- 过滤框非空（去掉首尾空格后）或可见服务少于 2 个时不启动拖动；过滤状态下
  长按行显示提示“清除筛选后可拖动排序”。
- 拖动过程中 `ItemTouchHelper` 负责行跟随手指和靠近列表上下边缘时自动滚动。

### 列表实现

- 在 `MainActivity` 内增加私有 `ServerListAdapter`，持有当前可见服务的列表，
  `onCreateViewHolder`/`onBindViewHolder` 复用原 `createServerRow` 的绑定逻辑
  （名称、地址、当前标记、状态标签、点击、编辑）。保留在 Activity 内便于复用
  `bindServerStatus`、主题颜色和 `selectedProfileId`，不额外抽接口。
- `profiles` 仍是唯一权威列表。未过滤时可见列表与 `profiles` 顺序一致；拖动
  产生 `onMove(from, to)` 时，通过纯 Java 工具 `ServerOrder.move(list, from, to)`
  同时移动可见列表和 `profiles`，再通知 Adapter 移动对应行。
- 拖动过程中只更新内存并标记顺序已变动；松手时（`ItemTouchHelper.Callback.clearView`）
  调用一次 `saveProfiles()`。弹窗关闭时若仍有未保存的变动也补存一次。保存
  沿用现有 JSON 数组顺序，不修改字段。
- 过滤输入变化时由 Adapter 重建可见列表并通知变化，再由弹窗更新空状态、滚动
  区域高度和可见性；过滤逻辑仍按名称或 URL 不区分大小写匹配。
- 状态刷新定时器改为调用 Adapter 的刷新方法，只对当前可见行触发局部重绑，
  不重建列表、不重置滚动位置。空列表时和原逻辑一样隐藏列表并显示空状态。
- 选中状态仍按 `profile.id` 与 `selectedProfileId` 比较，拖动不影响选中服务。

### 纯 Java 逻辑

- 新增 `ServerOrder.move(List<T> list, int from, int to)`：
  - 合法范围内把 `from` 位置的元素移到 `to` 位置，其余元素相对顺序不变，
    返回 `true`；
  - `from == to` 或任一下标越界时不做修改，返回 `false`。
- 该工具不依赖 Android API，供 Adapter 调用，并新增
  `tools/ServerOrderCheck.java` 直接编译运行验证下移、上移、相同位置和
  越界情况。

## 验证

- `tools/ServerOrderCheck.java` 编译运行，输出 `ServerOrderCheck passed`。
- Gradle 构建 `assembleDebug` 成功；确认新依赖可下载、资源与 Java 编译通过。
- 静态核对过滤禁用、状态刷新、空状态、高度计算、保存时机和弹窗关闭清理。
- 真机验收（当前环境无法执行，留给用户）：长按拖动有抬起效果；拖到上下边缘
  自动滚动；松手后重开弹窗顺序保持；重启应用顺序保持；过滤时不能拖动并有
  提示；当前服务标记和已保持的会话不因排序改变；状态文字继续每 5 秒刷新。
