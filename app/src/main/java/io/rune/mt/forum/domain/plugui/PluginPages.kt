// SPDX-License-Identifier: GPL-3.0-only
package io.rune.mt.forum.domain.plugui

/**
 * The pages a plugin may ask the host to open through `ctx.ui.open(page, args?)`.
 *
 * This is the **data-layer vocabulary only**: page ids and the arguments each one needs. The
 * actual `Route` lives in `ui/navigation` and is resolved by the plugin screen (the single
 * subscriber of [io.rune.mt.forum.data.plugin.PluginUiBridge]); the data layer never holds a
 * Navigator (rule 41).
 *
 * `mcp` is deliberately absent: the native MCP page lost its NavDisplay entry when the
 * `mcp-server` plugin took over its control surface (rule 38), so a plugin controls MCP through
 * `ctx.api.mcp.*` instead of navigating to a page that no longer exists. `boardManager` stays:
 * [io.rune.mt.forum.ui.navigation.Route.BoardSettings] still has its entry.
 */
object PluginPages {

    /** The shell's 论坛 home tab (the app's home). */
    const val HOME = "home"

    /** A board listing. Requires `fid`; `name` is the title shown before the list loads. */
    const val FORUM = "forum"

    /** A thread page. Requires `tid`; `title` is the pre-known title. */
    const val THREAD = "thread"

    /** In-forum search. Requires `keyword`. */
    const val SEARCH = "search"

    /** The shell's 消息 tab (私信 + 提醒 tabs). */
    const val MESSAGES = "messages"

    /** The 提醒 inbox page. */
    const val NOTICES = "notices"

    /** The signed-in user's favourites. */
    const val FAVORITES = "favorites"

    /** The signed-in user's site drafts. */
    const val DRAFTS = "drafts"

    /** A user's public profile. Requires `uid`; `name` is the fallback title. */
    const val PROFILE = "profile"

    /** The shell's 设置 (偏好设置) tab. */
    const val SETTINGS = "settings"

    /** The login page. */
    const val LOGIN = "login"

    /** 设置 → 插件 (the plugin centre). */
    const val PLUGINS = "plugins"

    /** The plugin run log page. */
    const val LOGS = "logs"

    /** 板块管理 (still a native page). */
    const val BOARD_MANAGER = "boardManager"

    /** Every id a plugin may pass to `ctx.ui.open`, in documentation order. */
    val all: List<String> = listOf(
        HOME,
        FORUM,
        THREAD,
        SEARCH,
        MESSAGES,
        NOTICES,
        FAVORITES,
        DRAFTS,
        PROFILE,
        SETTINGS,
        LOGIN,
        PLUGINS,
        LOGS,
        BOARD_MANAGER,
    )

    /** True when [page] is one of [all] (trimmed, case-insensitive). */
    fun isKnown(page: String): Boolean = page.trim().lowercase() in all

    /**
     * The arguments [page] cannot open without.
     *
     * Validation happens here (not in the UI) so a plugin gets the same honest
     * `{ ok = false, message = … }` whether or not a plugin screen happens to be open.
     */
    fun validate(page: String, args: Map<String, String>): String? {
        val id = page.trim().lowercase()
        if (id !in all) return "未知页面：$page"
        val required = when (id) {
            FORUM -> listOf("fid")
            THREAD -> listOf("tid")
            PROFILE -> listOf("uid")
            SEARCH -> listOf("keyword")
            else -> emptyList()
        }
        for (key in required) {
            if (args[key].isNullOrBlank()) return "缺少参数 $key"
        }
        when (id) {
            FORUM -> if ((args["fid"]?.toIntOrNull() ?: 0) <= 0) return "fid 必须是正整数"
            THREAD -> if ((args["tid"]?.toIntOrNull() ?: 0) <= 0) return "tid 必须是正整数"
            PROFILE -> if ((args["uid"]?.toIntOrNull() ?: 0) <= 0) return "uid 必须是正整数"
        }
        return null
    }
}
