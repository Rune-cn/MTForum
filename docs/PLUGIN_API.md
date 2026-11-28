# 插件 API（PLUGIN_API）

面向插件作者的完整约定：**清单字段**、**screen(ctx) 的声明式界面**、**action(ctx, id, data)**、
**ctx 全部 API 与权限对照**、**错误与超时**、**示例插件**、**仓库结构**。

插件是纯数据 + Lua：宿主（Android App）负责渲染界面、提供数据 API、把结果写回。插件不接触
Android 类型、不引入网络库，也拿不到文件系统（沙箱见 §7）。

- 源码位置：`domain/plugin/`、`domain/plugui/`、`data/plugin/`、`ui/page/plugin/`
- 宿主行为规则见仓库根 `AGENTS.md` 规则 41；权限在设计上由 `domain/plugin/PluginPermission.kt` 定义

---

## 1. 生命周期

| 钩子 | 何时调用 | 必需 |
|---|---|---|
| 顶层语句 | 每次运行（编译后立即执行） | — |
| `screen(ctx)` | 打开插件页；每次 `action` 之后再调用一次 | UI 插件必需 |
| `action(ctx, id, data)` | 用户点行 / 按开关 / 点按钮 | 可选 |
| `onAppStart(ctx)` | App 启动后约 2 秒（登录态恢复完），仅启用中的插件 | 可选 |
| `onRun(ctx)` | 卡片「运行」（旧钩子；无 `screen` 的脚本用） | 可选 |

约定：**插件描述界面，宿主渲染**。动作执行完一定重新调用 `screen(ctx)`，所以 `screen` 应当
只读数据、不产生副作用。

---

## 2. 清单 `manifest.json`

```json
{
  "schemaVersion": 1,
  "plugins": [
    {
      "id": "mcp-server",
      "name": "MCP 服务",
      "version": "1.0.0",
      "versionCode": 1,
      "description": "本机回环只读 MCP 服务器的开关、端口与工具清单。",
      "script": "plugin.lua",
      "enabledByDefault": false,
      "permissions": ["ui"]
    }
  ]
}
```

| 字段 | 类型 | 说明 |
|---|---|---|
| `schemaVersion` | int | 包格式版本，当前 `1` |
| `plugins` | 数组 | 一个包可以带多个插件；也接受裸数组 / 单个 manifest |
| `id` | string | **稳定主键**：安装态、键值库、运行记录都用它。不能为空、不能含空格 / 斜杠，≤ 64 字符 |
| `name` | string | 显示名，不能为空 |
| `version` | string | 卡片上显示 `v1.0.0` |
| `versionCode` | int | 预留的更新比较用 |
| `description` | string | 1–2 行说明 |
| `script` | string | **Lua 源码**（本地安装时）或**同目录脚本文件名**（仓库包格式，由 Actions 内联） |
| `enabledByDefault` | bool | 新装插件默认开关；脚本插件一般 `false` |
| `permissions` | string[] | 需要的宿主能力，见 §2.1；未声明的能力调用会被拒绝 |

宿主对清单的容错：坏 JSON / 缺 id / 没有脚本 / 脚本超过 200 000 字符的条目在**解析阶段**丢弃，
整个 `plugins.json` 不会因此失败。未知的 `permissions` id 会被丢弃（新版本插件在旧宿主上仍能装）。

### 2.1 `permissions` 值域

| id | 中文名 | 授予什么 | 影响哪些 ctx |
|---|---|---|---|
| `network` | 网络访问 | 通过 App 自己的会话 + 反爬通道发请求 | `ctx.http.*` |
| `session` | 登录状态 | 读登录态、以你的身份访问论坛 | `ctx.forum.*`、`ctx.api.threads/search/boards/user`、`ctx.api.messages/notices/favorites/drafts/profile/signin` |
| `storage` | 本机数据 | 读写本机数据 | `ctx.storage.*`、`ctx.api.history/filter/cache` |
| `image_host` | 图床 | 上传图片到 MT 图床 | `ctx.imageHost.*` |
| `ui` | 界面操作 | 打开任意宿主页面 / 弹确认 / 控制宿主功能 | `ctx.nav.*`、`ctx.ui.*`、`ctx.confirm`、`ctx.api.mcp.*` |
| `notify` | 通知 | 发通知 | `ctx.notify` |

**授权时机**：安装按钮 → 宿主列出每条权限的中文名 + 一句解释 → 只有「同意并安装」才写入安装态，
并**恰好**按清单授予。关闭对话框 = 拒绝安装。

**撤销**：插件详情（卡片上的「详情」）里可对每条权限「撤销授权 / 授权」。撤销后插件仍在、
界面仍能打开，只是被门控的调用返回 `{ok=false, message="缺少权限 <id>（请在插件详情里授权）"}`。

**兼容**：权限模型出现之前安装的插件没有授权记录，宿主按「不受限」处理（不会因为升级突然坏掉）。

---

## 3. 声明式界面：`screen(ctx)`

`screen(ctx)` 返回一个 Lua table，宿主先转 JSON 再按下面的模型解码（`domain/plugui/ScreenSpec.kt`）。

```lua
return {
  title = "帖子缓存",
  sections = {
    { kind = "text",    text = "已缓存 12 条，占用 340 KB。" },
    { kind = "list",    rows = { { id = "enabled", title = "启用缓存", toggle = { key = "enabled", value = true } } } },
    { kind = "form",    fields = { { key = "pattern", label = "规则内容", placeholder = "关键词或正则" } } },
    { kind = "actions", buttons = { { id = "add", label = "新增规则", primary = true } } },
    { kind = "note",    text = "只在加载失败时回退缓存。" },
  },
}
```

### 3.1 `ScreenSpec`

| 字段 | 类型 | 说明 |
|---|---|---|
| `title` | string | 顶栏标题；空则用插件名 |
| `sections` | Section[] | 顺序渲染 |

### 3.2 Section（**靠 `kind` 判别**）

| `kind` | 载荷 | 渲染 |
|---|---|---|
| `text` | `text: string` | 普通段落卡片 |
| `note` | `text: string` | 灰字说明段落（可多行） |
| `list` | `rows: Row[]` | 分组卡片行（Miuix grouped card） |
| `form` | `fields: Field[]` | 输入卡片；按钮点击时值一并上送 |
| `actions` | `buttons: Button[]` | 底部动作按钮，`destructive` 用错误色 |

### 3.3 `Row`

| 字段 | 类型 | 说明 |
|---|---|---|
| `id` | string | 行 id，回传为 `data.rowId` |
| `title` | string | 主标题 |
| `subtitle` | string? | 第二行灰字 |
| `toggle` | bool \| `{key, value}` | 开关；`key` 是回传的 `data.key` |
| `actionId` | string? | 点击行体时调用的动作 id |
| `destructive` | bool | 标题用错误色（删除 / 清空） |

`toggle` **两种写法都行**：`toggle = true`（`data.key` 为空）或
`toggle = { key = ruleId, value = rule.enabled }`（`data.key = ruleId`）。

### 3.4 `Field`

| 字段 | 类型 | 说明 |
|---|---|---|
| `key` | string | 表单字段名，回传为 `data[key]` |
| `label` | string | 输入框标签 |
| `value` | string | 初始值（`switch` 类型不看它，默认 false） |
| `kind` | `"text"` \| `"switch"` | 文本框 / 开关 |
| `placeholder` | string? | 占位提示 |

### 3.5 `Button`

| 字段 | 类型 | 说明 |
|---|---|---|
| `id` | string | 动作 id（`action(ctx,id,data)` 的 `id`） |
| `label` | string | 按钮文案 |
| `destructive` | bool | 错误色 |
| `primary` | bool | 主按钮样式（当前两者都是 Miuix `Button`，保留字段） |

渲染细节：所有字段都有默认值，缺 `label` / 空 `rows` 只会渲染空行，不会丢整个界面。
Lua 数字写进 `id`/`key`/`actionId`/`rowId` 会被宿主自动转成字符串（`id = item.tid` 合法）。

---

## 4. 动作：`action(ctx, id, data)`

### 4.1 什么时候被调用

| 触发 | `id` | `data` |
|---|---|---|
| 点带 `actionId` 的行体 | 该 `actionId` | `{ rowId = <行 id> }` |
| 拨动行内开关 | `"toggle"` | `{ rowId, key?, value = true|false }` |
| 点 `actions` 按钮 | 按钮 `id` | 表单字段 `{ <fieldKey> = <值>, … }` + `{ key = <按钮 id> }` |
| 点行内开关且该行也有 `actionId` | 两者都会走 `"toggle"`（宿主统一） | 同上 |

`data` 里没有的键就是 `nil`。布尔保持布尔（`data.value == true`），表单文本是字符串，`null` 不出现。

### 4.2 约定

- 动作执行**完**宿主重新调用 `screen(ctx)`；返回的界面就是唯一事实来源，不要在动作里缓存视图。
- 动作失败要自己 `ctx.toast(...)` 说明；宿主只在脚本抛错时显示「插件运行失败」。
- 危险操作（清空 / 删除）请先 `ctx.confirm(...)` 二次确认。

---

## 5. `ctx` API 全表（含权限）

> 所有宿主调用都是同步阻塞的 Lua 调用（内部 `runBlocking(Dispatchers.IO)`），整段脚本有 10 秒上限。

### 5.1 基础（无需权限）

| API | 返回 | 说明 |
|---|---|---|
| `ctx.log(message)` | — | 写运行日志（多行会被拆成多条 DEBUG 行） |
| `ctx.toast(message)` | — | 轻提示 |

### 5.2 本机存储 — 权限 `storage`

| API | 返回 | 说明 |
|---|---|---|
| `ctx.storage.get(key)` | string \| nil | 读插件自己的键值（上限 8 KB/值） |
| `ctx.storage.set(key, value)` | true | 写插件自己的键值（字符串） |

### 5.3 网络 — 权限 `network`

| API | 返回 | 说明 |
|---|---|---|
| `ctx.http.get(path)` | `{ok, code, body}` | 走 App 的 Cookie + 反爬通道；`path` 相对论坛域名 |
| `ctx.http.postForm(path, fields)` | `{ok, code, body}` | 表单 POST（`fields` 每次最多 64 项、值 ≤ 2 KB） |

`body` 上限 200 000 字符，超出截断并以 `…(truncated)` 结尾。

### 5.4 登录态 / 签到 — 权限 `session`

| API | 返回 | 说明 |
|---|---|---|
| `ctx.forum.isLoggedIn()` | bool | 当前是否登录（缺权限返回 `false`） |
| `ctx.forum.signIn()` | `{ok, message}` | 每日签到；「已签到」算成功，服务端文案原样在 `message` |

### 5.5 图床 — 权限 `image_host`

| API | 返回 | 说明 |
|---|---|---|
| `ctx.imageHost.uploadBase64(base64, filename?)` | `{ok, bbcode, url, message}` | 上传到 `img.binmt.cc`；只收 jpg/png/gif/webp |

### 5.6 宿主界面 — 权限 `ui`

| API | 返回 | 说明 |
|---|---|---|
| `ctx.ui.open(page, args?)` | `{ok, message}` | 打开下表中的任意宿主页面；`page` 不合法 / 缺参数 / 当前没有打开的插件页时 `ok=false`，`message` 说明原因 |
| `ctx.nav.openThread(tid, title?)` | true | 打开帖子页（等价 `ctx.ui.open("thread", {tid=…, title=…})`，保留给旧脚本） |
| `ctx.confirm(message)` | bool | 弹确认框并阻塞等待（超过 10 s 按超时结束脚本；页面离开视为「否」） |

#### 5.6.1 `ctx.ui.open` 的 page 取值

| `page` | `args` | 打开的目标 |
|---|---|---|
| `home` | — | 主界面「论坛」页签（App 首页） |
| `forum` | `fid`（必填）、`name` | 版块列表；`name` 是列表加载前顶栏先显示的标题 |
| `thread` | `tid`（必填）、`title` | 帖子页；`title` 同上 |
| `search` | `keyword`（必填） | 站内搜索结果页（空关键词会被拒绝） |
| `messages` | — | 主界面「消息」页签（私信列表 + 提醒 tab） |
| `notices` | — | 提醒页（系统提醒 / 坛友互动 / 我的帖子在同一页的 tab 里） |
| `favorites` | — | 我的收藏 |
| `drafts` | — | 草稿（站点草稿箱） |
| `profile` | `uid`（必填）、`name` | 用户资料页；`name` 是加载前的兜底标题 |
| `settings` | — | 主界面「设置」（偏好设置）页签 |
| `login` | — | 登录页 |
| `plugins` | — | 设置 → 插件（插件中心） |
| `logs` | — | 插件运行日志 |
| `boardManager` | — | 板块管理（原生页仍在；排序/隐藏语义见 §5.8 `boards.*`） |

约定：

- `args` 是普通 table，值可以是字符串或数字（数字会按字符串处理；`fid`/`tid`/`uid` 必须是正整数）。
- **宿主只认上表**；`page` 非法、缺必填参数或参数不是正整数时**不会**发生跳转，返回 `{ok=false, message=…}`。
- 主界面页签（`home`/`messages`/`settings`）不是路由：宿主会收起插件页并切到对应页签；其余页面是正常 push，
  返回键回到插件页。
- **没有 `mcp`**：App 内已无原生 MCP 页（控制面归 `mcp-server` 插件），需要控制服务时用 `ctx.api.mcp.*`，
  不要再试图导航到那里。
- `screen(ctx)` 或 `action(ctx,…)` 运行时才有页面可跳；`onRun` / `onAppStart` 里的 `ctx.ui.open` 会立即返回
  `{ok=false, message="没有打开的插件页面，无法跳转"}`，不会静默成功。宿主等待页面确认最多 2.5 秒。

### 5.7 通知 — 权限 `notify`

| API | 返回 | 说明 |
|---|---|---|
| `ctx.notify(title, text)` | true | 发一条通知（当前以长 Toast 呈现；标题与正文用 ` · ` 连接） |

### 5.8 `ctx.api` — 宿主数据 API

**浏览历史 — 权限 `storage`**

| API | 返回 |
|---|---|
| `ctx.api.history.list()` | `{ {tid, title, forum, visitedAt, visitedAtText}, … }`（新→旧） |
| `ctx.api.history.remove(tid)` | true |
| `ctx.api.history.clear()` | true |

**评论屏蔽 — 权限 `storage`**

| API | 返回 |
|---|---|
| `ctx.api.filter.list()` | `{ {id, pattern, type="keyword"|"regex", enabled}, … }` |
| `ctx.api.filter.settings()` | `{ master, filterOp }` |
| `ctx.api.filter.add(pattern, type)` | `{ ok, error? }`（保存时校验：空串 / >200 字 / 非法正则 / >50 条） |
| `ctx.api.filter.setEnabled(id, enabled)` | true |
| `ctx.api.filter.remove(id)` | true |
| `ctx.api.filter.setMaster(enabled)` | true |
| `ctx.api.filter.setFilterOp(enabled)` | true |

**帖子缓存 — 权限 `storage`**

| API | 返回 |
|---|---|
| `ctx.api.cache.stats()` | `{ count, bytes, enabled }` |
| `ctx.api.cache.clear()` | true |
| `ctx.api.cache.setEnabled(enabled)` | true |

**帖子 / 搜索 — 权限 `session`**

| API | 返回 |
|---|---|
| `ctx.api.threads.get(tid)` | `{ ok, message, title, forum, truncated, posts = { {floor, author, time, text}, … } }` |
| `ctx.api.threads.list(fid, page)` | `{ ok, message, rows = { {tid, title, author, replies, time}, … }, page, totalPages }` |
| `ctx.api.search(keyword, page)` | 同 `threads.list`；未登录时 `ok=false`，`message` 说明需要登录 |

`threads.get` 的约束：**只读、纯文本**，正文由 `ForumBodyParser.plainText` 拍平（不含 HTML / 图片），
**单次最多 30 楼**、**单楼最多 4 000 字**；被截断时 `truncated = true`。要富文本请用
`ctx.nav.openThread` 打开帖子页，不要自己重写渲染。

**版块 — 权限 `session`**

| API | 返回 |
|---|---|
| `ctx.api.boards.list()` | `{ ok, message, boards = { {fid, name, hidden}, … } }`（用户排序，含隐藏板块） |
| `ctx.api.boards.move(fid, position)` | bool（0 基目标位置；未知 fid 返回 `false`） |
| `ctx.api.boards.setHidden(fid, hidden)` | bool |
| `ctx.api.boards.categories(fid)` | `{ {typeId, name}, … }`（版块的主题分类；`typeId=nil` 是「全部」；无分类为空数组） |

排序语义与「板块管理」页一致（`arrangeForums`）：用户排过的板块按用户顺序，服务器后加的板块留在
服务器位置；隐藏只影响首页宫格与发帖板块选择器，深链仍能进入。

**私信 / 提醒 / 收藏 / 草稿 — 权限 `session`（全部只读）**

| API | 返回 | 说明 |
|---|---|---|
| `ctx.api.messages.list()` | `{ {uid, name, lastMessage, time, unread}, … }` | 私信会话列表；`unread` 目前恒为 `false`（站点列表页不打印未读标记，字段先留好） |
| `ctx.api.messages.conversation(uid)` | `{ {fromMe, sender, time, text}, … }` | 一个会话的气泡，纯文本；**最多 30 条**（保留最新），单条**最多 1 000 字** |
| `ctx.api.notices.list(kind)` | `{ {tid, title, time}, … }` | 提醒；`kind = system`（系统提醒）/ `interactive`（坛友互动）/ `myposts`（我的帖子，也接受 `mypost`）。`tid=0` 表示该行不指向帖子 |
| `ctx.api.favorites.list()` | `{ {tid, title, time}, … }` | 我的收藏；`tid=0` 表示行里没有主题 id |
| `ctx.api.drafts.list()` | `{ {tid, title, forum, time}, … }` | 站点草稿箱；`forum` 是版块名，缺省 `nil` |

> 这些读法都要求登录：游客（站点回登录页）得到**空数组**，并在运行日志里留一行原因。它们不提供写入——
> 发私信 / 收藏 / 存草稿都仍只在 App 自己的页面里做。

**用户资料 / 签到 — 权限 `session`**

| API | 返回 | 说明 |
|---|---|---|
| `ctx.api.profile.get(uid)` | `{uid, name, level, credits, posts, replies, following, followers, signature, message}` | 公开资料页；缺省字段是 **`nil`**（不伪造 0）；`message` 非空表示读取失败（如需要登录） |
| `ctx.api.signin.status()` | `{signedIn, rank, days, message}` | 今日签到状态：`signedIn`=今天是否已签，`rank`=今日排名（未签为 0），`days`=**连续签到**天数，`message`=服务端原文/失败原因 |

> `days` 是「连续签到」；累计签到不在这个形状里。签到动作仍是 `ctx.forum.signIn()`，签到后需要重新读
> `signin.status()` 才能拿到新排名/天数（站点不返回数字，只能重新取页，见规则 28）。

**用户 — 权限 `session`**

| API | 返回 |
|---|---|
| `ctx.api.user.me()` | `{ uid, name, isLoggedIn }`；游客为 `{0, "", false}` |

**MCP 服务 — 权限 `ui`**

| API | 返回 |
|---|---|
| `ctx.api.mcp.status()` | `{ enabled, port, running, message }`（`message` 为绑定失败原因） |
| `ctx.api.mcp.setEnabled(enabled)` | true（只写偏好；socket 由宿主对账） |
| `ctx.api.mcp.setPort(port)` | bool（1024–65535 之外返回 `false`，不写入） |
| `ctx.api.mcp.tools()` | `{ {name, description}, … }`（宿主 MCP 的只读工具目录） |

---

## 6. 错误与超时

| 情况 | 表现 |
|---|---|
| 缺少权限（表形 API） | `{ ok = false, message = "缺少权限 <id>（请在插件详情里授权）" }` |
| 缺少权限（布尔 API） | `false`（`ctx.forum.isLoggedIn`、`ctx.confirm`、`ctx.notify`、`boards.move/setHidden`、`mcp.setPort`）；`ctx.ui.open` 被拒时仍返回表形 `{ok=false,…}` |
| `ctx.ui.open` 的 `page` 非法 / 缺参数 / 没有打开的插件页 / 页面超过 2.5 s 未确认 | `{ ok = false, message = … }`（中文原因）；**不会**发生跳转 |
| 数据 API 未登录或请求失败 | 空数组（`messages/notices/favorites/drafts/categories`）或空对象（`profile.get` 的 `message`、`signin.status` 的 `message` 带原因）；运行日志有一行失败原因 |
| 脚本语法 / 运行时错误 | 页面「插件运行失败」+ 原因；日志里有 ERROR 行；App 不崩 |
| 整段超时 | **10 秒**上限，超时中止并报「脚本执行超过 10 秒，已中止」 |
| `screen` 返回坏表 | 解码失败 → 失败页 + 原因 |
| 没有定义 `screen` | 页面显示单按钮的「无界面」卡片（可直接运行 `onRun`） |

已知限制：LuaJ 没有可用的指令计数钩子，纯 Lua `while true do end` 无法被 10 s 上限打断
（它只占一条 IO 线程，不会卡 UI）。`ctx.confirm` 会阻塞 Lua 线程，用户超过 10 s 才点按超时处理。

---

## 7. 沙箱

每次运行都是**全新 Globals**，以下全局名在执行前被置 `nil`：
`os`、`io`、`package`、`require`、`debug`、`luajava`、`load`、`loadfile`、`loadstring`、`dofile`。
保留 `string`、`table`、`math`（纯 Lua）。脚本不能读写文件、不能起进程、不能加载新代码。
数据一律通过 `ctx` 拿；宿主返回值会按 JSON 形状转换（纯正整数键 = 数组，空表 = 空数组）。

---

## 8. 示例

### 8.1 最小 screen 插件

```lua
-- 显示一条说明 + 一个开关 + 一个按钮
function screen(ctx)
    local signed = ctx.forum.isLoggedIn()
    return {
        title = "示例插件",
        sections = {
            { kind = "text", text = signed and "当前已登录" or "当前是游客" },
            {
                kind = "list",
                rows = {
                    { id = "hello", title = "点我问好", actionId = "hello" },
                },
            },
            {
                kind = "actions",
                buttons = { { id = "signin", label = "每日签到", primary = true } },
            },
            { kind = "note", text = "这个插件需要 session 权限。" },
        },
    }
end

function action(ctx, id, data)
    if id == "hello" then
        ctx.toast("你好，" .. (data.rowId or "朋友"))
    elseif id == "signin" then
        local result = ctx.forum.signIn()
        ctx.toast(result.message or (result.ok and "已签到" or "签到失败"))
    end
end
```

清单：

```json
{
  "id": "demo",
  "name": "示例插件",
  "version": "1.0.0",
  "description": "最小 screen 示例",
  "script": "plugin.lua",
  "permissions": ["session"]
}
```

### 8.2 只有动作的脚本（无界面）

```lua
-- 启动时把上次运行时间写进自己的键值；卡片上只有一个「运行」按钮
function onAppStart(ctx)
    local last = ctx.storage.get("last") or "(从未)"
    ctx.log("上次运行：" .. last)
    ctx.storage.set("last", tostring(os and "n/a" or "now"))
end

function onRun(ctx)
    ctx.log("手动运行一次")
    ctx.toast("已运行")
end
```

> 注意 `os` 在沙箱里是 `nil`，上面那行只是演示**不要**依赖它；时间请由宿主 API 提供。


### 8.3 今日签到 + 打开收藏（导航 + 数据 API）

```lua
-- 需要权限：session（读签到/收藏、签到） + ui（打开页面）

function screen(ctx)
    local status = ctx.api.signin.status()
    local favorites = ctx.api.favorites.list()
    return {
        title = "签到与收藏",
        sections = {
            {
                kind = "text",
                text = status.signedIn
                    and ("今天已签到 · 连续 " .. tostring(status.days) .. " 天 · 今日排名 " .. tostring(status.rank))
                    or "今天还没签到",
            },
            { kind = "text", text = "收藏共 " .. tostring(#favorites) .. " 条" },
            {
                kind = "actions",
                buttons = {
                    { id = "signin", label = "今日签到", primary = true },
                    { id = "favorites", label = "打开收藏" },
                },
            },
            { kind = "note", text = "签到后宿主会重新调用 screen(ctx)，排名与天数会自动刷新。" },
        },
    }
end

function action(ctx, id, data)
    if id == "signin" then
        local result = ctx.forum.signIn()
        ctx.toast(result.message or (result.ok and "已签到" or "签到失败"))
    elseif id == "favorites" then
        local opened = ctx.ui.open("favorites")
        if not opened.ok then
            ctx.toast(opened.message or "打开收藏失败")
        end
    end
end
```

清单：

```json
{
  "id": "daily-signin",
  "name": "签到与收藏",
  "version": "1.0.0",
  "description": "今日签到状态 + 一键打开收藏",
  "script": "plugin.lua",
  "permissions": ["session", "ui"]
}
```

> `#favorites` 是 Lua 的长度运算符，`favorites` 是宿主返回的数组；签到后 `screen(ctx)` 会自动重跑，
> 所以不要在 `action` 里缓存状态。
---

## 9. 仓库结构与 `plugins.json`

插件仓库（默认 `Rune-cn/MTForum-Plugins@main`，可在「设置 → 插件 → 插件仓库」改）的目录约定：

```
packages/
  mcp-server/
    manifest.json      # 单个 manifest（不带 schemaVersion/plugins 也行）
    plugin.lua         # 脚本源码（与 manifest 同目录）
    README.md          # 说明：界面区块、用到的 API 与权限、边界
plugins.json           # 由 CI 生成，App 读取的橱窗清单
```

App 只读 `plugins.json`；`script` 字段必须是**源码本身**（本地安装 / 远程清单都如此）。所以仓库用
GitHub Actions 把每个包的 `plugin.lua` 内联进清单并汇总：

```yaml
# .github/workflows/plugins.yml
name: Build plugins.json
on:
  push:
    branches: [main]
jobs:
  build:
    runs-on: ubuntu-latest
    steps:
      - uses: actions/checkout@v4
      - run: |
          python3 - <<'PY'
          import json, pathlib
          plugins = []
          for manifest_path in sorted(pathlib.Path("packages").glob("*/manifest.json")):
              data = json.loads(manifest_path.read_text(encoding="utf-8"))
              items = data["plugins"] if isinstance(data, dict) else [data]
              for item in items:
                  script = item.get("script", "plugin.lua")
                  item["script"] = (manifest_path.parent / script).read_text(encoding="utf-8")
                  plugins.append(item)
          pathlib.Path("plugins.json").write_text(
              json.dumps({"schemaVersion": 1, "plugins": plugins}, ensure_ascii=False, indent=2),
              encoding="utf-8",
          )
          PY
      - run: |
          git config user.name "github-actions"
          git config user.email "github-actions@users.noreply.github.com"
          git add plugins.json
          git commit -m "chore: rebuild plugins.json" || true
          git push
```

**本地调试**：App 的「本地安装」只读单个 JSON，把 `plugin.lua` 内联到 `script` 字段后导入即可；
装好后从插件卡片打开界面，出错会在页面上显示原因，运行日志在「插件 → 顶栏运行日志」。

---

## 10. 发布检查清单

- [ ] `id` 唯一、稳定、不含空格/斜杠
- [ ] `name` / `description` / `README.md` 都写了
- [ ] 只声明真正用到的权限；缺权限的调用会返回 `{ok=false,…}`
- [ ] `screen(ctx)` 只读、不产生副作用；`action` 才是写操作
- [ ] 危险操作前 `ctx.confirm`
- [ ] 界面只用到 `text/note/list/form/actions`，行内开关走 `toggle`
- [ ] 整个脚本能在 10 s 内跑完（不要写纯 Lua 死循环）
