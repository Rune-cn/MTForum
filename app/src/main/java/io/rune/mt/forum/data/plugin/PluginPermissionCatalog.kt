// SPDX-License-Identifier: GPL-3.0-only
package io.rune.mt.forum.data.plugin

import io.rune.mt.forum.domain.plugin.PluginPermissions

/**
 * The **data-layer** half of the permission vocabulary: id → Chinese display name + one-line
 * explanation.
 *
 * Why the names live here and not in the manifest: the manifest is written by a third-party
 * plugin author and may be English or machine-translated. The sentence the user is asked to agree
 * to has to come from the host, so the host owns the wording. Screens read the **three-language
 * resources** (`plugin_permission_<id>` / `plugin_permission_<id>_desc`) and only fall back to
 * this table for an id this build has no resource for (a plugin written against a newer host).
 *
 * The runner also uses the table for the deny message wording so logs and toasts read the same
 * way regardless of who asks.
 */
object PluginPermissionCatalog {

    /** One permission: its stable id, Chinese name and the one sentence a consent dialog shows. */
    data class Entry(
        val id: String,
        val nameZh: String,
        val descriptionZh: String,
    )

    val entries: List<Entry> = listOf(
        Entry(
            id = PluginPermissions.NETWORK,
            nameZh = "网络访问",
            descriptionZh = "通过 App 的会话与反爬通道发起网络请求（只会读写你已经能访问的站点内容）",
        ),
        Entry(
            id = PluginPermissions.SESSION,
            nameZh = "登录状态",
            descriptionZh = "读取你的登录状态，并以你的身份访问论坛（看帖、搜索、板块信息）",
        ),
        Entry(
            id = PluginPermissions.STORAGE,
            nameZh = "本机数据",
            descriptionZh = "读写本机数据：插件自己的键值、浏览历史、评论屏蔽规则与帖子缓存",
        ),
        Entry(
            id = PluginPermissions.IMAGE_HOST,
            nameZh = "图床",
            descriptionZh = "把图片上传到 MT 图床（img.binmt.cc），返回可直接插入正文的链接",
        ),
        Entry(
            id = PluginPermissions.UI,
            nameZh = "界面操作",
            descriptionZh = "打开 App 内的帖子页、弹出确认框，以及控制宿主功能（例如 MCP 服务）",
        ),
        Entry(
            id = PluginPermissions.NOTIFY,
            nameZh = "通知",
            descriptionZh = "从插件向 App 发送一条通知（标题 + 正文）",
        ),
    )

    private val byId: Map<String, Entry> = entries.associateBy { it.id }

    /** The entry for [id], or `null` when this build does not know it. */
    fun entry(id: String): Entry? = byId[id.trim().lowercase()]

    /** Chinese name of [id]; an unknown id falls back to the raw id so nothing renders blank. */
    fun nameZh(id: String): String = entry(id)?.nameZh ?: id

    /** Chinese explanation of [id]; an unknown id has none. */
    fun descriptionZh(id: String): String = entry(id)?.descriptionZh.orEmpty()

    /** The canonical order of the known ids, used to present a consent list consistently. */
    val orderedIds: List<String> = entries.map { it.id }

    /** The entries of [ids] in canonical order, unknown ids dropped. */
    fun entriesOf(ids: Iterable<String>): List<Entry> {
        val wanted = ids.mapNotNull { entry(it)?.id }.toSet()
        return entries.filter { it.id in wanted }
    }
}
