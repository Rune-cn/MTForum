// SPDX-License-Identifier: GPL-3.0-only
package io.rune.mt.forum.domain.plugin

/**
 * The permission vocabulary a plugin may declare in its manifest.
 *
 * The model is deliberately **small and closed**: six ids, each one naming a host capability a
 * script can otherwise only reach through `ctx`. There is no wildcard and no "all": a manifest
 * that lists nothing is a plugin that may describe a screen and log, and nothing else (rule 41).
 *
 * Enforcement happens in the Lua host ([io.rune.mt.forum.data.plugin.PluginRunner]): every gated
 * namespace checks the *granted* set (`InstalledPlugin.grantedPermissions`, i.e. what the user
 * consented to) rather than the declared set, so revoking a permission in 插件详情 takes effect
 * on the next run without touching the manifest.
 *
 * | id | grants | gated `ctx` surface |
 * |---|---|---|
 * | `network` | 发起网络请求 | `ctx.http.get/postForm` |
 * | `session` | 读登录态、以登录身份访问论坛 | `ctx.forum.*`, `ctx.api.threads/search/boards/user/messages/notices/favorites/drafts/profile/signin` |
 * | `storage` | 读写本机数据 | `ctx.storage.*`, `ctx.api.history/filter/cache` |
 * | `image_host` | 上传图片到图床 | `ctx.imageHost.uploadBase64` |
 * | `ui` | 打开宿主页面、弹确认、控制宿主功能 | `ctx.nav.openThread`, `ctx.ui.open`, `ctx.confirm`, `ctx.api.mcp.*` |
 * | `notify` | 发通知 | `ctx.notify` |
 *
 * Chinese display names live in the data layer ([io.rune.mt.forum.data.plugin.PluginPermissionCatalog])
 * and on screen come from the three-language resources (`plugin_permission_*`).
 */
object PluginPermissions {

    /** Outbound HTTP through the host's cookie-aware client. */
    const val NETWORK = "network"

    /** The forum session: login state, sign-in, forum reads made as the signed-in user. */
    const val SESSION = "session"

    /** Device-local stores: the per-plugin key/value store and the host's local documents. */
    const val STORAGE = "storage"

    /** Uploading a picture to the MT 图床. */
    const val IMAGE_HOST = "image_host"

    /** Host-level UI: opening a thread page, asking for confirmation, controlling host features. */
    const val UI = "ui"

    /** The host's notification surface (`ctx.notify`). */
    const val NOTIFY = "notify"

    /** Every id the host understands, in the order the consent dialog lists them. */
    val all: List<String> = listOf(NETWORK, SESSION, STORAGE, IMAGE_HOST, UI, NOTIFY)

    /** True when [id] is one of [all] (trimmed, case-insensitive). */
    fun isKnown(id: String): Boolean = all.any { it == id.trim().lowercase() }

    /**
     * Canonical form of a declared list: trimmed, lower-cased, unknown ids dropped, duplicates
     * removed, declaration order kept.
     *
     * Unknown ids are dropped instead of failing the install: a plugin written for a newer host
     * keeps working for the capabilities this build understands.
     */
    fun normalize(ids: Iterable<String>): List<String> {
        val seen = LinkedHashSet<String>()
        ids.forEach { raw ->
            val id = raw.trim().lowercase()
            if (id in all) seen.add(id)
        }
        return seen.toList()
    }

    /**
     * The one line a denied call returns to a script.
     *
     * A script that ignores `ok` sees the reason in `message`; the host never throws for a missing
     * permission (rule 41: nothing a plugin does may crash the app).
     */
    fun missingMessage(permission: String): String =
        "缺少权限 " + permission + "（请在插件详情里授权）"
}

/**
 * What one installed plugin is currently allowed to do.
 *
 * [granted] is `null` for a plugin installed **before** the permission model existed: those were
 * installed without a consent dialog, so the host keeps them running unrestricted instead of
 * silently breaking an already-installed script. A freshly installed plugin always has a concrete
 * (possibly empty) set, because install writes the manifest's own declarations only after the user
 * agreed.
 */
data class PluginAccess(private val granted: Set<String>?) {

    /** True when this is a legacy install that predates permissions. */
    val isUnrestricted: Boolean get() = granted == null

    /** The concrete granted set, or every known permission for a legacy install. */
    val effective: Set<String> get() = granted ?: PluginPermissions.all.toSet()

    /** Whether a gated call may run. */
    fun allows(permission: String): Boolean = granted == null || permission in granted

    /** A copy with [permission] granted (used when the user re-authorises one in 插件详情). */
    fun withGranted(permission: String): PluginAccess =
        PluginAccess((granted ?: PluginPermissions.all.toSet()) + permission)

    /** A copy with [permission] revoked. */
    fun withRevoked(permission: String): PluginAccess =
        PluginAccess((granted ?: PluginPermissions.all.toSet()) - permission)

    /** The granted permissions as a list, in the manifest's declaration order where possible. */
    fun grantedList(): List<String> =
        (granted ?: PluginPermissions.all.toSet()).toList().sortedBy { PluginPermissions.all.indexOf(it) }

    companion object {
        /** A legacy install: no consent was ever asked, so nothing is restricted. */
        val Unrestricted = PluginAccess(null)

        /** The access of an installed plugin, honouring the legacy `null` semantics above. */
        fun of(plugin: InstalledPlugin): PluginAccess =
            plugin.grantedPermissions?.let { PluginAccess(it.toSet()) } ?: Unrestricted

        /** Access from a concrete grant list (a fresh install, after consent). */
        fun ofGranted(permissions: Iterable<String>): PluginAccess =
            PluginAccess(PluginPermissions.normalize(permissions).toSet())
    }
}
