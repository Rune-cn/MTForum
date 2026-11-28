// SPDX-License-Identifier: GPL-3.0-only
package io.rune.mt.forum.data.plugin

import io.rune.mt.forum.domain.forum.model.CommentFilterRuleError
import io.rune.mt.forum.domain.forum.model.CommentFilterRuleType
import io.rune.mt.forum.domain.forum.model.InvalidCommentFilterRuleException
import io.rune.mt.forum.domain.forum.model.arrangeForums
import io.rune.mt.forum.domain.forum.repository.CommentFilterRepository
import io.rune.mt.forum.domain.forum.model.ForumNoticeTab
import io.rune.mt.forum.domain.forum.repository.ForumBoardPreferencesRepository
import io.rune.mt.forum.domain.forum.repository.ForumDraftService
import io.rune.mt.forum.domain.forum.repository.ForumLoginRequiredException
import io.rune.mt.forum.domain.forum.repository.ForumRepository
import io.rune.mt.forum.domain.forum.repository.ForumThreadHistoryRepository
import io.rune.mt.forum.domain.mcp.McpEndpoint
import io.rune.mt.forum.domain.mcp.McpServerController
import io.rune.mt.forum.domain.mcp.McpToolCatalog
import io.rune.mt.forum.domain.plugui.PluginBoard
import io.rune.mt.forum.domain.plugui.PluginBoardList
import io.rune.mt.forum.domain.plugui.PluginBoardCategory
import io.rune.mt.forum.domain.plugui.PluginCacheStats
import io.rune.mt.forum.domain.plugui.PluginDraftRow
import io.rune.mt.forum.domain.plugui.PluginFavoriteRow
import io.rune.mt.forum.domain.plugui.PluginFilterAddResult
import io.rune.mt.forum.domain.plugui.PluginFilterItem
import io.rune.mt.forum.domain.plugui.PluginFilterSettings
import io.rune.mt.forum.domain.plugui.PluginHistoryItem
import io.rune.mt.forum.domain.plugui.PluginMessageBubble
import io.rune.mt.forum.domain.plugui.PluginMessageRow
import io.rune.mt.forum.domain.plugui.PluginNoticeRow
import io.rune.mt.forum.domain.plugui.PluginProfile
import io.rune.mt.forum.domain.plugui.PluginSignInStatus
import io.rune.mt.forum.domain.plugui.PluginMcpStatus
import io.rune.mt.forum.domain.plugui.PluginMcpTool
import io.rune.mt.forum.domain.plugui.PluginThreadDetail
import io.rune.mt.forum.domain.plugui.PluginThreadList
import io.rune.mt.forum.domain.plugui.PluginThreadPost
import io.rune.mt.forum.domain.plugui.PluginThreadRow
import io.rune.mt.forum.domain.plugui.PluginUiApi
import io.rune.mt.forum.domain.plugui.PluginUser
import io.rune.mt.forum.domain.settings.repository.AppSettingsRepository
import io.rune.mt.forum.domain.settings.repository.BooleanSetting
import io.rune.mt.forum.domain.settings.repository.IntSetting
import io.rune.mt.forum.ui.page.forum.ForumBodyParser
import io.rune.mt.forum.ui.page.forum.ForumThreadCacheRepository
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import timber.log.Timber

/**
 * [PluginUiApi] over the app's existing repositories.
 *
 * This class is the whole "host data API" of a plugin: it adds **no** storage and **no** network
 * path, it only adapts what the app already owns into the plain shapes a Lua script can read.
 * The local stores have no login gate; the forum reads go through [ForumRepository], i.e. the same
 * cookie-aware client and HTML parser every screen uses (rules 1 / 3), so a plugin can never
 * invent a second request path.
 *
 * Blocking DataStore / file / socket-adjacent work goes through [Dispatchers.IO] (rule 2), and the
 * Lua host calls these methods from a `runBlocking(Dispatchers.IO)` bridge.
 *
 * Permission gating is **not** here: [PluginRunner] wraps each namespace, so a denied call never
 * reaches this class. That keeps the API honest (each method does one thing) and makes the deny
 * message uniform.
 */
class PluginUiApiImpl(
    private val history: ForumThreadHistoryRepository,
    private val filter: CommentFilterRepository,
    private val cache: ForumThreadCacheRepository,
    private val forum: ForumRepository,
    /** The site's draft service (the 草稿 list is site data, not a local store). */
    private val draftService: ForumDraftService,
    private val boardPreferences: ForumBoardPreferencesRepository,
    private val appSettings: AppSettingsRepository,
    private val mcp: McpServerController,
    /** Formatter for `visitedAtText`; injected so a test does not depend on the locale. */
    private val timeFormat: SimpleDateFormat = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()),
) : PluginUiApi {

    override suspend fun historyList(): List<PluginHistoryItem> = withContext(Dispatchers.IO) {
        history.entries.first().map { entry ->
            PluginHistoryItem(
                tid = entry.tid,
                title = entry.title,
                forum = entry.forumName,
                visitedAt = entry.visitedAt,
                visitedAtText = if (entry.visitedAt > 0L) timeFormat.format(Date(entry.visitedAt)) else "",
            )
        }
    }

    override suspend fun historyRemove(tid: Int) = withContext(Dispatchers.IO) {
        if (tid > 0) history.remove(tid)
        Unit
    }

    override suspend fun historyClear() = withContext(Dispatchers.IO) {
        history.clear()
    }

    override suspend fun filterList(): List<PluginFilterItem> = withContext(Dispatchers.IO) {
        filter.settings.first().rules.map { rule ->
            PluginFilterItem(
                id = rule.id,
                pattern = rule.pattern,
                type = rule.type.toWireName(),
                enabled = rule.enabled,
            )
        }
    }

    override suspend fun filterSettings(): PluginFilterSettings = withContext(Dispatchers.IO) {
        val settings = filter.settings.first()
        PluginFilterSettings(master = settings.masterEnabled, filterOp = settings.filterOp)
    }

    override suspend fun filterAdd(pattern: String, type: String): PluginFilterAddResult =
        withContext(Dispatchers.IO) {
            val trimmed = pattern.trim()
            if (trimmed.isEmpty()) return@withContext PluginFilterAddResult(ok = false, error = "规则内容不能为空")
            return@withContext try {
                filter.addRule(trimmed, type.toRuleType())
                PluginFilterAddResult(ok = true)
            } catch (error: InvalidCommentFilterRuleException) {
                PluginFilterAddResult(ok = false, error = error.reason.displayMessage())
            } catch (error: Exception) {
                Timber.tag(TAG).w(error, "plugin filter add failed")
                PluginFilterAddResult(ok = false, error = error.message ?: "添加规则失败")
            }
        }

    override suspend fun filterSetEnabled(id: String, enabled: Boolean) = withContext(Dispatchers.IO) {
        if (id.isNotBlank()) filter.setRuleEnabled(id, enabled)
        Unit
    }

    override suspend fun filterRemove(id: String) = withContext(Dispatchers.IO) {
        if (id.isNotBlank()) filter.deleteRule(id)
        Unit
    }

    override suspend fun filterSetMaster(enabled: Boolean) = withContext(Dispatchers.IO) {
        filter.setMasterEnabled(enabled)
    }

    override suspend fun filterSetFilterOp(enabled: Boolean) = withContext(Dispatchers.IO) {
        filter.setFilterOp(enabled)
    }

    override suspend fun cacheStats(): PluginCacheStats = withContext(Dispatchers.IO) {
        val stats = cache.stats()
        PluginCacheStats(count = stats.count, bytes = stats.bytes, enabled = stats.enabled)
    }

    override suspend fun cacheClear() = withContext(Dispatchers.IO) {
        cache.clear()
    }

    override suspend fun cacheSetEnabled(enabled: Boolean) = withContext(Dispatchers.IO) {
        cache.setEnabled(enabled)
    }

    // ---- 帖子 / 搜索 ---------------------------------------------------------

    override suspend fun threadGet(tid: Int): PluginThreadDetail = withContext(Dispatchers.IO) {
        if (tid <= 0) return@withContext PluginThreadDetail(ok = false, message = "tid 必须是正整数")
        try {
            val detail = forum.getThreadDetail(tid, 1)
            var truncated = false
            val posts = ArrayList<PluginThreadPost>(minOf(detail.posts.size, PluginUiApi.MAX_THREAD_POSTS))
            detail.posts.forEachIndexed { index, post ->
                if (index >= PluginUiApi.MAX_THREAD_POSTS) {
                    truncated = true
                    return@forEachIndexed
                }
                val plain = ForumBodyParser.plainText(post.contentHtml).trim()
                if (plain.length > PluginUiApi.MAX_POST_CHARS) truncated = true
                posts += PluginThreadPost(
                    floor = post.floor ?: if (post.isOp) 0 else index + 1,
                    author = post.authorName,
                    time = post.timeText.orEmpty(),
                    text = plain.take(PluginUiApi.MAX_POST_CHARS),
                )
            }
            PluginThreadDetail(
                ok = true,
                title = detail.title,
                forum = detail.forumName,
                posts = posts,
                truncated = truncated,
            )
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (login: ForumLoginRequiredException) {
            PluginThreadDetail(ok = false, message = "这个帖子需要登录后才能读取")
        } catch (error: Exception) {
            Timber.tag(TAG).w(error, "plugin thread %d failed", tid)
            PluginThreadDetail(ok = false, message = error.message ?: "读取帖子失败")
        }
    }

    override suspend fun threadList(fid: Int, page: Int): PluginThreadList = withContext(Dispatchers.IO) {
        if (fid <= 0) return@withContext PluginThreadList(ok = false, message = "fid 必须是正整数")
        try {
            val result = forum.getThreads(fid = fid, page = page.coerceAtLeast(1))
            PluginThreadList(
                ok = true,
                rows = result.threads.toPluginRows(),
                page = result.page,
                totalPages = result.totalPages,
            )
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (login: ForumLoginRequiredException) {
            PluginThreadList(ok = false, message = "这个版块需要登录后才能读取")
        } catch (error: Exception) {
            Timber.tag(TAG).w(error, "plugin board %d listing failed", fid)
            PluginThreadList(ok = false, message = error.message ?: "读取版块失败")
        }
    }

    override suspend fun threadSearch(keyword: String, page: Int): PluginThreadList =
        withContext(Dispatchers.IO) {
            val query = keyword.trim()
            if (query.isEmpty()) return@withContext PluginThreadList(ok = false, message = "关键词不能为空")
            try {
                val result = forum.searchThreads(query, page.coerceAtLeast(1))
                PluginThreadList(
                    ok = true,
                    rows = result.threads.toPluginRows(),
                    page = result.page,
                    totalPages = result.totalPages,
                )
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (login: ForumLoginRequiredException) {
                // Search is the one screen the site gates before rendering anything (rule 18).
                PluginThreadList(ok = false, message = "搜索需要登录后才能使用")
            } catch (error: Exception) {
                Timber.tag(TAG).w(error, "plugin search failed")
                PluginThreadList(ok = false, message = error.message ?: "搜索失败")
            }
        }

    // ---- 版块 ---------------------------------------------------------------

    override suspend fun boardsList(): PluginBoardList = withContext(Dispatchers.IO) {
        try {
            val forums = forum.getHome().forums
            val prefs = boardPreferences.preferences.first()
            val hidden = prefs.hiddenFidSet
            val arranged = arrangeForums(forums, prefs, includeHidden = true)
            PluginBoardList(
                ok = true,
                boards = arranged.map { PluginBoard(fid = it.fid, name = it.name, hidden = it.fid in hidden) },
            )
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Exception) {
            Timber.tag(TAG).w(error, "plugin board list failed")
            PluginBoardList(ok = false, message = error.message ?: "读取板块失败")
        }
    }

    override suspend fun boardsMove(fid: Int, position: Int): Boolean = withContext(Dispatchers.IO) {
        if (fid <= 0) return@withContext false
        try {
            val forums = forum.getHome().forums
            if (forums.none { it.fid == fid }) return@withContext false
            val prefs = boardPreferences.preferences.first()
            val order = arrangeForums(forums, prefs, includeHidden = true)
                .map { it.fid }
                .toMutableList()
            if (!order.remove(fid)) return@withContext false
            order.add(position.coerceIn(0, order.size), fid)
            boardPreferences.update { it.copy(orderedFids = order.toList()) }
            true
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Exception) {
            Timber.tag(TAG).w(error, "plugin board move failed")
            false
        }
    }

    override suspend fun boardsSetHidden(fid: Int, hidden: Boolean): Boolean =
        withContext(Dispatchers.IO) {
            if (fid <= 0) return@withContext false
            try {
                val forums = forum.getHome().forums
                if (forums.none { it.fid == fid }) return@withContext false
                boardPreferences.update { current ->
                    val next = if (hidden) {
                        (current.hiddenFids + fid).distinct()
                    } else {
                        current.hiddenFids.filterNot { it == fid }
                    }
                    current.copy(hiddenFids = next)
                }
                true
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                Timber.tag(TAG).w(error, "plugin board hide failed")
                false
            }
        }

    // ---- 用户 ---------------------------------------------------------------

    override suspend fun userMe(): PluginUser = withContext(Dispatchers.IO) {
        val session = forum.session.value
        val user = session.user
        PluginUser(
            uid = user?.uid ?: 0,
            name = user?.name.orEmpty(),
            isLoggedIn = session.isLoggedIn,
        )
    }

    // ---- MCP 服务 -----------------------------------------------------------

    override suspend fun mcpStatus(): PluginMcpStatus = withContext(Dispatchers.IO) {
        val prefs = appSettings.preferencesFlow.first()
        val state = mcp.state.value
        PluginMcpStatus(
            enabled = prefs.mcpServerEnabled,
            port = prefs.mcpServerPort,
            running = state.running && state.port == prefs.mcpServerPort,
            message = state.error.orEmpty(),
        )
    }

    override suspend fun mcpSetEnabled(enabled: Boolean) = withContext(Dispatchers.IO) {
        // Only the preference is written: McpServerController owns the socket and reconciles it
        // from the settings flow (rule 38), so a plugin can never bind a port itself.
        appSettings.putBoolean(BooleanSetting.McpServerEnabled, enabled)
    }

    override suspend fun mcpSetPort(port: Int): Boolean = withContext(Dispatchers.IO) {
        if (!McpEndpoint.isValidPort(port)) return@withContext false
        appSettings.putInt(IntSetting.McpServerPort, port)
        true
    }

    override suspend fun mcpTools(): List<PluginMcpTool> = McpToolCatalog.tools.map { tool ->
        PluginMcpTool(name = tool.name, description = tool.description)
    }

    // ---- 私信 / 提醒 / 收藏 / 草稿 / 资料 / 签到 / 分类（只读） ----------------

    override suspend fun messagesList(): List<PluginMessageRow> = withContext(Dispatchers.IO) {
        try {
            forum.getConversations(1).map { conversation ->
                PluginMessageRow(
                    uid = conversation.uid,
                    name = conversation.name,
                    lastMessage = conversation.lastPreview.orEmpty(),
                    time = conversation.lastTimeText.orEmpty(),
                )
            }
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (login: ForumLoginRequiredException) {
            Timber.tag(TAG).i("plugin messages list needs a session")
            emptyList()
        } catch (error: Exception) {
            Timber.tag(TAG).w(error, "plugin messages list failed")
            emptyList()
        }
    }

    override suspend fun messagesConversation(uid: Int): List<PluginMessageBubble> =
        withContext(Dispatchers.IO) {
            if (uid <= 0) return@withContext emptyList()
            try {
                forum.getConversation(uid, 1).messages
                    .takeLast(PluginUiApi.MAX_CONVERSATION_MESSAGES)
                    .map { message ->
                        PluginMessageBubble(
                            fromMe = message.isMine,
                            sender = message.fromName,
                            time = message.timeText.orEmpty(),
                            text = ForumBodyParser.plainText(message.contentHtml).trim()
                                .take(PluginUiApi.MAX_CONVERSATION_CHARS),
                        )
                    }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (login: ForumLoginRequiredException) {
                Timber.tag(TAG).i("plugin conversation %d needs a session", uid)
                emptyList()
            } catch (error: Exception) {
                Timber.tag(TAG).w(error, "plugin conversation %d failed", uid)
                emptyList()
            }
        }

    override suspend fun noticesList(kind: String): List<PluginNoticeRow> = withContext(Dispatchers.IO) {
        val tab = when (kind.trim().lowercase()) {
            "interactive", "reply" -> ForumNoticeTab.Reply
            "mypost", "myposts" -> ForumNoticeTab.MyPost
            else -> ForumNoticeTab.System
        }
        try {
            forum.getNotices(tab, 1).notices.map { notice ->
                PluginNoticeRow(
                    tid = notice.tid ?: 0,
                    title = notice.threadTitle,
                    time = notice.timeText.orEmpty(),
                )
            }
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (login: ForumLoginRequiredException) {
            Timber.tag(TAG).i("plugin notices %s needs a session", kind)
            emptyList()
        } catch (error: Exception) {
            Timber.tag(TAG).w(error, "plugin notices %s failed", kind)
            emptyList()
        }
    }

    override suspend fun favoritesList(): List<PluginFavoriteRow> = withContext(Dispatchers.IO) {
        try {
            forum.getFavorites(1).map { favorite ->
                PluginFavoriteRow(
                    tid = favorite.tid ?: 0,
                    title = favorite.title,
                    time = favorite.timeText.orEmpty(),
                )
            }
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (login: ForumLoginRequiredException) {
            Timber.tag(TAG).i("plugin favorites need a session")
            emptyList()
        } catch (error: Exception) {
            Timber.tag(TAG).w(error, "plugin favorites failed")
            emptyList()
        }
    }

    override suspend fun draftsList(): List<PluginDraftRow> = withContext(Dispatchers.IO) {
        try {
            draftService.getDrafts(1).drafts.map { draft ->
                PluginDraftRow(
                    tid = draft.tid,
                    title = draft.title,
                    forum = draft.forumName,
                    time = draft.timeText.orEmpty(),
                )
            }
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (login: ForumLoginRequiredException) {
            Timber.tag(TAG).i("plugin drafts need a session")
            emptyList()
        } catch (error: Exception) {
            Timber.tag(TAG).w(error, "plugin drafts failed")
            emptyList()
        }
    }

    override suspend fun profileGet(uid: Int): PluginProfile = withContext(Dispatchers.IO) {
        if (uid <= 0) {
            return@withContext PluginProfile(uid = uid, message = "uid 必须是正整数")
        }
        try {
            val profile = forum.getUserProfileDetail(uid)
            PluginProfile(
                uid = profile.uid,
                name = profile.name,
                level = profile.levelText,
                credits = profile.credits,
                posts = profile.threadCount,
                replies = profile.replyCount,
                following = profile.followingCount,
                followers = profile.followerCount,
                signature = profile.signature,
            )
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (login: ForumLoginRequiredException) {
            PluginProfile(uid = uid, message = "这个资料页需要登录后才能读取")
        } catch (error: Exception) {
            Timber.tag(TAG).w(error, "plugin profile %d failed", uid)
            PluginProfile(uid = uid, message = error.message ?: "读取资料失败")
        }
    }

    override suspend fun signinStatus(): PluginSignInStatus = withContext(Dispatchers.IO) {
        try {
            val state = forum.getSignInState()
            PluginSignInStatus(
                signedIn = state.alreadySignedToday,
                rank = state.todayRank ?: 0,
                days = state.streakDays ?: 0,
                message = state.resultMessage.orEmpty(),
            )
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (login: ForumLoginRequiredException) {
            PluginSignInStatus(message = "签到需要登录")
        } catch (error: Exception) {
            Timber.tag(TAG).w(error, "plugin signin status failed")
            PluginSignInStatus(message = error.message ?: "读取签到状态失败")
        }
    }

    override suspend fun boardsCategories(fid: Int): List<PluginBoardCategory> =
        withContext(Dispatchers.IO) {
            if (fid <= 0) return@withContext emptyList()
            try {
                // The category strip is printed by the same board response, so this is one read of
                // the existing repository, never a second request path.
                forum.getThreads(fid, 1).categories.map { category ->
                    PluginBoardCategory(typeId = category.typeId, name = category.name)
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (login: ForumLoginRequiredException) {
                Timber.tag(TAG).i("plugin board %d categories need a session", fid)
                emptyList()
            } catch (error: Exception) {
                Timber.tag(TAG).w(error, "plugin board %d categories failed", fid)
                emptyList()
            }
        }

    // ---- helpers ------------------------------------------------------------

    private fun List<io.rune.mt.forum.domain.forum.model.ForumThread>.toPluginRows(): List<PluginThreadRow> =
        map { thread ->
            PluginThreadRow(
                tid = thread.tid,
                title = thread.title,
                author = thread.authorName,
                replies = thread.replyCount,
                time = thread.timeText.orEmpty(),
            )
        }

    private fun CommentFilterRuleType.toWireName(): String = when (this) {
        CommentFilterRuleType.KEYWORD -> "keyword"
        CommentFilterRuleType.REGEX -> "regex"
    }

    private fun String.toRuleType(): CommentFilterRuleType =
        if (equals("regex", ignoreCase = true)) CommentFilterRuleType.REGEX else CommentFilterRuleType.KEYWORD

    private fun CommentFilterRuleError.displayMessage(): String = when (this) {
        CommentFilterRuleError.BLANK_PATTERN -> "规则内容不能为空"
        CommentFilterRuleError.PATTERN_TOO_LONG -> "规则长度超过 200 字"
        CommentFilterRuleError.INVALID_REGEX -> "正则表达式不合法"
        CommentFilterRuleError.TOO_MANY_RULES -> "规则数量已达上限（50 条）"
        CommentFilterRuleError.STORAGE_FAILED -> "保存失败"
    }

    private companion object {
        const val TAG = "PluginUiApi"
    }
}