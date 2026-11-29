# AGENTS.md

面向 AI 编码代理的仓库指引。

## 用途

本文件定义在 **MT论坛 客户端**（`io.rune.mt.forum`，bbs.binmt.cc 第三方客户端）上工作时
必须遵守的规则：改动放哪里、哪些约束不能破坏、怎么自证完成。

窄任务做最小改动；大功能或跨文件重构先列计划再动手。

## 关键事实

- 包名 `io.rune.mt.forum`；应用名 `MT论坛`；主题 `Theme.MTForum`
- 只有 `:app` 与 `:baselineprofile` 两个 Gradle 模块
- 构建插件统一 `mtforum.*`（**catalog key 名仍是 `miuixexample-*`，勿改**）
- UI 只用 **Miuix** 家族，OS3/OS4 双风格由 `AppTheme.useMiuixOs4` 切换
- 语言包仅 `values/`(en) + `values-zh-rCN` + `values-zh-rTW`
- 应用始终可写文件日志（不随构建类型门控）

## 项目布局

- `data/forum/` — 反爬、Cookie、HTTP（含 multipart）、HTML 解析、表情目录、仓库
- `domain/forum/` — 领域模型与仓库接口（含 `ForumMessaging.kt`：私信/收藏/发帖模型）
- `domain/plugin/` + `domain/plugui/` + `data/plugin/` — 插件模型、Lua 宿主、声明式 UI 规格、宿主数据 API、远程清单与安装态（见规则 41）
- `ui/page/forum/` — 首页/列表/帖子/导读/私信/发帖、正文渲染、回复、表情选择、图片查看
- `ui/page/login/` — 登录
- `ui/page/miuix/` — 设置、主题、关于、共享组件
- `docs/` — 交接、逆向规格（§12–§17 是私信/收藏/关注/顶/发帖/重登）、架构、构建环境

## 构建与验证

```bash
bash tools/build.sh                               # 冒烟构建
bash tools/build.sh :app:testStableDebugUnitTest   # 必跑
bash tools/build.sh :app:lintVitalStableRelease    # 改字符串后必跑
```

- 改 Kotlin/XML 后**必须**跑 `:app:compileStableDebugKotlin`
- 改解析器后**必须**跑单元测试（改解析器须同步 `app/src/test/resources/forum/` 样本）
- **看 UI 不用真机/模拟器**（本机跑不了模拟器）：用 Robolectric 截图测试
  `ThreadActionsPopupLayoutTest`（OS4 菜单锚定）与 `ForumImageScreenshotTest`（卡片/正文图片渲染），
  产物落 `app/build/ui-screenshots/`；截图前要 `LocalSquircleEnabled provides false`，
  否则 miuix squircle 的 AGSL 在 Robolectric 下编译失败
- **Kotlin 文件头用 `//` 而非 `#`**：`# SPDX-License-Identifier:` 会被当成非法令牌，整个文件编译失败
- **不要用 PowerShell 的 `Set-Content -Encoding UTF8` 改写含中文的 Kotlin/XML**：
   本机 PowerShell 5 会写成 GBK/加 BOM 并破坏全角标点，请用编辑器工具改
- **如实报告**跑了什么、结果如何

## 铁律（易踩坑）

1. **不许绕过 `ForumHttpClient`**：只有它挂 `AcwInterceptor`，直连 OkHttp 只会拿到 JS 挑战页。
2. **suspend 不等于切线程**：阻塞调用（`execute()`、jsoup）必须包 `withContext(Dispatchers.IO)`。
   违反会被 `MainThreadSafetyTest` 抓出，并会在真机上抛 `NetworkOnMainThreadException`。
3. **DOM 选择器只在 `ForumHtmlParser`**；改动须同步更新
   `app/src/test/resources/forum/` 样本与断言。
4. **文档同步铁律**：每次代码修改都要同步更新对应 MD
   （`docs/HANDOVER_CN.md`、`docs/ARCHITECTURE.md`、本文件、`README.md`、`docs/README_CN.md`）。
5. **字符串三语同步**：删键必须三处一起删，否则 `lintVital` 报 `ExtraTranslation` 致命错误。
6. **头像用 `ForumAvatar`**：不要各自判断 `noavatar` 换字母（列表和帖子内曾因此不一致）。
7. **顶栏图标用 `MiuixTopBarIconButton`**：它按风格分支，直接 `IconButton` 在 OS4 下样式错。
8. **弹窗按风格分支**：OS4 → `GlassPopup` / `GlassIconDropdownMenu`；OS3 → `WindowListPopup`。
   **底部面板同理**：OS4 → `GlassBottomSheet`（内联，渲染进根 `Miuix Scaffold` 的 dialog 层，
   因此宿主 `MiuixComponentHost` 必须在；`backdrop` 传页面内容层或 `null`），
   OS3 → `WindowBottomSheet`（真实窗口）。**回复面板与签到面板共用同一个 sheet 实现**：
   统一走 `ui/page/miuix/widgets/MiuixBottomSheet`（标题头 + 关闭动作 + 相同内边距/圆角/手势，
   风格分支只在该助手里），别各写一套。实例见 `ForumSignInSheet`、`ReplyComposer`、
   `AttachmentChoiceSheet`。

   **模态对话框同理，统一走 `MiuixStyleDialog`**（OS4 `GlassDialog` / OS3 `WindowDialog`）。
   直接 `WindowDialog` 在 OS4 下就是 OS3 泄漏；`MiuixConfirmDialog`、`MiuixBlockingLoadingDialog`、
   `DraftRestoreDialog`、`LoginRequiredDialog`、更新检查对话框都已改走该助手。
   **判断一个文件是否泄漏用 `MiuixStyleGuardTest`**：同文件必须出现
   `AppTheme.useMiuixOs4` / `MiuixComponentScope` / `useOs4` 守卫；OS4-only 玻璃包装器
   自身（`MiuixGlassNavigationBar`）是唯一白名单。新增 `Glass*`/`Window*` 用法后先跑它。
9. **不要条件化 `MiuixComponentHost`**：`SubcomposeLayout` 同帧销毁会崩溃。
10. **禁止日志打印 Cookie 明文**，只可打 uid / isLoggedIn。
11. **提交**：Conventional Commits；主体 ≤72 字符；不加 AI 署名或 Co-authored-by。
12. **OS4 `GlassPopup` 必须放页面根 `BoxScope`**：它是内联 overlay（`fillMaxSize` 遮罩 +
    按窗口坐标 place 面板），放进顶栏 actions/小容器会被 host 钳制 → 真机表现为「菜单错位」，
    且全屏遮罩失效。状态用 `ThreadActionsState` 提升，菜单组件放根 Box。
13. **图片必须走 `buildForumImageLoader` + `ForumUrls`**：站点图床/附件
    （`forum.php?mod=image`、`mod=attachment`）匿名请求只会拿到 200 + acw 挑战页（text/html），
    必须复用 `ForumCookieJar` + `AcwInterceptor`；URL 统一 `ForumUrls.absolute()` 绝对化，
    `javascript:`/`file:`/`data:` 一律当无图处理，不要直接把原始 `src` 属性丢给 Coil。
    **正文图片的懒加载属性优先**：`comiis_loadimages → file → zoomfile → data-src` 才是真实地址，
    `src` 往往是 `none.png`/`imageloading.gif` 占位。
14. **Cookie 只按 host 下发**：`ForumCookieJar.loadForRequest` 用 `Cookie.matches(url)` 过滤，
    禁止把 `cQWy_2132_auth` 发给 `cdn/icdn/oos` 等 CDN。
15. **预测式返回只有一条实现路径**：页面动效在
    `ui/animation/predictiveback/MiuixOs4NavTransition.kt`，`appNavTransition(…, useMiuixOs4=…)`
    选择，圆角/压暗在 `AppNavContainer` 的 `NavDisplayEffects` 统一给。**entry 内禁止**注册
    常驻 `BackHandler`/`PredictiveBackHandler`（会抢走 NavDisplay 的手势驱动，表现为没有跟手预览）；
    另一处同类例外是**灯箱**：`ForumImageViewer` 的 `PredictiveBackHandler` 注册在 Dialog 内部、
    只在图片打开时存在（进度 → `imageViewerDismissVisuals`，缩小+淡出，提交才关闭）。
    唯一例外是菜单展开时的 `ThreadActionsBackHandler`：必须是 miuix
    `PredictiveBackHandler(enabled = expanded)`，组合在 `ThreadActionsGlassMenu` **之后**
    （最近组合的 enabled 处理器优先），进度写进 `ThreadActionsState.dismissProgress` 预览关闭。
16. **首页榜单 / 导读必须用站点数据**：热帖排行解析 `forum.php` 的
    `div.comiis_mh_txtlist_phb`（文档顺序 + `em` 名次 + `a[title]`），**禁止客户端重排**；
    导读走 `ForumUrls.guidePath(view, page)`（`newthread|hot|digest|new|sofa`），不要手拼 URL。
    **服务器有序的列表禁止客户端截断**（`.take(n)` / `subList` / 固定 `TOP_N` / 解析时 cap）；
    榜单本身是站点 top-10，所以**首页必须另有一条可分页的「最新主题」流**
    （`getGuidePage(ForumGuideView.Latest, page)` + `ForumPagingFooter` + `ForumAppendEffect`），
    否则「主页的帖子显示不完整」会反复出现（HANDOVER §20.3.1）。分页列表一律要
    **滚动到底自动追加 + footer「加载第 N 页」手动入口** 两条路，append 必须单请求守卫 + tid 去重。
17. **深链只有一个入口**：外部 URL 一律经 `ui/navigation/ForumDeepLink.kt` 的
    `forumDeepLinkFrom(Uri)` 解析；Manifest 的 intent-filter 与 Activity 的 `onNewIntent`
    都只调用它，不要再写第二套 intent 解析。
    **首页深链也是深链**：`https://bbs.binmt.cc/forum.php`（无 `mod` 或 `mod=index`）与
    `mtforum://home` 解析成 `Route.Main`；`AppNavContainer` 收到它时先
    `sharedViewModel.requestMainPage(MAIN_PAGE_FORUM)` 再导航（否则只会回到上次的页签，
    `lastMainPageIndex` 会把它还原成消息/设置）；`Navigator.navigateToDeepLink(Route.Main)` 折叠成
    `[Main]`，**不要**压出重复的 `Main`。shell 的第一页由
    `resolveInitialMainPageIndex(last, requested, count)` 决定，`MiuixNavWrapper` 用
    `mainPagerState.animateToPage` 兑现请求并 `consumeMainPageRequest()` 一次性清除。
18. **会员页先判登录**：搜索 / 提醒 / 个人资料 / 收藏 / 草稿只对登录态可见（匿名 302 登录页）。
    仓库抛 `ForumLoginRequiredException` 或先用 `ForumHtmlParser.isLoginRequired()` 判，
    UI 显示登录卡片 + 跳 `Route.Login`，**不要**把登录页解析成“空结果”。
    **设置页「论坛」分组只留「我的收藏」+「草稿」两行**（`Route.Favorites` / `Route.Drafts`—
    两者都是登录账号自己的论坛数据，放在这里最直觉）；**提醒不进顶栏**——系统提醒 / 坛友互动 /
    我的帖子三个分类在底栏「消息」页里用 `TabRow` 与「私信」并列（`ForumMessagesPage`），首页顶栏
    只留「搜索放大镜 / 发帖 / 签到」三个动作。
    **搜索入口只有一个**：首页顶栏放大镜（`ForumSearchOverlay`，OS4 `GlassSearchOverlay` /
    OS3 自绘面板）；版块列表 / 帖子页 / 设置页都**不要**再放搜索图标或搜索卡片
    （`ForumListPage` 顶栏的搜索图标已删除，宫格上方的搜索卡片也已删除）。覆盖层的
    「搜索 “关键词”」确认行、最近搜索行与 OS3 的输入法搜索键必须走**同一个**提交函数：trim →
    记录历史 → `onSubmit` → `Route.ForumSearch(keyword)`，绝不允许提交空串。最近搜索由
    `ForumSearchHistoryRepository`（DataStore `forum_search_history`，上限 10 条、忽略大小写
    去重、可清除）保存。`ForumSearchPage` 收到带关键词的路由要**立即**执行搜索（不再要求用户再按一次「搜索」）。结果页
    **不放常驻输入框**：关键词只以只读形式出现在顶栏标题（`forum_search_submit_format`），
    原地改词靠顶栏放大镜把**同一个** `ForumSearchOverlay` 就地打开，提交回灌本页 ViewModel
    （不再 push 新路由）；空关键词路由显示起始卡片而不是空白页（`ForumSearchViewModel.prepare`）。
    **每日签到从首页顶栏最右侧的 `Tasks` 图标进**（`ForumSignInSheet` 底部面板，OS4 玻璃/OS3
    窗口；面板内容 `ForumSignInCard`，游客仍是登录卡片），签到**不进**设置页；
    我的主页从账号卡片点头像/昵称进（`AccountSection` 的 `onOpenProfile`），不要再往设置页
    的「论坛」分组加回 Notices / UserProfile 行。发帖页顶栏**不另设**草稿入口（避免重复）。
19. **搜索是 POST 流程**：`search.php?mod=forum&mobile=2` 先取 `formhash`，POST
    `srchtxt+searchsubmit=yes` 得 `searchid`，翻页必须保留 `searchid` 与 `kw`；
    结果行 fid 取自每行 `forum-<fid>-1.html`（`parseThreadRow(li, fid = null)`）。
20. **版块宫格必须全量**：`getHome()` 同时取 `forum.php` 与 `forum.php?forumlist=1`，
    `parseForums` 合并宫格/全量/快捷发帖三处并按 fid 去重、保持站点顺序；
    `em` 数字是「今日 N」（`Forum.todayCount`），不是主题数。
21. **主题分类走 `filter=typeid`**：`#forumlist_time_li` 解析成 `ForumCategory`，
    `getThreads(fid, page, typeId)` 拼接筛选，UI 用 `TabRow`，无分类版块不显示。
22. **置顶公告的 byline 要补**：公告条只有标题，`ForumViewModel.enrichNoticeAuthors()`
    按 tid 补抓线程页 OP；未解析到时卡片显示置顶图钉，**不要**渲染空作者问号头像。
23. **OS4 菜单玻璃采样页面内容层，绝不能用页面 backdrop**：`ForumThreadPage` 把
    `chrome.backdrop`（录制在页面根 `Box` 内的内容子树）传给 `ThreadActionsGlassMenu`，
    经 `threadMenuBackdrop(chrome, page)` 决策（`SafeMode.blurDisabled` 时传 `null`，走
    opaque 兜底）；内联 `GlassPopup` 在该录制子树**之外**，不会成环。`pageBackdrop` 的录制
    范围包含内联 `GlassPopup` 自身 → RenderNode 自环 → Android 16 渲染线程栈溢出
    （`computeTransformImpl`；见 HANDOVER §11 / §15.8）。改这里要一起验证预测返回
    （组合顺序不变）。
24. **IME inset 不要叠加**：用 `navigationBars.union(ime)` 一次性取较大底边距；
    输入框高度要计入列表底部 padding。
25. **正文渲染只在 `ForumBodyParser`/`ForumHtmlText`**：帖子正文从 HTML 到块的逻辑就放这两处
    （正文 DOM 选择器不留散到别处；`ForumHtmlParser` 只负责页面抓取与楼层切分）。**代码块
    `div.comiis_blockcode` 绝不能被拍平成段落**——每个 `<li>` 是一行、行内还可能有 `<br>`/
    `&nbsp;` 缩进，必须整块取出行并保持等宽与对齐；标题（`font[size]`）、引用、表格、附件、
    `hr`、`i.pstatus`、`div.comiis_modact` 同理各自成块。真实正文是 HTML，切勿对其跑 BBCode
    正则转换（代码里合法含 `[b]` 等字面量）。

    **行内链接必须可点**：`<a href>` 不能只上色，必须挂 `LinkAnnotation.Url`。注意
    `normalize()`/引用截断会重建 AnnotatedString，**重建时必须重映射 link 注解**，否则链接
    静默退回不可点（正文段落全走 `normalize()`，漏一次就全站失效）。

    **span/链接偏移必须按真实变换重映射，不能只减一个 delta**：`normalize()` 折叠模板空白时，
    内部的换行+缩进、连续空格都会让**后面所有** offset 左移。只补 `leadingTrim` 会把
    `link`/颜色/下划线画到相邻字符上（真机反馈「有些 bbcode 蓝色解析错位置了」）。重建时边折叠
    边记 `raw → new` 的索引映射，用映射重算 `spanStyles`/`paragraphStyles`/`LinkAnnotation`
    的 start/end；任何新的“先改写文本再重建 AnnotatedString”路径同理。

    **纯图片的列表是相册，不是 bullet list**：`ul.comiis_img_list`（以及任何“只有图片、没有
    文字”的 `ul`/`ol`）要把每个 `<img>` 按文档顺序发成 `Picture` 块，绝不能走
    `BulletList`——`collectListItems` 只收文字，`ul` 又是块标签，图片会整块消失（真机反馈
    「图片完全不显示」，样本 `album_images_177269.html`）。文字+图片混排的列表保留文字行，
    图片按文档顺序**跟在列表之后**；只有图片的 `li` 不产生空 bullet。真实列表仍是 `BulletList`。

    **表格列宽必须按内容加权，禁止等宽**：`<table>` 不能给每个单元格同一个 weight——5 列表格里
    只要有一列是长散文，均分就会把短列压到一字一行、URL 断行（真机反馈「表格方面显示不行」，
    样本 `rich_156696.html`，见 HANDOVER §3.5）。列宽由 `ForumHtmlText.kt` 的
    `tableColumnWeights()` 按每列最长单元格字数算（短列有下限、长列取剩余、全列皆长则回退等
    weight），整表过宽时在卡片内 `horizontalScroll`；表头靠「整行 `<strong>`」识别，单元格
    `<div align>`/`<td align>`/`text-align` 要生效（文本需 `fillMaxWidth()`）。

    **附件必须给「下载 or 浏览器」选择**：附件卡的点击只能弹选择面板
    （`AttachmentChoiceSheet`），不能直接把 `mod=attachment` 丢给浏览器（Cookie 门禁，403 或
    下载到 acw 挑战页）。下载走 `ForumAttachmentDownloader`（复用 `ForumHttpClient.client`
    的 Cookie+acw、流式写 `cacheDir`、可取消、失败要有原因），**禁止**绕过鉴权或静默无响应。
    文件名可来自他人帖子，落盘前必须 `sanitiseAttachmentFileName()`。

    **付费附件必须走 attachcredit 握手**：卡片的 `p.attach_size` 有 `下载积分: 金币 -N` 时，
    `mod=attachment` 首跳只会 302 到 `action=attachcredit` 的「提示信息」页，**不会**直接给文件。
    该页要识别为握手页（URL 含 `action=attachcredit`，或正文含 `attachcredit` /
    `点击此链接进行跳转`），提取**唯一**的继续链接（`aid` 哈希会重新生成、并多一个 `ck` 令牌，
    `&amp;` 要还原成 `&` 且按原字符串请求），**只再跳一次**；第二跳仍是 HTML 就按失败处理，
    绝不循环。**绝不能把这张握手页当成 acw 挑战页**（那会报「challenge page」并把付费附件判死）；
    也不要自己再写第二套 acw 求解器。命中 `金币不足/抱歉/无法下载/请先登录/权限` 等失败通知时，
    把服务端文案原样作为错误抛出，不要盲目重试。付费价格要在用户点「下载」**之前**显示
    （`Attachment.costCoins` → `forum_attach_cost_hint`），不得自动确认付费下载。

    **按论坛自带 BBCode 教程（thread 161119）补的保真度**（样本
    `bbcode_tutorial_161119.html`，审计见 `docs/BBCODE_TUTORIAL_AUDIT.md`）：
    - 有序列表服务端产出 **`<ul type="1" class="litype_1">` / `<ul type="a" class="litype_2">`**，
      **不是 `<ol>`**；`listMarkerStyle()` 按 `type`/`litype_*` 决定 `1.` / `a.`，不许把所有 `ul`
      当圆点。嵌套列表按各自声明编号。
    - `[email]` → `<a href="mailto:…">` 必须可点：链接走 `ForumUrls.navigable()`（保留
      `mailto:`/`tel:`），不要用只认图片的 `ForumUrls.absolute()`。
    - `[backcolor]` → `<font style="background-color:…">`：读 `style` 背景色，不能只读 `@color`。
    - `[media]/[audio]/[flash]` → `<iframe>`/`<video>` 或 `ignore_js_op` 内脚本注入的播放器，
      **绝不能被 `SKIP_TAGS` 静默丢掉**：`mediaUrlOf()` 恢复 URL，产出
      `ForumBodyBlock.Media` 诚实卡（标签 + URL，点击外部打开），B 站播放器 URL 重写观看页。
    - `[qq]` → 无文字的 `<a><img qq_big.gif></a>`，要变成可点「QQ <uin>」行，不是孤立图标图。
    - `[size]` 包住整块（列表/表格）时保留块结构，不许压成一个标题（`isHeadingFont` 要求无块级子元素）。

26. **发帖编辑器的图片、板块与三条硬约束**：图片选择用 `OpenMultipleDocuments` + 持久 URI，
    经 `ComposerImagePrep` 缩放/重编码到站点 1MB 限制内（仍超则**拒绝并给原因**，绝不静默丢弃
    ——「添加图片没有用」就是这么来的）；**附件**上传走站点自身的 multipart `Filedata`。另有
    独立的 **MT 图床**（`img.binmt.cc`，见规则 33）：`添加图片` 现在先问「图床 / 附件」两条路，
    图床是默认（原图直传、不重压缩），附件仍原样保留。换板块必须重新取表单（`formhash`/`posttime`
    按表单签发）并让提交 URL 用新 `fid`；草稿绑定原板块，编辑草稿时板块选择器禁用。
    表情/图片等动作统一用 `Arrangement.spacedBy` 定距，编辑器文案一律走三语资源。

27. **草稿由站点保存（服务器草稿），本机只做离线兜底**：发帖/回复表单里的隐藏域
    `<input type="hidden" id="postsave" name="save" value="">` 就是「保存草稿」——那个按钮只是
    `document.getElementById('postsave').value=1` 后提交**同一个表单**。
    - **`save=1` = 存草稿**：服务端会建一个真实的 `thread-<tid>`，但它**不进版面列表**
      （`forum-<fid>-1.html` 里没有）、**匿名看不到**、只有**作者本人**可见，并出现在草稿列表里；
      它的帖子页带 `<span class="top_jg bg_a f_f">草稿</span>` 徽标。
    - **`save` 为空（或缺省）= 发表**，这才把草稿变成公开主题——**必须**放在显式二次确认后面，
      绝不能做成「离开页面」的副作用。
    - 草稿列表：`forum.php?mod=guide&view=my&type=thread&filter=save&fid=0&mobile=2`
      （桌面版去掉 `mobile=2`）。行与导读/版块列表同构（`li.forumlist_li`），标题取
      `div.mmlist_li_box h2 a`、摘要取 `div.list_body a`、版块取 `div.comiis_xznalist_bk a`、
      时间取 `div.forumlist_li_time span`。行里**没有 pid**，要打开发帖页才拿得到。
    - 草稿编辑页：`forum.php?mod=post&action=edit&fid=<fid>&tid=<tid>&pid=<pid>&page=1&mobile=2`。
      删除 = `delete=1`，发表 = `save` 空，保存草稿 = `save=1`。**必须整份回放该表单的隐藏域**
      （`formhash/posttime/delete/fid/tid/pid/page/editsubmit/subject/message/htmlon/usesig/save`），
      只手搓最小字段集会被服务端拒绝或静默忽略。
    - 领域/数据层：`ForumDraftService` + `ForumDraftServiceImpl`（`getDrafts` /
      `saveNewThreadDraft` / `saveReplyDraft` / `loadDraft` / `publishDraft` / `deleteDraft` /
      `updateDraft`），列表解析在 `ForumHtmlParser.parseDraftPage`，编辑表单在
      `parseDraftEdit`。本机 `ForumDraftRepository`（DataStore `forum_drafts`，上限 20 条）
      **只在站点保存失败或提前离开页面时**写入，是离线兜底，不再是主存储。
    - **拉到数据就显示，绝不用会话标志挡列表**：草稿页按 `ForumDraftsPhase`（`Rows / Loading /
      LoginRequired / Error / Empty`）渲染，`drafts.isNotEmpty()` 永远排第一。cookie 恢复是**异步**的
      （`App.restoreForumSession`），首帧 `session.isLoggedIn=false` 不代表用户没登录；把
      `!session.isLoggedIn` 放在数据分支前面，就会出现「站点有草稿、App 一片空白」。
    - **空 ≠ 错误 ≠ 需要登录**：三者必须长得不一样——加载中 / 已加载但 0 条（「草稿箱是空的」）/
      失败（站点原文 + 重试）/ 站点回登录表单（登录卡片）。网络或 HTTP 失败**绝不能**渲染成
      「没有草稿」。
    - **登录后要重问**：`loaded` 只说明"这次请求拿到了结果"。上次结果是 `loginRequired` 而会话
      已经登录（用户从登录卡片登录回来）时，`loadIfNeeded()` 必须再取一次，否则登录卡片永远粘住。
      页面的 `LaunchedEffect` 要 key 在 `session.isLoggedIn` 上，而不是 `Unit`。
    - **诊断日志**：`ForumDraftService` 每次加载打一行 `url / http / finalUrl / bytes / rows /
      parsed`（不含 Cookie）。`rows` 是 `li.forumlist_li` 原始行数、`parsed` 是解析出的行数，
      用来区分「站点没有草稿」和「选择器失配」；`finalUrl` 便于发现被 302 回登录页。
    - **草稿只属于发帖，回复没有草稿**：回复框（`ReplyComposer`）**不得**出现「保存草稿」/
      「恢复草稿」/「丢弃草稿」，`ReplyState` 也不再持有 `pendingDraft`/`draftSaved`/`draftError`/
      `isDraftBusy`。关闭回复框就是丢弃输入，`dismissReply()` 不写任何本机副本。
      `ForumDraftRepository`/`ForumDraftService` 的 reply 方法保留在数据层（历史与测试），但
      生产路径**不再调用**——机主要求「帖子和评论要分开」。
28. **签到只有一条 GET，结果在 CDATA 里**：`plugin.php?id=k_misign:sign&operation=qiandao&format=text&formhash=…`
    返回 `<?xml version="1.0"?>\r\n<root><![CDATA[已签到]]></root>`；`formhash` 只能从签到页
    `k_misign-sign.html` 的**退出链接**取（`parseFormhash` 的 `formhash=` 兜底）。
    `已签到` 是「今天已签」，**不是错误**；其余非错误文案按成功原样展示（服务器文字即结果），
    权限/登录/限流文案必须判失败。接口不返回数字——签到后的排名/连续/累计只能**重新取页**，
    不要自己 +1。游客按规则 18 走登录卡片。解析在 `ForumHtmlParser.parseSignInState` /
    `parseSignInOutcome`，CDATA 抽取只此一处（见 REVERSE_SPEC §22）。
29. **顶栏只能采样页面内容层**：`chrome.backdrop` 由 `MiuixPageChrome.contentBackdropModifier`
    录在滚动容器上（不含顶栏）。`MiuixTopAppBar` 三个分支都只读
    `barBackdrop(backdrop, pageBackdrop)`，宿主层 `MiuixComponentScope.pageBackdrop` 会被拒绝。
    不要为了“加模糊”把 `pageBackdrop` 传给顶栏——那是 §23 同一个自环（HANDOVER §17.2）。
30. **长列表要带滚动条**：`MiuixPageScaffold` 已内置 `MiuixPageScrollBar`；自带 `Scaffold` 的页面
    （帖子/版块/提醒/收藏）把 `MiuixPageScrollBar` 作为列表**兄弟**放在同一个 `Box` 里，传列表自己的
    `contentPadding` 与 `chrome.scrollBehavior`（下拉刷新不受影响，示例 `PullToRefreshPage.kt` 同形）。
31. **分组卡片用 `MiuixGroupedCards`**：需要把连续行画成一张 Miuix 卡片时用
    `miuixGroupedItems` / `MiuixCardSegment`（圆角取 `CardDefaults.CornerRadius`），
    不要各自 `clip(RoundedCornerShape(...))` 手写。单个卡片直接用 `Card` + `CardDefaults`。
32. **解析器只出“能渲染的信息”**：站点模板里纯 JS 的动作行（如 `a.profile_ewmbox` 的 二维码
    浮层）在 `ForumHtmlParser` 就丢弃并写明原因（HANDOVER §17.1）；不要留到 UI 端靠“空值”判断，
    否则会连带吞掉真正空值的字段。
33. **MT 图床（`img.binmt.cc`）是另一台主机，不是论坛**：与 `bbs.binmt.cc` 不同域、不同会话，
    所以它**必须**有自己的 HTTP client 与 Cookie jar（`ForumImageHostClient` 里的
    `ImageHostCookieJar`）——论坛的 `cQWy_2132_auth` 永远不能发给它（规则 14 的 host 作用域）。
    令牌（`<meta name="csrf-token">`）**按会话签发**，只在图床域名下有效；上传是两步
    `GET /` → `POST /upload`（multipart 单字段 `file` + `X-CSRF-TOKEN` / `X-Requested-With` /
    `Accept: application/json` / `Referer`），成功返回的 `data.links.bbcode` 原样插入正文。
    **419 = 令牌过期**：重新取页拿新令牌并**只重试一次**，第二次 419 判失败——绝不循环、
    绝不自己再写一套令牌逻辑。`status:false` 的 200 要把服务端 `message` 原样抛给用户。
    图床只收 `jpg/png/gif/webp`（HEIC 不收，准备阶段就拒绝并给原因）。日志只打
    host/状态/字节数，令牌与 Cookie 一律不打（规则 10）。接口事实见
    `docs/REVERSE_SPEC.md` §24，产品决策见 `docs/HANDOVER_CN.md` §21。
    **两个编辑器共用**插入逻辑 `ComposerText`（插入到**光标处**，不是末尾）。
34. **`singleOf` / `viewModelOf` 会解析每一个构造参数，默认值也不例外**：Koin 的无反射 DSL
    不看 Kotlin 默认参数，`class X(private val baseUrl: String = "https://…")` 配
    `singleOf(::X)` 会让容器去要一个 `java.lang.String`，启动第一帧就崩
    （26.11.10 真机：`Could not create instance` → `No definition found for type 'java.lang.String'`）。
    带默认值/常量的构造参数要么用 `single<X> { X() }` 显式构造，要么把参数移到可注入的接口后面。
    `KoinGraphTest` 启动**真实** `appModules` 并解析所有屏幕级定义，任何“容器造不出来”的定义
    会在测试里失败——不要改成用 fake 模块替代它。
    **构造期依赖不成环**：Koin 没有环检测，`A → B → C → A` 的解析会无限递归，真机表现为
    `StackOverflowError`（2026-11-29 启动即崩：`McpServerController → PluginGate → PluginRepository
    → PluginRunner → PluginUiApi → McpServerController`）。给一边加**延迟解析**（`provider: () -> X`，
    在真正使用时才 `get()`），别让「服务 A 需要判断插件开关」把插件图整条拉进构造期。
    新增会跨插件图/服务图的定义时，把它加进 `KoinGraphTest` 的解析清单（见 HANDOVER §41）。

35. **对外分享文件只能给 `content://`，绝不能 `Uri.fromFile`**：API 24 起把 `file://` 放进
    `EXTRA_STREAM` 会抛 `FileUriExposedException`；再用 `runCatching` 吞掉，就成了「点了没反应」。
    统一走 `FileProvider.getUriForFile(context, "<pkg>.fileprovider", file)` +
    `FLAG_GRANT_READ_URI_PERMISSION`，`res/xml/file_paths.xml` 必须覆盖落点目录；
    分享/保存的失败要**返回**给调用方并 Toast，不许静默。`Robolectric` 不解析 provider 元数据，
    所以 `AttachmentShareTest` 用源码契约 + manifest 契约钉住，真实解析在真机验证。

36. **加载态必须是「状态」，不是一对 Show/Hide 事件**：阻塞对话框/进度条只能由
    `StateFlow`（如 `UpdateRepository.checkState` 的 `Idle/Checking/Settled`）派生，且由**持有者**
    在 `try/finally` 里把 `Checking` 收尾（成功、跳过、超时、异常、取消都要收）。
    曾经的 `PreferredViewEvent.ShowUpdateLoading` / `AboutEvent.HideUpdateLoading` 只要有一条
    路径没发出 `Hide`，「一直显示检查更新」就会永远转圈。
    - 可挂起的检查要有两层封顶：整段 `withTimeout`（等锁/取偏好）+ 阻塞 HTTP 的 `callTimeout`
      （`connectTimeout` **不覆盖 DNS**，协程取消也**打断不了** `execute()`）。
    - 无结果的返回类型（`UpdateInfo?`）不足以表达“跳过 / 失败 / 已最新”：用
      `sealed interface UpdateCheckResult { Checked | Skipped | Failed(reason) }`，失败必须带原因。
    - 成功后要**重新问站点**（草稿删除），本地移除行只是断言，不是事实。

37. **评论屏蔽与板块顺序/隐藏都是本机设置（不调服务器）**：
    - 规则存**现有 settings DataStore**（JSON 字符串）：`thread_comment_filter_v1`
      （`CommentFilterSettings{masterEnabled,filterOp,rules[CommentFilterRule{id,pattern,type,enabled}]}`）；
      板块存 `forum_board_prefs_v1`（`ForumBoardPreferences{orderedFids,hiddenFids}`）。实现分别见
      `CommentFilterRepositoryImpl` / `ForumBoardPreferencesRepositoryImpl`，都按
      `ForumDraftRepositoryImpl` 的“整份 JSON 一次原子 edit”写法。
    - **匹配语义**：关键词 = 忽略大小写子串；正则 = 忽略大小写 `Regex`。**规则在保存时校验**
      （空串 / 超过 `MAX_COMMENT_FILTER_PATTERN_LENGTH = 200` 字符 / 非法正则 / 超过
      `MAX_COMMENT_FILTER_RULES = 50` 条直接拒绝并提示）；**读盘时容忍**：坏 JSON → 默认空；
      单条坏正则/超长/空 id → 跳过该条，绝不让列表崩。
    - **正则只编译一次**：`CommentFilterMatcher.compile(rules)` 生成一个 matcher，按规则版本复用；
      楼层文本用 `ForumBodyParser.plainText` 解析并按 pid 缓存，**过滤在 `ForumViewModel.threadDisplay`
      里做，不在 LazyColumn 的 item 循环里**（UI 列表路径只读已算好的结果）。正则可能灾难性回溯，
      但单楼层匹配 + 200 字符上限把影响限定在“某个帖子页稍慢”，规则详情见 HANDOVER §27。
    - **默认保留楼主**（`filterOp=false`）；打开“也过滤楼主”才连 OP 一起判。**被屏蔽楼层永久隐藏**：
      页脚只显示「N 条被屏蔽」（`hiddenCount == 0` 时不出现），**没有**临时显示/收屏蔽开关
      （机主要求去掉；`ThreadDisplayState` 只有 `posts` + `hiddenCount`）。
    - **板块排序/隐藏**应用到**首页宫格**（`ForumViewModel.homeBoards`）与**发帖板块选择器**
      （`NewThreadViewModel.loadBoards`）；搜索是站点级 POST、没有板块筛选，不适用（已注明）。
      隐藏板块只从宫格/选择器消失，仍可通过深链/直接 URL 进入。
    - **新板块合并规则**：`arrangeForums(serverForums, prefs[, includeHidden])` —— 用户排过序的
      已知板块按用户顺序；**服务器后来新增的板块保持它在服务器列表里的位置**（未被用户重排的区域
      不被打乱）；`orderedFids` 为空时直接用服务器顺序；`includeHidden=true` 供设置页继续展示隐藏行。
      该函数是纯函数，`ForumBoardPreferencesTest` 钉住每个分支。

38. **应用内 MCP 服务只读、只绑回环、工具目录单一来源**：MCP 是「AI 客户端查看帖子和回复」的
    本机接口，不是第二套论坛 API。
    - 传输：`POST /mcp`（`POST /` 别名）JSON-RPC 2.0，Streamable HTTP 子集；**不实现 SSE**，
      `GET /mcp` 返回 405 并带 `Allow: POST`。客户端拿 `Mcp-Session-Id` 可以回传，但服务端
      不保存会话。不要为了 MCP 引入 NanoHTTPD/Ktor（`ServerSocket` 足够）。
    - 绑定地址只能是 `McpEndpoint.HOST`（`127.0.0.1`），**永远不要** `0.0.0.0`/局域网；
      无鉴权是明确的取舍，设置页必须把「本机任何应用都能读」写出来。
    - 工具只能来自 `ForumRepository` 的读方法，并且是只读的四个：
      `list_boards` / `list_threads` / `get_thread` / `search_threads`。**不要**把发帖、回复、
      私信、登录、收藏、签到、改设置接进 MCP；新工具必须同时加进 `McpToolCatalog`
      （设置页与 `tools/list` 共用）、`docs/MCP.md` 与分发器测试。
    - 协议错误码固定：解析 `-32700`、非法请求 `-32600`、未知方法/工具 `-32601`、参数 `-32602`；
      工具执行失败与未登录搜索是 `result.isError = true`，**不是** JSON-RPC error。
    - 上限：请求体 64 KB（`413`）、头 16 KB、120 请求/分钟（`429`）、单楼正文 4,000 字符、
      单结果 48,000 字符。列表行**不截断**（规则 16），只收紧字段；截断必须有
      `truncated`/`…(truncated)` 标记。日志只打 method/path/status/字节数，请求体/帖子/Cookie
      一律不打（规则 10）。
    - 开关与端口写进既有 app-settings DataStore（`mcp_server_enabled` / `mcp_server_port`），
      **不要**新建 DataStore；socket 生命周期只属于 `McpServerControllerImpl`（观察设置流），
      UI/ViewModel 只写偏好。正文纯文本化复用 `ForumBodyParser`（规则 25），不要另写 DOM 解析。

39. **启动图标只有 vector，且用主视觉那只猫**：`res/drawable/ic_launcher_{background,foreground,monochrome}.xml`
    + `res/mipmap-anydpi-v26/ic_launcher{,_round}.xml`（`<monochrome>` 必须在，否则 Android 13
    主题图标退化）。配色取自主视觉：背景 `#034C2E`、猫 `#050505`、眼睛 `#FECB4C`。
    **构图是左下角特写**：身体故意跑出左下边缘，所以**身体可以被遮罩裁掉，脸不行**——眼睛
    （琥珀色像素）必须留在 72dp 可视窗内（每个轴离中心 ≤ 36dp，实测 35.5dp）；右上象限留给
    角标，墨迹 ≤ 10%（实测 6.6%）。**不要再加 `mipmap-*dpi/ic_launcher*.png`**——
    minSdk 26 下位图只会盖掉 vector；`LauncherIconTest` 会因此失败。
    改图后跑 `python tools/render_app_icon.py` 重生 `docs/screenshots/app-icon*.png`，
    它读的就是 shipped XML，别手画 PNG。**关于页 logo 用 `ic_about_mark`**（同一轮廓的居中副本，
    `<group translate>`），不要把角落版拉大当居中 logo（会偏左 ~21dp）。

40. **NavDisplay 的 contentKey 必须每个 entry 唯一**：`NavDisplay` 用
    `require(seenContentKeys.add(contentKey))` 校验，默认 contentKey 就是 `Route` 值本身，
    所以同一个 `Route.ForumThread`（tid/title 相同）被压两次就会
    `IllegalArgumentException: Duplicate contentKey on the back stack` 崩溃。
    可重复入栈的路由（`ForumThread` / `ForumList` / `UserProfile` / `PrivateConversation` /
    `ForumSearch` / `NewThread`）实现 `RepeatableRoute`（`instanceId`，默认 0），
    **只由 `Navigator.push` 分配**递增实例号；单例路由重复 push 会 `popUntil` 揭示已有副本。
    新增可重复路由时必须同时改 `Routes.kt` 的 `withNavigationInstance` / `isSameDestinationAs`，
    且**不要**绕过 `Navigator` 直接 `backStack.add`（会跳过 instance 分配）。见 HANDOVER §34。

41. **插件是真插件：插件用 Lua 自己描述界面，宿主只渲染 + 提供数据 API**。
    设置 → 插件（`Route.Plugins`）列出已安装的脚本插件，卡片两个 icon：**打开**（push
    `Route.PluginScreen(pluginId)`，渲染插件的声明式界面）与**卸载**（二次确认），开关仍用
    `Switch`。**不再有「打开原生页」的内置卡片**，`BuiltinPlugins` 与 `pluginBuiltinRoute` 已删除；
    原来的 history/filter/board/mcp/cache 五个原生 Route 暂时保留但**不再从设置页/插件卡片进入**
    （下一步再迁板块管理与 MCP）。设置页「论坛」分组只留「我的收藏」「草稿」。
    - **声明式规格**在 `domain/plugui/ScreenSpec.kt`（`@Serializable`）：`ScreenSpec{title, sections}`，
      `Section` 是 sealed（`text / note / list(rows) / form(fields) / actions(buttons)`，用 `kind`
      判别）；`Row{id,title,subtitle?,toggle?,actionId?,destructive}`，`toggle` 既可为 boolean 也可为
      `{key,value}`（`RowToggle` 自定义序列化）；`Field{key,label,value,kind=TEXT|SWITCH}`；
      `Button{id,label,destructive,primary}`。插件返回 Lua table，宿主先转 JSON 再 decode（`luaToJson`）。
    - **渲染页**在 `ui/page/plugin/`：`PluginScreenViewModel` 加载插件 → 调 Lua `screen(ctx)` →
      渲染 `ScreenSpec`；交互时调 `action(ctx, id, data)`（`data = {rowId,key,value,<表单字段>}`），
      动作执行完**重新调 `screen()`** 刷新。界面全部走 Miuix（`MiuixPageScaffold` / `Card` / `Switch` /
      `MiuixHintTextField` / `MiuixConfirmDialog`），列表行用 `miuixGroupedItems` 分组卡片；空/错误
      分开，脚本抛错显示「插件运行失败」+ 原因且不崩 App。**行的开关统一走 `action(ctx,"toggle",…)`**；
      按钮把已填表单字段一起提交。
    - **宿主数据 API**（`ctx.api`，见 `domain/plugui/PluginUiApi.kt` + `data/plugin/PluginUiApiImpl.kt`，
      全部 suspend→`runBlocking(Dispatchers.IO)`）：`api.history.list/remove/clear`（→
      `ForumThreadHistoryRepository`）、`api.filter.list/settings/add/setEnabled/remove/setMaster/setFilterOp`
      （→ `CommentFilterRepository`；为逐条启停新增了 `setRuleEnabled` 默认方法）、
      `api.cache.stats/clear/setEnabled`（→ `ForumThreadCacheRepository`）。**不新增任何存储/网络**。
    - **导航与确认**：`ctx.nav.openThread(tid,title)` 与 `ctx.confirm(message)->bool` 都经
      `PluginUiBridge`（`PluginNavigation` flow + `PluginConfirmRequest` 的 `CompletableDeferred`），
      `PluginScreenPage` 是唯一订阅者：前者 `navigator.push(Route.ForumThread)`，后者弹
      `MiuixConfirmDialog` 并把答案回灌 Lua。数据层仍不持有 Navigator。
    - **Lua 沙箱**在 `data/plugin/PluginRunner.kt`：每次全新 Globals、nil 掉 os/io/package/require/debug/
      luajava/load*/dofile，整段 `withTimeout(10s)` + `Dispatchers.IO`；`ctx` = log / toast / storage /
      forum / imageHost / http / **api / nav / confirm**。`screen(ctx)` 返回的表会先转成 JSON 再
      `ScreenSpec` 解码；异常/超时/坏表一律返回失败结果，绝不崩 App。**确认对话框会阻塞 Lua 线程**，
      超过 10s 会按超时处理（已知限制）。
    - 远程清单仍只有 `plugins.json`（raw.githubusercontent，owner/repo/branch 存 settings DataStore）；
      失败（离线/404/坏 JSON/15s callTimeout）只在页面顶部给一行原因。安装态存整份 manifest
      （`plugin_installed_v1`），本地安装把脚本文本复制进来，绝不引用外部文件。帖子缓存仍由
      `ForumViewModel.loadThreadPage` 写入第 1 页（上限 200、LRU、开关），**读/清空/开关归插件**；
      帖子菜单「缓存此帖（含图）」是用户主动的**整帖**缓存：`ForumViewModel.cacheWholeThread()` 逐页抓完
      所有楼层、经 `ForumThreadImageStore` 下完正文图片，再写成同一个 `<tid>.json`（`pages`/`images`
      记录规模）。页 1 的自动写**不得**覆盖已有整帖副本（仓库按 index 里 `pages>1` 跳过），
      图片目录 512MB 预算、最旧先清。
      **界面表的标量归一**：`screen(ctx)` 返回的树由 `domain/plugui/SpecCoercion.kt` 在解码前归一 ——
      `id/key/actionId/rowId/title/subtitle/label/placeholder/text` 上的数字/布尔转字符串，裸 `value`
      **只在是数字时**转（布尔是 `RowToggle.value`，必须留布尔）。**不要**再对 JSON 文本跑正则
      （旧的 `STRING_ONLY_KEYS` 漏了 `value`，真机 mcp-server 页直接报「不符合规格」；见 HANDOVER §42）。
      新增文本类字段时同步加进 `TEXT_KEYS`，并补 `PluginScreenSpecTest`。
      **插件关掉 = 功能关掉**：`ForumViewModel.cacheEnabled`（← `pluginGate.observeEnabled("thread-cache")`）
      为假时不得写缓存、不得读缓存（失败回退也不许）、帖子菜单里**不出现**「缓存此帖」入口
      （`threadActions` 用 `buildList { if (cacheEnabled) add(…) }`）。真机反馈「缓存插件关了，怎么还有
      缓存按钮」就是漏了这道门禁；新增插件承载的功能一律照此办理（见 HANDOVER §40）。
      同一轮还补齐了：`ForumViewModel.historyEnabled` 管浏览历史写入（`thread-history`），
      `McpServerControllerImpl` 把设置流与 `observeEnabled("mcp-server")` `combine`，插件关了直接关
      socket——**插件是功能的所有者，App 只是宿主**：只要数据/服务在插件关掉后还会写或还在跑，就是 bug。

42. **输入框只有两种形态，长文本不许塞进设置行**：`ui/page/miuix/widgets/MiuixTextField.kt` 里
    `MiuixHintTextField` 是「标签在左、值右对齐单行」的设置行，**整行必须是点击区**（空值时文本域
    会缩成几个 dp，行级 `clickable` + `focusRequester` 才能打字）；**链接 / 关键词 / 路径这类长文本
    一律用 `MiuixInputTextField`**（标签在上、左对齐、可换行、支持 hint），并在下面回显派生结果
    （例如「下次刷新将请求：<manifest URL>」）。真机反馈「插件仓库填不进去」就是右对齐空值行点不到光标。

43. **输入框的文本与 caret 归字段所有，外部状态只许单向镜像**：`collectAsStateWithLifecycle` 投递会比一次
    击键晚一帧，拼音输入一帧内还会连发多次 composing 更新。如果页面写
    `LaunchedEffect(state.message, state.messageCaret) { if (field.text != state.message) field = TextFieldValue(...) }`
    或直接 `TextField(value = state.text)`，守卫会在「字段已新、状态还旧」的那一帧成立，把字段重建成旧文本 +
    尾部 caret，**光标跳到末尾、IME composing 区间被销毁**（真机反馈「打拼音时候选阶段就乱，光标跑后面」，
    从加 BBCode 插入到光标处开始）。
    正确写法（发帖 / 私信 / 回复框已改）：
    - 字段自己持有 `TextFieldValue`（或 `TextFieldState`），击键只把 text/caret **镜像出去**给 ViewModel；
    - 程序化修改（BBCode 标签、`[img]`、表情、恢复/载入草稿、发送后清空）发**一次性事件**：
      `NewThreadState.composerEdit/composerTitle/composerEditSeq`、`ConversationState.draftEdit/draftEditSeq`、
      页面 `LaunchedEffect(seq)` 应用且只应用一次；
    - 回复框打开时按 `state.text` 播种，之后不再回灌。
    见 HANDOVER §39。

### 插件权限与日志（规则 41 续）

- 插件必须**声明** `permissions` 并在安装时由用户确认；`PluginRunner` 按 `grantedPermissions` 裁剪
  `ctx`（缺权限返回失败对象，不抛异常）。新增危险 API 时同时加权限、加中文说明、改 `docs/PLUGIN_API.md`。
- 运行日志是**独立页面**（`Route.PluginLogs`），有级别/插件/关键字筛选与复制；不要再把它塞进关于页正文。
- MCP 的控制面（开关/端口）由 `mcp-server` 插件持有，App 内不再有原生 MCP 设置入口。

## Miuix 双风格（OS3 / OS4）

- **唯一开关**：`ThemeState.useMiuixOs4` → `AppTheme.useMiuixOs4`（CompositionLocal）。
  **不要**在每个 Composable 上新增 `useOs4` 传参。
- **平台降级**：OS4 依赖 render effect，仅 Android 13+ 且 `isRenderEffectSupported()` 时生效；
  否则整体降级为 OS3。任何读取处都要带同一守卫。
- **首选共享组件**：页面用 `MiuixPageScaffold` + `rememberMiuixPageChrome()`；
  顶栏 `MiuixTopAppBar` + `MiuixTopBarIconButton`；返回 `MiuixBackButton`；
  底部导航 `MiuixGlassNavigationBar`（OS4）/ `FloatingBottomBar`（OS3）。
- **OS4 专属视觉**：`size`、`Glass*` 来自 `miuix-material`/`miuix-glass`；
  OS3 下不得泄漏玻璃组件，反之亦然。**方向性由源码契约测试钉住**：
  `MiuixStyleGuardTest` 扫 `src/main`，OS4-only 玻璃 import 缺风格守卫、OS3-only
  `WindowListPopup`/`WindowDialog`/`WindowBottomSheet`/`FloatingBottomBar` import 缺风格守卫、
  以及 Miuix UI 树读取 `MaterialTheme.colorScheme`/`material3.LocalTextStyle` 都会失败。
  注释里写 `useMiuixOs4` 不算守卫（测试会先剥注释）。
- **禁止在 Miuix 屏里读 Material3**：卡片/分隔线/文本样式用 `MiuixTheme.colorScheme` /
  `MiuixTheme.textStyles`。`MiuixCards.kt` 曾用 `MaterialTheme.colorScheme.outline` 画分隔线，
  OS4 调色板下会露出另一套主题色。
- **render effect 守卫只有一处**：`isOs4PlatformSupported` / `isRenderEffectSupported()`。
  任何 `drawBackdrop` / `textureBlur` / `Glass*` 只能在其为真时进入；底部悬浮栏的
  `FloatingBottomBarMode.LiquidGlass` 也走 `isOs4PlatformSupported`，不能只看 SDK 版本。
- **主题模式切换用示例应用的形态**：`ThemeModePreviewRow`（浅色/深色两张预览 tile，单选）+
  `ThemeModeFollowSystemRow`（跟随系统开关），见 `ThemeModeSelector.kt`；持久化仍走
  `ThemeSettingsAction.SetThemeMode` → `UpdateSettingUseCase`，**不要**退回下拉 Spinner
  （旧 `MiuixThemeModeWidget` 已删）。tile 的 `Role.RadioButton` + `selected` 放在内容列上，
  不要放在 `Card` 的 modifier 上（`Card` 的 clickable 会自成合并节点，标题与选中态会被拆开）。

## 测试环境说明

Robolectric 的 `stringResource` 用默认资源（英文），UI 测试断言要写英文串。
`TestApp` 跳过 `App.onCreate` 的 HiddenApiBypass / MonetCompat。

## 交接格式

任务收尾汇报：**改了哪些文件 / 行为变化 / 验证（命令+结果）/ 备注（风险、未验证项）**。