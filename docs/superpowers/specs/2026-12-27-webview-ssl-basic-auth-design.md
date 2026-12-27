# 自签名证书信任与 HTTP Basic 认证设计（2026-12-27）

## 意图

MagicBox 访问自建服务（如图中的 `xdev:8444` websockify）时，WebView 会直接拦截
自签名证书并在 HTTP Basic 认证请求时取消访问。用户需要：

1. 能访问使用自签名/不受信任证书的服务。
2. 遇到 HTTP Basic 认证时弹出登录框，并能记住凭据、下次自动认证。

现状：`MainActivity.configureWebView` 的 `WebViewClient` 只处理页面生命周期与
加载失败，没有覆盖 `onReceivedSslError` 和 `onReceivedHttpAuthRequest`，因此证书
错误被拦截、Basic 认证被取消。

用户已确认的方案：

- 自签名证书：**每个服务一个「信任自签名证书」开关**，默认关闭并保持拦截。
- HTTP Basic：**按站点地址 + realm 保存凭据，下次可自动认证**，输入错误时重新弹窗。

## 一、每服务「信任自签名证书」

- `ServerProfile` 新增字段 `boolean trustSelfSigned`，默认 `false`，不改构造函数。
- `server_profiles` JSON 增加布尔字段 `trustSelfSigned`；读取用
  `optBoolean("trustSelfSigned", false)`，缺失或坏数据视为关闭；保存总是写该字段。
  备份的 `server_profiles` 字符串原样导出导入，因此随备份自动保存与恢复。
- 编辑/新增服务弹窗（`dialog_edit_server.xml`）新增复选框「信任自签名证书」及
  辅助说明，提示开启后不再校验该服务证书、存在中间人风险。新增服务默认不勾选；
  保存时写入 `profile.trustSelfSigned`。
- 修改该开关不主动重载当前页面，下次加载或刷新时生效。
- `WebViewClient.onReceivedSslError`：该服务 `profile.trustSelfSigned == true` 时调用
  `sslErrorHandler.proceed()`，否则调用 `sslErrorHandler.cancel()`（维持拦截）。
  只作用于该服务自己的 WebView，不提供全局开关。
- 约束：证书错误包括自签名、主机名不匹配、证书过期等，开启后该服务的所有请求
  （主文档与子资源）都放行。

## 二、HTTP Basic 认证

### 凭据存储

- 新增纯 Java 类 `HttpAuthCredentialStore`：从 `SharedPreferences` 里的 JSON 字符串
  （键 `http_auth_credentials`）读写，JSON 结构按 `origin -> realm -> {username, password}`：
  `{"https://xdev:8444":{"Websockify":{"username":"u","password":"p"}}}`。
- `origin` 归一化为 `scheme://host[:port]`：scheme 小写；默认端口（http 80 / https 443）
  省略；host 小写；非默认端口写明；无法解析时返回空串，不保存。
- 回调中从 `view.getUrl()` 解析 origin；解析失败用回调参数 `host` 加当前 scheme 兜底。
  realm 取回调 `realm`，null 当作空串，不做其他加工。
- 凭据不入备份白名单（避免导出明文密码）；保存在应用私有 prefs 中明文存放。
- 提供 `delete(origin, realm)`；密码错误时删除对应凭据。
- 纯逻辑（origin 归一化、保存/读取/删除、JSON 容错、空 realm、转义字符）由
  `tools/HttpAuthCredentialStoreCheck.java` 覆盖。

### 认证流程

- 在 `WebViewClient.onReceivedHttpAuthRequest` 中处理。
- 若该 `origin + realm` 有已保存凭据，且不是刚认证失败的重试，直接
  `handler.proceed(username, password)` 并记录该服务待确认的凭据键。
- 若 WebView 对同一键再次发起认证（刚提交的凭据未通过），删除已保存凭据，
  弹出登录框并显示「用户名或密码错误，请重新输入」，用户名预填上次输入值。
- 每个服务记录待确认的凭据键，在对应 WebView 的 `onPageFinished` 时清除。
- 登录框（新建 `dialog_http_auth.xml`，沿用应用主题与 `bg_dialog` 样式）：
  - 标题「登录」；说明「<origin> 要求用户名和密码」，realm 非空时追加「站点说明：<realm>」。
  - 用户名输入框、密码输入框（密码不可见）、复选框「记住密码」（默认勾选）。
  - 取消 → `handler.cancel()`；确定 → 勾选时保存凭据，未勾选时删除该键已存凭据，
    然后 `handler.proceed(username, password)` 并记录待确认键。
  - 空白用户名/密码允许提交（交由站点判定），不做强制校验。
- 同一时刻只显示一个登录框；期间其他认证请求按到达顺序排队，前一个处理完成后
  依次弹出。弹窗显示时通过现有 `createRegisteredDialog` 机制隐藏浮动键位面板。
- 关闭登录框（取消、确定、返回键）都必须结束当前 `HttpAuthHandler`，不能悬空。

## 非目标

- 不提供全局忽略证书开关，不做证书指纹固定（TOFU）。
- 不处理 Digest、NTLM 等其他认证方式；WebView 的 `onReceivedHttpAuthRequest`
  同样会被调用，对话框按同一逻辑处理。
- 不新增「清除已保存 HTTP 认证凭据」的界面；密码变更导致认证失败时会自动删除
  旧凭据并重新询问。
- 不把 HTTP 认证凭据加入备份。

## 验证

- 运行 `tools/HttpAuthCredentialStoreCheck.java`。
- 编译构建 debug/release APK，使用 release 密钥打包并在真机验证：
  - 未开启开关的服务访问自签名地址仍被拦截；开启后能打开页面。
  - 访问 Basic 认证站点弹出登录框；错误密码提示重新输入；正确密码进入页面，
    重启应用后同一站点自动认证。
