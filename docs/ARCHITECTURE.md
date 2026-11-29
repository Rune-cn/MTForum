# 代码地图

包根 `io.rune.mt.forum`。

```
app/src/main/java/io/rune/mt/forum/
├── data/
│   ├── forum/                        论坛数据层
│   │   ├── model/
│   │   │   └── ForumSmilies.kt       表情目录（3 组 257 个，生成自站点 JS）
│   │   ├── network/
│   │   │   ├── AcwSignature.kt       acw_sc__v2 签名算法
│   │   │   ├── AcwInterceptor.kt     OkHttp 拦截器：检测挑战页 → 签名 → 重放
│   │   │   ├── ForumCookieJar.kt     内存 Cookie（= 会话，按 host 下发）
│   │   │   ├── ForumUrls.kt          URL 绝对化 + 占位/非导航 scheme 过滤 + CDN→站点兜底
│   │   │   ├── ForumHttpClient.kt    GET/POST，强制移动 UA，切 IO 调度器
│   │   │   └── ForumHtmlParser.kt    jsoup 解析：版块/列表/帖子/楼层/分页/缩略图
│   │   └── repository/
│   │       ├── ForumRepositoryImpl.kt   仓库实现（每方法 withContext(IO)）
│   │       ├── ForumDraftServiceImpl.kt 服务器草稿（`save=1` 存、`save` 空发表、`delete=1` 删）
│   │       ├── ForumDraftRepositoryImpl.kt  本机草稿兜底（DataStore `forum_drafts`，上限 20 条）
│   │       ├── CommentFilterRepositoryImpl.kt  评论屏蔽规则（settings DataStore `thread_comment_filter_v1`，一份 JSON）
│   │       ├── ForumBoardPreferencesRepositoryImpl.kt  板块顺序/隐藏（settings DataStore `forum_board_prefs_v1`，一份 JSON）
│   │       ├── ForumSessionStore.kt     DataStore 持久化 Cookie
│   │       └── ForumPasswordAuthenticator.kt  账号密码登录
│   ├── image/
│   │   └── ForumImageHostClient.kt    MT 图床 `img.binmt.cc`：GET 令牌 → POST 上传，
│   │                                  419 刷新重试一次，独立 client + 独立 CookieJar（不发论坛 Cookie）
│   ├── settings/                     设置项仓库
│   ├── mcp/                          应用内 MCP 服务（只读，回环）
│   │   ├── McpJsonRpcDispatcher.kt   JSON-RPC 2.0 分发（纯函数，无 socket；4 个只读工具）
│   │   ├── McpHttpServer.kt          ServerSocket HTTP/1.1（仅 127.0.0.1；POST /mcp；GET 405）
│   │   ├── McpRequestThrottle.kt     120 请求/分钟滑动窗口（429）
│   │   ├── McpLimits.kt              64KB body / 16KB 头 / 4k 单楼 / 48k 单结果
│   │   └── McpServerControllerImpl.kt  观察设置流 → 启动/停止/重绑 socket
│   ├── plugin/                       插件宿主（Lua 脚本 + 声明式 UI）
│   │   ├── PluginRunner.kt            Lua 沙箱：只暴露 ctx；nil 掉 os/io/package/require/debug/luajava；
│   │   │                             10s 上限；ctx = log/toast/storage/forum/imageHost/http/api/nav/confirm；
│   │   │                             screen(ctx) 的表转 JSON 再 decode 成 ScreenSpec（见 HANDOVER §37）
│   │   ├── PluginRepositoryImpl.kt    远程 plugins.json（15s callTimeout）+ 安装态/仓库配置/运行记录
│   │   │                              （settings DataStore：plugin_installed_v1 / plugin_repository_v1 / plugin_runtime_v1）
│   │   ├── PluginUiApiImpl.kt         宿主数据 API：history / filter / cache 三个适配器（无新存储）
│   │   ├── PluginScriptStorage.kt     每插件独立 KV（SharedPreferences plugin_storage）
│   │   └── PluginUiBridge.kt          ctx.nav / ctx.confirm 的通道（PluginScreenPage 订阅）
│   └── updater/                      更新检查（指向本仓库 Releases）
│       ├── OnlineUpdateRepositoryImpl.kt   HTTP + 缓存 + `checkState`（Idle/Checking/Settled）生命周期
│       ├── UpdateCheckEngine.kt            纯决策管线：策略 → feed → 选 asset → 版本比较 → 确定结果
│       └── UpdateEnvironment.kt            构建事实（debug/渠道/当前版本/deadline/apiBaseUrl）
├── domain/
│   ├── forum/
│   │   ├── model/                    Forum / ForumThread / ForumPost / ForumUser / ForumSession / ForumDraft
│   │   │                             / ForumImageHost（图床结果、网关接口、格式与上传文件名策略）
│   │   │                             / CommentFilter（规则/设置/错误/上限）、ForumBoardPreferences（含 arrangeForums 合并规则）
│   │   │   ├── filter/CommentFilterMatcher.kt 规则编译一次、按纯文本匹配（关键词/正则，忽略大小写）
│   │   └── repository/               ForumRepository.kt / ForumDraftRepository.kt（含 ForumDraftService）
│   │                                 / CommentFilterRepository.kt / ForumBoardPreferencesRepository.kt
│   ├── settings/                     偏好模型与用例
│   ├── mcp/                          McpEndpoint / McpServerController / McpToolCatalog（设置页共用）
│   ├── plugin/                       PluginManifest / PluginPackage / InstalledPlugin / PluginRepository
│   │                                 / PluginRepositoryConfig / PluginRunResult / PluginRunRecord
│   ├── plugui/                       ScreenSpec / Section(text|note|list|form|actions) / Row / RowToggle
│   │                                 / Field / Button；PluginUiApi（ctx.api 的数据契约）
│   └── updater/
├── di/
│   ├── ForumModule.kt                论坛 Koin 模块
│   ├── McpModule.kt                  应用内 MCP 服务（dispatcher / controller / body formatter）
│   ├── ViewModelModule.kt            所有 VM 注册
│   └── init/app_modules.kt           模块汇总
├── core/
│   ├── image/ForumImageLoader.kt     Coil 配置（CDN：UA+Referer；站点附件：会话 Cookie+acw；coil-gif；
│   │                                  组件全显式注册 + serviceLoaderEnabled(false)，debug/release 一致）
│   │   ForumThreadImageStore.kt      缓存此帖的图片：按 URL 的 SHA-1 存 filesDir/thread_cache/images，
│   │                                  512MB 预算、最旧先清；ThreadImageFiles.model(url) 让渲染优先给本地文件
│   ├── crash/ · i18n/ · device/ · env/ · reflection/
├── ui/
│   ├── navigation/
│   │   ├── Routes.kt                 Main / About / Theme / Mcp / Plugins / PluginScreen / ThreadCache / Login
│   │   │                             / ForumList / ForumThread / PrivateConversation / NewThread
│   │   │                             / Favorites / Drafts（旧的 builtin 页面路由保留，但不再从插件进入）
│   │   └── AppNavContainer.kt        NavDisplay + entry 注册
│   ├── page/
│   │   ├── forum/                    论坛页面层
│   │   │   ├── ForumHomePage.kt      版块宫格 + Top-10 热度榜
│   │   │   ├── ForumListPage.kt      版块列表 + 标签 + 缩略图（顶栏「发帖」入口）
│   │   │   ├── ForumThreadPage.kt    楼层 + 悬浮回复 + 楼层内引用 + 图片放大
│   │   │   ├── ForumGuidePage.kt     导读（全量 + 分页）
│   │   │   ├── ForumMessagesPage.kt  私信会话列表
│   │   │   ├── ForumConversationPage.kt  私信会话（气泡 + 回复框）
│   │   │   ├── ForumMessagesViewModel.kt 私信列表/会话状态
│   │   │   ├── NewThreadPage.kt      发新帖 / 编辑站点草稿（标题/正文/图片附件/保存草稿）
│   │   │   ├── NewThreadViewModel.kt 发帖表单、站点草稿保存、发表与删除
│   │   │   ├── ForumDraftsPage.kt    草稿列表（`filter=save`，下拉刷新/翻页/删除）
│   │   │   ├── ForumDraftsViewModel.kt 草稿列表状态与删除
│   │   │   ├── ForumImageViewer.kt   全屏图片查看（双指缩放/拖动）
│   │   │   ├── ForumHtmlText.kt      正文渲染组件 + 块模型（段落/标题/代码/引用/列表/表格/附件）
│   │   │   ├── ForumBodyParser.kt    正文 HTML → 块列表（dom 选择器只在此处；代码块不拍平）
│   │   │   ├── ForumAvatar.kt        统一头像组件
│   │   │   ├── ForumSignInSheet.kt   首页顶栏「每日签到」底部面板（OS4 玻璃/OS3 窗口，规则 8）
│   │   │   ├── ForumSignInCard.kt    签到面板内容（排名/连续/累计 + 签到按钮 + 游客登录提示）
│   │   │   ├── ForumSignInViewModel.kt 签到页状态 + 签到结果（CDATA 文案）
│   │   │   ├── ForumViewModel.kt     VM + 各页面 State（含 threadDisplay 评论过滤 + homeBoards 板块排序
│   │   │   │                          + 帖子缓存的写入/失败回退 cachedAt）
│   │   │   ├── ForumThreadCache.kt   帖子缓存：filesDir/thread_cache/<tid>.json + index.json（开关 + LRU，上限 200；
│   │   │   │                          缓存此帖时一个文档装下全部页，pages/images 记录页数与图数）
│   │   │   ├── ForumThreadCachePage.kt / ViewModel  帖子缓存原生页（占用/条目数/开关/清空；保留，不再从插件进入）
│   │   │   ├── ForumCommentFilterViewModel.kt  评论屏蔽设置页 VM
│   │   │   ├── ForumBoardSettingsViewModel.kt  板块顺序/隐藏设置页 VM
│   │   │   ├── ReplyComposer.kt      回复底部面板（与签到共用 `MiuixBottomSheet`，引用 + 表情，无草稿）
│   │   │   ├── SmileyPicker.kt       表情选择器
│   │   │   ├── ForumGuidePage.kt     导读五视图（最新/热门/精华/回复/抢沙发）
│   │   │   └── ThreadActions.kt      顶栏溢出按钮 + 页面根部 OS4 玻璃菜单（收藏/顶/关注/复制/分享）＋返回关菜单
│   │   ├── login/                    登录页 / VM / 状态
│   │   ├── main/forum/               论坛 VM 与 State（旧位置，保留兼容）
│   │   ├── miuix/
│   │   │   ├── settings/             设置页（账号区块、主题入口、关于、插件入口）
│   │   │   │                          + ForumPluginPage/ViewModel（插件卡片：开关/打开(icon)/卸载(icon)/仓库）
│   │   │   │                          + ForumCommentFilterPage / ForumBoardSettingsPage（旧页保留）
│   │   │   └── widgets/              共享组件（页面脚手架、顶栏、滚动条、分组卡片、底部面板 `MiuixBottomSheet` 等）
│   │   ├── plugin/                  声明式插件界面
│   │   │   ├── PluginScreenPage.kt   渲染 ScreenSpec（Miuix：卡片/开关/表单/动作，分组卡片）
│   │   │   └── PluginScreenViewModel.kt  screen(ctx) → 渲染；action(ctx,…) → 重新 screen()
│   │   └── theme/ · library/ · animation/
└── App.kt
```

## 数据流

```
ForumHttpClient（IO 线程）
   ↓ HTML
ForumHtmlParser（jsoup）
   ↓ 领域模型
ForumRepositoryImpl ── ForumCookieJar / ForumSessionStore
   ↓ StateFlow
ForumViewModel
   ↓
Compose 页面（Miuix 组件，OS3/OS4 自适应）
```

## 关键约束

1. **契约层单点定义**：`domain/forum/**` + `data/forum/repository/ForumRepositoryImpl.kt`。UI 只消费 `ForumRepository`。
2. **反爬不可绕过**：所有请求必须经 `ForumHttpClient`（挂着 `AcwInterceptor`）。
3. **DOM 选择器集中**：只在 `ForumHtmlParser`，改动必须有测试样本支撑。
4. **线程**：阻塞调用必须在 `Dispatchers.IO`（`MainThreadSafetyTest` 守卫）。
5. **Miuix 双风格**：页面用 `MiuixPageScaffold` + `rememberMiuixPageChrome()`；
   顶栏图标用 `MiuixTopBarIconButton`；弹窗按 `AppTheme.useMiuixOs4` 分支。
6. **OS4 `GlassPopup` 是内联 overlay**：必须组合在页面根 `BoxScope(fillMaxSize)`，
   放在顶栏/单元格里会被 host 钳制而错位（见 HANDOVER §12.1）。
7. **图片两条路**：CDN 静态图裸请求即可；站点 `mod=image`/`mod=attachment` 必须走带
   `ForumCookieJar` + `AcwInterceptor` 的图片客户端；URL 统一经 `ForumUrls` 规范化。
8. **无模拟器的 UI 验证**：Robolectric + Compose 截图（`ThreadActionsPopupLayoutTest`、
   `ForumImageScreenshotTest`、`Os4PredictiveBackScreenshotTest`）；截图前需
   `LocalSquircleEnabled provides false` 绕开 AGSL。
9. **预测式返回只有一条实现**：OS4 卡片动效在 `MiuixOs4NavTransition.kt`，由
   `appNavTransition(useMiuixOs4=…)` 选择；`NavDisplayEffects`（圆角/压暗）由 `AppNavContainer` 统一给。
   entry 内**不得**注册常驻 `BackHandler`/`PredictiveBackHandler`（会抢走 NavDisplay 的手势驱动）。
   唯一例外：菜单展开时的 `ThreadActionsBackHandler`（miuix `PredictiveBackHandler`，组合在
   `ThreadActionsGlassMenu` 之后，`enabled = expanded`）。
10. **首页榜单与导读都是站点数据源**：热帖排行解析 `forum.php` 的 `comiis_mh_txtlist_phb`
   （站点顺序，不重排）；导读走 `ForumUrls.guidePath(view, page)`，五个 view 共用列表解析器。
   **首页不只是 Top-10**：榜单是站点 top-10，永远只有 10 条，所以 `ForumHomePage` 在它下面还要渲染
   可分页的「最新主题」流（同样走 `getGuidePage(ForumGuideView.Latest, page)`，服务端顺序 + 真实
   `div.pg`），否则主页的帖子就"永远显示不完整"（HANDOVER §20.3.1）。
11. **深链只有一个入口**：`ForumDeepLink.forumDeepLinkFrom(Uri)` + `ForumDeepLinkState`
   一次性 hand-off；Manifest filter 与 `onNewIntent` 不另写解析。**首页深链**
   （`https://bbs.binmt.cc/forum.php` 无 `mod`/`mod=index`、`mtforum://home`）解析成 `Route.Main`：
   `AppNavContainer` 先用 `SettingsSharedViewModel.requestMainPage(MAIN_PAGE_FORUM)` 请求论坛页签，
   `Navigator.navigateToDeepLink(Route.Main)` 折叠为 `[Main]`（不压重复 Main）；shell 初始页由
   `resolveInitialMainPageIndex(last, requested, count)` 结合 `lastMainPageIndex` 与一次性请求解析，
   `MiuixNavWrapper` 用 `animateToPage` + `consumeMainPageRequest()` 兑现。
12. **会员页必须先判登录**：搜索（`search.php`）、提醒（`do=notice`）、个人资料（`do=profile`）、
   收藏（`do=favorite`）都只对登录态可见，匿名会 302 到登录页。仓库层用
   `ForumLoginRequiredException`（或 `isLoginRequired()`）抛/判，UI 显示登录卡片，不发“空结果”。
13. **搜索结果行的 fid 来自行内链接**：`parseThreadRow(li, fid = null)` 从每行自己的
   `forum-<fid>-1.html` 取 fid；版块列表则沿用请求的 fid。搜索 POST 必须先取 `formhash`，
   再按 `searchid` + `kw` 翻页。
14. **版块宫格必须是全量**：`getHome()` 一次调用内并发取 `forum.php`（宫格 + 热帖榜）与
   `forum.php?forumlist=1`（全量、含分组），`parseForums` 合并三处并按 fid 去重、
   **保持站点顺序**；`em` 数字是「今日 N」，记 `Forum.todayCount`。
15. **主题分类走 `filter=typeid`**：`ForumThreadPage.categories` 由
   `#forumlist_time_li` 解析（首项「全部」= `forum-<fid>-1.html`），
   `getThreads(fid, page, typeId)` 拼接筛选；UI 用 `TabRow`，无分类的版块不显示。
16. **置顶公告没有 byline**：站点公告条只输出标题。不要用空作者渲染问号头像：
   `ForumViewModel.enrichNoticeAuthors()` 按 tid 补抓线程页 OP，失败时卡片显示置顶图钉。
17. **OS4 菜单玻璃采样页面内容层，绝不能用页面 backdrop**：`ForumThreadPage` 把
   `chrome.backdrop`（`rememberMiuixPageChrome`，录制在页面根 `Box` 内的内容子树）传给
   `ThreadActionsGlassMenu`，经 `threadMenuBackdrop(chrome, page)` 决策（`SafeMode.blurDisabled`
   时传 `null`，走 opaque 兜底）；内联 `GlassPopup` 组合在该录制子树**之外**，故不成环。
   `pageBackdrop` 由 app 级 host 录制在整棵导航树外，而 `GlassPopup` 就在同一棵树里 →
   采样它就是 RenderNode 自环（hwui 渲染线程 `computeTransformImpl` 栈溢出，HANDOVER §11 / §15.8）。
   改这里要一起验证预测返回（组合顺序不变）。
18. **私信/输入框的 IME inset 不要叠加**：用
   `WindowInsets.navigationBars.union(WindowInsets.ime)` 一次性取较大底边距，
   并把 composer 实测高度加进列表底部 padding。
19. **顶栏只采样“页面内容层”，且经 `barBackdrop()` 单点过滤**：`chrome.backdrop`
   由 `MiuixPageChrome.contentBackdropModifier` 录在滚动容器上（不含顶栏），
   `MiuixTopAppBar` 的三个分支（OS4 渐进模糊 / OS4 玻璃 / OS3 `miuixBlurEffect`）都只读
   `barBackdrop(backdrop, pageBackdrop)`；宿主层 `MiuixComponentScope.pageBackdrop`
   包含顶栏自身，被该函数拒绝后降级为不透明顶栏。这条与第 17 条是同一个不变量
   （HANDOVER §11 / §15.9 / §17.2）。
20. **长列表带滚动条覆盖层**：`MiuixPageScaffold` 已内置 `MiuixPageScrollBar`；
   自带 `Scaffold` 的页面（帖子/版块/提醒，因为要包 `PullToRefresh`）必须把
   `MiuixPageScrollBar` 作为列表的**兄弟**放进同一个 `Box`，并把列表的 `contentPadding`
   与 `chrome.scrollBehavior` 一起传进去（HANDOVER §17.3）。
21. **分组卡片用 `miuixGroupedItems`**：连续行要画成一张 Miuix 卡片时（首页榜单、设置分组），
   用 `MiuixGroupedCards.kt`（`MiuixCardSegment` / `LazyListScope.miuixGroupedItems`），
   圆角取 `CardDefaults.CornerRadius`，不要各自 `clip(RoundedCornerShape(...))`
   （HANDOVER §17.4）。
22. **本机定制设置（评论屏蔽 / 板块顺序）存现有 settings DataStore**：`thread_comment_filter_v1`
   （`CommentFilterSettings`，保存时校验、读盘容忍坏规则）与 `forum_board_prefs_v1`
   （`orderedFids`+`hiddenFids`）。规则用 `CommentFilterMatcher` **编译一次**，过滤只在
   `ForumViewModel.threadDisplay` 做（纯文本按 pid 缓存，不在 item 循环里重算）；板块合并规则是
   纯函数 `arrangeForums`（新板块保留服务器 slot）。详见 HANDOVER §27 / AGENTS 规则 37。
