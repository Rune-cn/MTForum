// SPDX-License-Identifier: GPL-3.0-only
package io.rune.mt.forum.domain.plugui

/**
 * The **host data API** a plugin reaches through `ctx.api`.
 *
 * Plugins describe UI and ask the app for data; they never touch Android or the site directly.
 * Every method here bridges to an existing repository, so a plugin can only do what the app already
 * does — no second storage, no second HTTP client:
 *
 *  - `api.history.*`            → [io.rune.mt.forum.domain.forum.repository.ForumThreadHistoryRepository]
 *  - `api.filter.*`             → [io.rune.mt.forum.domain.forum.repository.CommentFilterRepository]
 *  - `api.cache.*`              → `ForumThreadCacheRepository`（ui/page/forum）
 *  - `api.threads/search.*`     → [io.rune.mt.forum.domain.forum.repository.ForumRepository]（只读）
 *  - `api.boards.*`             → [ForumRepository.getHome] + [io.rune.mt.forum.domain.forum.repository.ForumBoardPreferencesRepository]
 *  - `api.user.me`              → [ForumRepository.session]
 *  - `api.mcp.*`                → [io.rune.mt.forum.domain.mcp.McpServerController] + the app settings store
 *
 * All methods are `suspend`; the Lua host calls them through `runBlocking(Dispatchers.IO)`, exactly
 * like the pre-existing `ctx.forum` / `ctx.http` namespaces. A data-layer failure is surfaced to
 * the plugin (a `{ ok = false, message = … }` result where the method can fail), never as a crash.
 *
 * **Permissions**: every namespace is gated by [io.rune.mt.forum.domain.plugin.PluginPermissions] —
 * read the table there. The gate lives in the Lua host, so a call made without the permission never
 * reaches this interface at all.
 */
interface PluginUiApi {

    // ---- 浏览历史 -----------------------------------------------------------

    /** Every stored visit, newest first. */
    suspend fun historyList(): kotlin.collections.List<PluginHistoryItem>

    /** Drops one thread from the history. */
    suspend fun historyRemove(tid: Int)

    /** Drops every visit. */
    suspend fun historyClear()

    // ---- 评论屏蔽 -----------------------------------------------------------

    /** The current rules; the master switch is read through [filterSettings]. */
    suspend fun filterList(): kotlin.collections.List<PluginFilterItem>

    /** The two global switches (`master` / `filterOp`). */
    suspend fun filterSettings(): PluginFilterSettings

    /** Adds a rule; `type` is `"keyword"` or `"regex"`. */
    suspend fun filterAdd(pattern: String, type: String): PluginFilterAddResult

    /** Enables/disables one rule. */
    suspend fun filterSetEnabled(id: String, enabled: Boolean)

    /** Removes one rule. */
    suspend fun filterRemove(id: String)

    /** The global "屏蔽总开关". */
    suspend fun filterSetMaster(enabled: Boolean)

    /** "也过滤楼主". */
    suspend fun filterSetFilterOp(enabled: Boolean)

    // ---- 帖子缓存 -----------------------------------------------------------

    /** Current switch, entry count and on-disk size. */
    suspend fun cacheStats(): PluginCacheStats

    /** Deletes every cached thread document. */
    suspend fun cacheClear()

    /** Turns the cache on/off. */
    suspend fun cacheSetEnabled(enabled: Boolean)

    // ---- 帖子 / 搜索（session） ---------------------------------------------

    /**
     * One thread page as plain text: title, board, and at most [MAX_THREAD_POSTS] floors of at
     * most [MAX_POST_CHARS] characters each (an honest `truncated` flag is set when cut).
     *
     * Read-only and text-only on purpose: a plugin that wants a rich renderer should open the
     * thread page with `ctx.nav.openThread` instead of re-implementing 正文 rendering.
     */
    suspend fun threadGet(tid: Int): PluginThreadDetail

    /** One board listing page ([fid], 1-based [page]): tid / title / author / replies / time. */
    suspend fun threadList(fid: Int, page: Int): PluginThreadList

    /** In-forum keyword search ([page] 1-based); fails with a message when the session expired. */
    suspend fun threadSearch(keyword: String, page: Int): PluginThreadList

    // ---- 版块（session） ----------------------------------------------------

    /**
     * The board list in the user's own display order, hidden boards included.
     *
     * The merge rule is [io.rune.mt.forum.domain.forum.model.arrangeForums]: known boards keep the
     * user's order, a board the server added later keeps its server position. `hidden` is the
     * per-board switch the home grid honours.
     */
    suspend fun boardsList(): PluginBoardList

    /**
     * Moves [fid] to 0-based [position] in the display order.
     *
     * Writes the whole order (the same document 板块管理 uses), so the home grid and the composer's
     * board picker both follow on the next read. Returns false for an unknown fid.
     */
    suspend fun boardsMove(fid: Int, position: Int): Boolean

    /** Hides / unhides [fid] on the home grid and in the board pickers. */
    suspend fun boardsSetHidden(fid: Int, hidden: Boolean): Boolean

    // ---- 私信 / 提醒 / 收藏 / 草稿 / 资料 / 签到（session，全部只读） --------

    /** The private-message conversation list (`home.php?mod=space&do=pm`). */
    suspend fun messagesList(): kotlin.collections.List<PluginMessageRow>

    /**
     * One conversation with [uid]: at most [MAX_CONVERSATION_MESSAGES] bubbles, each flattened to
     * plain text and capped at [MAX_CONVERSATION_CHARS] characters.
     */
    suspend fun messagesConversation(uid: Int): kotlin.collections.List<PluginMessageBubble>

    /** One page of the 提醒 inbox; [kind] is `system` / `interactive` / `myposts`. */
    suspend fun noticesList(kind: String): kotlin.collections.List<PluginNoticeRow>

    /** The signed-in user's favourited threads. */
    suspend fun favoritesList(): kotlin.collections.List<PluginFavoriteRow>

    /** The signed-in user's **site** drafts (the composer's 保存草稿 store). */
    suspend fun draftsList(): kotlin.collections.List<PluginDraftRow>

    /** One user's public profile; on failure an empty shape whose `message` says why. */
    suspend fun profileGet(uid: Int): PluginProfile

    /** Today's 签到 state (already done / 今日排名 / 连续签到 / server wording). */
    suspend fun signinStatus(): PluginSignInStatus

    /** The 主题分类 strip of board [fid] (empty when the board has none). */
    suspend fun boardsCategories(fid: Int): kotlin.collections.List<PluginBoardCategory>

    // ---- 用户（session） ----------------------------------------------------

    /** The signed-in account, or `{uid=0, name="", isLoggedIn=false}` for a guest. */
    suspend fun userMe(): PluginUser

    // ---- MCP 服务（ui） -----------------------------------------------------

    /** Persisted switch + port and the live socket state (they differ when the port is busy). */
    suspend fun mcpStatus(): PluginMcpStatus

    /** Turns the loopback MCP server on/off; the controller reconciles the socket from settings. */
    suspend fun mcpSetEnabled(enabled: Boolean)

    /** Sets the port; an invalid/privileged port is refused (returns false) instead of bound. */
    suspend fun mcpSetPort(port: Int): Boolean

    /** The read-only tools the MCP server exposes (its complete contract). */
    suspend fun mcpTools(): List<PluginMcpTool>

    companion object {
        /** Floor cap of one `threads.get` result (single-post text is capped separately). */
        const val MAX_THREAD_POSTS = 30

        /** Character cap of one floor's plain text. */
        const val MAX_POST_CHARS = 4_000

        /** Bubble cap of one `messages.conversation` result (newest kept). */
        const val MAX_CONVERSATION_MESSAGES = 30

        /** Character cap of one private-message bubble's plain text. */
        const val MAX_CONVERSATION_CHARS = 1_000
    }
}

/** One history row handed to a plugin. */
data class PluginHistoryItem(
    val tid: Int,
    val title: String,
    /** Board name, or `null` when the visit did not record one. */
    val forum: String?,
    /** Epoch millis of the most recent visit. */
    val visitedAt: Long,
    /** `visitedAt` pre-formatted for display (the Lua sandbox has no date API). */
    val visitedAtText: String,
)

/** One comment-filter rule handed to a plugin. */
data class PluginFilterItem(
    val id: String,
    val pattern: String,
    /** `"keyword"` or `"regex"`. */
    val type: String,
    val enabled: Boolean,
)

/** The two comment-filter global switches. */
data class PluginFilterSettings(
    val master: Boolean,
    val filterOp: Boolean,
)

/** Outcome of [PluginUiApi.filterAdd]. */
data class PluginFilterAddResult(
    val ok: Boolean,
    val error: String? = null,
)

/** The thread cache's switch / count / size, as a plugin sees it. */
data class PluginCacheStats(
    val count: Int,
    val bytes: Long,
    val enabled: Boolean,
)

// ---- 帖子 / 版块 / 用户 / MCP ------------------------------------------------

/** One floor of a `threads.get` result: plain text only, no HTML and no images. */
data class PluginThreadPost(
    /** Floor number as printed by the site; `0` for the OP when the template omits it. */
    val floor: Int,
    val author: String,
    /** The site's own time text ("3 天前" / "2026-11-29 06:00"); empty when absent. */
    val time: String,
    val text: String,
)

/** One `threads.get` result. `message` carries the reason when `ok` is false. */
data class PluginThreadDetail(
    val ok: Boolean,
    val message: String = "",
    val title: String = "",
    val forum: String? = null,
    val posts: kotlin.collections.List<PluginThreadPost> = emptyList(),
    /** True when floors or floor text were cut at the documented caps. */
    val truncated: Boolean = false,
)

/** One thread row of `threads.list` / `search`. */
data class PluginThreadRow(
    val tid: Int,
    val title: String,
    val author: String,
    val replies: Int,
    val time: String,
)

/** One page of thread rows. */
data class PluginThreadList(
    val ok: Boolean,
    val message: String = "",
    val rows: kotlin.collections.List<PluginThreadRow> = emptyList(),
    val page: Int = 1,
    val totalPages: Int = 1,
)

/** One board as `boards.list` reports it. */
data class PluginBoard(
    val fid: Int,
    val name: String,
    /** Whether the user hid it from the home grid / board pickers. */
    val hidden: Boolean = false,
)

/** The board list, in display order, hidden boards included. */
data class PluginBoardList(
    val ok: Boolean,
    val message: String = "",
    val boards: kotlin.collections.List<PluginBoard> = emptyList(),
)

/** The signed-in account (or the guest shape). */
data class PluginUser(
    val uid: Int,
    val name: String,
    val isLoggedIn: Boolean,
)

/** The MCP server's persisted switch and live socket state. */
data class PluginMcpStatus(
    val enabled: Boolean,
    val port: Int,
    val running: Boolean,
    /** Bind failure reason ("Address already in use"), empty when there is none. */
    val message: String = "",
)

/** One tool of the read-only MCP catalogue. */
data class PluginMcpTool(
    val name: String,
    val description: String,
)

// ---- 私信 / 提醒 / 收藏 / 草稿 / 资料 / 签到 / 分类 --------------------------

/** One row of the private-message conversation list. */
data class PluginMessageRow(
    val uid: Int,
    val name: String,
    /** The site's last-message preview, plain text. */
    val lastMessage: String = "",
    /** The site's own relative time ("3 天前"); empty when absent. */
    val time: String = "",
    /**
     * Unread emphasis. The live conversations page prints no unread marker, so this stays false
     * until the site exposes one — it is a field, not a guess.
     */
    val unread: Boolean = false,
)

/** One private-message bubble, plain text only. */
data class PluginMessageBubble(
    /** True for a message the signed-in user sent (the right-aligned bubble). */
    val fromMe: Boolean = false,
    val sender: String = "",
    val time: String = "",
    val text: String = "",
)

/** One 提醒 row. */
data class PluginNoticeRow(
    /** Target thread id, or 0 when the notice does not link to a thread. */
    val tid: Int = 0,
    val title: String = "",
    val time: String = "",
)

/** One favourited thread. */
data class PluginFavoriteRow(
    /** Target thread id, or 0 when the row carries none. */
    val tid: Int = 0,
    val title: String = "",
    val time: String = "",
)

/** One site draft row. `forum` is the board name when the row prints one. */
data class PluginDraftRow(
    val tid: Int = 0,
    val title: String = "",
    val forum: String? = null,
    val time: String = "",
)

/**
 * One user's public profile, flattened to the numbers a plugin usually shows.
 *
 * Every counter is nullable on purpose: the site omits blocks for users that hide them, and a
 * missing number must stay `nil` in Lua rather than render as a fake `0` (same rule the profile
 * page follows). [message] is non-empty only when the read failed.
 */
data class PluginProfile(
    val uid: Int = 0,
    val name: String = "",
    /** Rank badge as printed by the site (e.g. `Lv.4`). */
    val level: String? = null,
    /** 积分 */
    val credits: Int? = null,
    /** 帖子 / 主题 count. */
    val posts: Int? = null,
    /** 回复 count. */
    val replies: Int? = null,
    /** 关注 count. */
    val following: Int? = null,
    /** 粉丝 count. */
    val followers: Int? = null,
    /** 个人签名; null when the site prints its placeholder. */
    val signature: String? = null,
    val message: String = "",
)

/** Today's 签到 state as a plugin sees it. */
data class PluginSignInStatus(
    /** True when the page already shows 已签到 for today. */
    val signedIn: Boolean = false,
    /** 今日排名 (0 before the day's sign-in). */
    val rank: Int = 0,
    /** 连续签到 in days. */
    val days: Int = 0,
    /** The server's own wording after a sign-in, or the failure reason. */
    val message: String = "",
)

/** One 主题分类 of a board; `typeId = null` is the 全部 entry. */
data class PluginBoardCategory(
    val typeId: Int? = null,
    val name: String = "",
)
