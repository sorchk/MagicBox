
## 1. 沟通与语言

- **主要语言为中文**：文档、代码注释、说明文字、思考过程、询问沟通、汇报全部使用中文。
- **Git 提交信息使用中文**：生成的中文提交信息。

---

## 2. 搜索代码工具优先级（强制）

按以下优先级使用，**codegraph 系列优先于 Grep/Read**：

| 优先级 | 工具 | 用途 |
| --- | --- | --- |
| 1 | `codegraph_context` | 主力工具，分析代码、定位功能、找 bug，一次调用即可 |
| 2 | `codegraph_trace` | 追踪调用链（X 怎么调到 Y） |
| 3 | `codegraph_search` | 按符号名搜索（基于 AST，比 grep 精确） |
| 4 | `codegraph_explore` | 同时查看多个相关符号源码（代替链式 Read） |
| 5 | `Grep` | 仅用于搜索注释、字符串字面量等 codegraph 无法覆盖的场景 |
| 6 | `Read` | 仅用于确认 codegraph 返回结果的特定细节 |

### codegraph 索引

- 首次拉取代码后或遇到 `not initialized` 错误时执行：`codegraph init -i`
- 同步索引：`codegraph sync`

### 禁止行为

- 不要用 grep 去验证 codegraph 的结果（AST 解析比文本匹配更准确）。
- 不要用 Agent/Explore 子代理做 codegraph 一次能完成的事。
- 不要先 grep 再 codegraph —— **直接用 codegraph**。

---

## 3. 联网查询

- 查询开源项目、库/API/SDK 等开发文档时，**优先使用 Context7**（`mcp_context7`）。

---

## 4. 分支说明

- 开发时在dev分支进行开发
- main分支根据需要将dev合并到main
- 同步上游时同步到main然后合并到dev
- 每次对话任务开发完成后记得使用release 密钥签名打包apk,方便下载后真机验证，

---


## 5. 版本号升级

- 版本号说明：格式X.Y.Z，其中X为`主版本号`，Y为`次版本号`，X为`修订号`
- 修复副bug或添加小功能时默认升级`修订号`
- 添加完整的菜单和整个模块功能时默认升级`次版本号`
- 不要升级`主版本号`
- 我指定版本号时按我指定的升级
- 推送到远程时续版本号升级、添加对应版本号的tag并提交，然后打包apk，打包的apk名称带版本号
---

## 6. 文档同步

1. 同步更新CHANGELOG.md
 使用markdown格式
 例如：
 ```md
 ### v1.2.3  2026-01-02
 摘要
 1. 添加了什么功能
 2. 修复了什么问题
 3. 修改或优化了那些东西
 ```
 
2. 同步更新README.md