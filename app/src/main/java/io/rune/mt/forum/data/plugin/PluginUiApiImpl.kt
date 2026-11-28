// SPDX-License-Identifier: GPL-3.0-only
package io.rune.mt.forum.data.plugin

import io.rune.mt.forum.domain.forum.model.CommentFilterRuleError
import io.rune.mt.forum.domain.forum.model.CommentFilterRuleType
import io.rune.mt.forum.domain.forum.model.InvalidCommentFilterRuleException
import io.rune.mt.forum.domain.forum.repository.CommentFilterRepository
import io.rune.mt.forum.domain.forum.repository.ForumThreadHistoryRepository
import io.rune.mt.forum.domain.plugui.PluginCacheStats
import io.rune.mt.forum.domain.plugui.PluginFilterAddResult
import io.rune.mt.forum.domain.plugui.PluginFilterItem
import io.rune.mt.forum.domain.plugui.PluginFilterSettings
import io.rune.mt.forum.domain.plugui.PluginHistoryItem
import io.rune.mt.forum.domain.plugui.PluginUiApi
import io.rune.mt.forum.ui.page.forum.ForumThreadCacheRepository
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import timber.log.Timber

/**
 * [PluginUiApi] over the three existing repositories.
 *
 * This class is the whole "host data API" of a plugin: it adds **no** storage and **no** network
 * path, it only adapts what the app already owns into the plain shapes a Lua script can read.
 * All three stores are device-local, so nothing here has a login gate.
 *
 * Blocking DataStore / file reads go through [Dispatchers.IO] (rule 2), and the Lua host calls
 * these methods from a `runBlocking(Dispatchers.IO)` bridge.
 */
class PluginUiApiImpl(
    private val history: ForumThreadHistoryRepository,
    private val filter: CommentFilterRepository,
    private val cache: ForumThreadCacheRepository,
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
