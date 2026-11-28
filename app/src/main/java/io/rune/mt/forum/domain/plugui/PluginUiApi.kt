// SPDX-License-Identifier: GPL-3.0-only
package io.rune.mt.forum.domain.plugui

/**
 * The **host data API** a plugin reaches through `ctx.api`.
 *
 * Plugins describe UI and ask the app for data; they never touch Android or the site directly.
 * Every method here bridges to an existing repository, so a plugin can only do what the app already
 * does — no second storage, no second HTTP client:
 *
 *  - `api.history.*`   → [io.rune.mt.forum.domain.forum.repository.ForumThreadHistoryRepository]
 *  - `api.filter.*`    → [io.rune.mt.forum.domain.forum.repository.CommentFilterRepository]
 *  - `api.cache.*`     → `ForumThreadCacheRepository`（ui/page/forum）
 *
 * All methods are `suspend`; the Lua host calls them through `runBlocking(Dispatchers.IO)`, exactly
 * like the pre-existing `ctx.forum` / `ctx.http` namespaces. A data-layer failure is surfaced to
 * the plugin (a `{ ok = false, error = … }` result where the method can fail), never as a crash.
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
