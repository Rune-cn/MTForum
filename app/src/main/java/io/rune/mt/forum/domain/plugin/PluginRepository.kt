// SPDX-License-Identifier: GPL-3.0-only
package io.rune.mt.forum.domain.plugin

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

/**
 * The plugin surface the 设置 → 插件 page and the app start use.
 *
 * Three things live behind it, and they are deliberately separate:
 *
 *  - **the catalogue** ([availableManifests]): whatever the remote `plugins.json` currently
 *    lists. A failed fetch is not an error state for the screen — the installed plugins stay
 *    usable, the reason is reported through [catalogError] and shown as a single line;
 *  - **the install state** ([installedPlugins]): a DataStore document that stores the whole
 *    manifest, so an installed plugin never depends on the remote list being reachable again;
 *  - **execution** ([run]): Lua scripts go through the Lua host in `data/plugin`; their declarative
 *    screens render through [io.rune.mt.forum.ui.page.plugin].
 *
 * Nothing here throws to the UI: [run] reports a failure as a [PluginRunResult], and the store
 * methods are best-effort in the sense that a broken document degrades to "no plugins", never
 * to a crashing screen (the same tolerance rule as the draft / filter stores).
 */
interface PluginRepository {

    /** Installed plugins, in install order. */
    val installedPlugins: Flow<List<InstalledPlugin>>

    /** Where the remote `plugins.json` is read from (owner / repo / branch). */
    val repositoryConfig: Flow<PluginRepositoryConfig>

    /** Why the last catalogue fetch failed, or `null` when it succeeded. */
    val catalogError: StateFlow<String?>

    /** Last run per plugin id, so a card survives a restart. */
    val runRecords: Flow<Map<String, PluginRunRecord>>

    /** The newest-first run log across all plugins (bounded; see the store). */
    val pluginLogs: Flow<List<PluginLogEntry>>

    /**
     * Persisted run log lines; called by the repository itself and by the Lua host.
     *
     * Every level is stored (the document is capped, not filtered): the 运行日志 page filters by
     * exact severity on screen, so dropping DEBUG at write time would leave its 调试 chip empty
     * forever. A run contributes one summary line plus each `ctx.log` line it produced.
     */
    suspend fun appendPluginLog(entries: List<PluginLogEntry>)

    suspend fun clearPluginLogs()

    /**
     * The remote catalogue, deduplicated by id.
     *
     * A failed fetch (offline, 404, bad JSON, the 15 s cap) returns an empty list and publishes the
     * reason on [catalogError]; it never propagates an exception.
     */
    suspend fun availableManifests(): List<PluginManifest>

    /** Installed plugins as a one-shot list (the start-up and run paths). */
    suspend fun installed(): List<InstalledPlugin>

    /**
     * Installs [manifest], replacing an installed copy with the same id.
     *
     * [grantedPermissions] is what the user agreed to in the install dialog. It defaults to the
     * manifest's own [PluginManifest.declaredPermissions]: consent is the install screen's job, so
     * the JSON importer (and tests) simply consent to the declaration.
     *
     * @throws IllegalArgumentException when the manifest is unusable (blank/unsafe id, no script,
     *   or a script above [PluginManifest.MAX_SCRIPT_LENGTH]).
     */
    suspend fun install(
        manifest: PluginManifest,
        grantedPermissions: List<String> = manifest.declaredPermissions,
    )

    /**
     * Replaces the grant set of an installed plugin (插件详情 → 撤销 / 授权).
     *
     * The manifest keeps declaring the permission, so revoking is reversible; a revoked permission
     * makes the matching `ctx` calls answer `{ok=false, message="缺少权限 …"}` on the next run
     * while the plugin and its screen stay installed.
     */
    suspend fun setGrantedPermissions(id: String, grantedPermissions: List<String>)

    /** Removes the plugin, its run record and its per-plugin key/value store. */
    suspend fun uninstall(id: String)

    /** Flips the switch of an installed plugin; a no-op for an id that is not installed. */
    suspend fun setEnabled(id: String, enabled: Boolean)

    /**
     * Runs one plugin's legacy `onRun` hook.
     *
     * UI plugins are opened through [io.rune.mt.forum.ui.navigation.Route.PluginScreen] instead;
     * this stays for background scripts. Every outcome — including a script error — is a result,
     * never an exception.
     */
    suspend fun run(id: String): PluginRunResult

    /** Saves the owner/repo/branch of the remote catalogue. */
    suspend fun setRepositoryConfig(config: PluginRepositoryConfig)

    /**
     * Installs every plugin in a picked `.json` document.
     *
     * The document may be a [PluginPackage], a bare list of manifests or a single manifest. The
     * script text is copied into the install state; the picked file is never referenced again.
     */
    suspend fun installFromJson(raw: String): PluginImportResult

    /**
     * Runs `onAppStart(ctx)` of every enabled script plugin, one by one.
     *
     * Called once per process from `App`; each plugin is isolated, so a throwing script cannot
     * stop the next one or the app.
     */
    suspend fun runEnabledOnAppStart()
}