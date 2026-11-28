// SPDX-License-Identifier: GPL-3.0-only
package io.rune.mt.forum.ui.page.miuix.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.rune.mt.forum.domain.plugin.InstalledPlugin
import io.rune.mt.forum.domain.plugin.PluginAccess
import io.rune.mt.forum.domain.plugin.PluginLogEntry
import io.rune.mt.forum.domain.plugin.PluginManifest
import io.rune.mt.forum.domain.plugin.PluginRepository
import io.rune.mt.forum.domain.plugin.PluginRepositoryConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import timber.log.Timber

/**
 * One card on the 插件 page: an installed script plugin plus its enable switch and grants.
 *
 * [grantedPermissions] mirrors the install state: `null` means a plugin installed before the
 * permission model existed (see [PluginAccess]), otherwise it is exactly what the user agreed to.
 */
data class ForumPluginCard(
    val manifest: PluginManifest,
    val enabled: Boolean,
    val grantedPermissions: List<String>?,
) {
    /** Whether [permission] is currently granted (legacy installs grant everything). */
    fun isGranted(permission: String): Boolean =
        PluginAccess.of(InstalledPlugin(manifest = manifest, grantedPermissions = grantedPermissions))
            .allows(permission)

    /** Declared permissions that are actually granted, in manifest order. */
    val grantedList: List<String> get() = manifest.declaredPermissions.filter { isGranted(it) }
}

/**
 * State of the 插件 page.
 *
 * [cards] are the installed plugins (in install order) and [available] is the remote catalogue
 * minus what is installed — i.e. exactly the rows that still need an 安装 button.
 */
data class ForumPluginState(
    val isLoading: Boolean = true,
    val isRefreshing: Boolean = false,
    val cards: List<ForumPluginCard> = emptyList(),
    val available: List<PluginManifest> = emptyList(),
    val config: PluginRepositoryConfig = PluginRepositoryConfig(),
    /** Why the last remote fetch failed; installed plugins stay usable. */
    val catalogError: String? = null,
    /** One-shot line for the page's Toast (install/uninstall outcome). */
    val message: String? = null,
)

/**
 * Backs 设置 → 插件.
 *
 * A plugin is a **declarative UI package**: the card opens
 * [io.rune.mt.forum.ui.navigation.Route.PluginScreen], which renders whatever the script's
 * `screen(ctx)` returns. There is no "打开原生页" path any more — the five former built-in cards
 * are gone, and the settings page's 论坛 section keeps only 我的收藏 / 草稿 (rule 41).
 *
 * The catalogue is a shop window, not a dependency: when the fetch fails, the installed cards stay
 * on screen and [ForumPluginState.catalogError] is published as a single line. Nothing here throws
 * to the UI.
 */
class ForumPluginViewModel(
    private val repository: PluginRepository,
) : ViewModel() {

    private val _state = MutableStateFlow(ForumPluginState())
    val state: StateFlow<ForumPluginState> = _state.asStateFlow()

    /**
     * Newest-first run log across every plugin (bounded by the store).
     *
     * The card page no longer renders it — 运行日志 is its own page (Route.PluginLogs) — but the
     * flow stays here so the plugin centre can tell whether anything ran at all if it ever needs to.
     */
    val pluginLogs: StateFlow<List<PluginLogEntry>> = repository.pluginLogs
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    /** Latest snapshots; the publish step is the only place that builds cards out of them. */
    private var installed: List<InstalledPlugin> = emptyList()
    private var catalog: List<PluginManifest> = emptyList()

    init {
        viewModelScope.launch {
            repository.installedPlugins.collect { list ->
                installed = list
                publish()
            }
        }
        viewModelScope.launch {
            repository.repositoryConfig.collect { config ->
                _state.update { it.copy(config = config) }
            }
        }
        refresh()
    }

    /** Re-reads the remote catalogue; the local cards stay on screen while it runs. */
    fun refresh() {
        if (_state.value.isRefreshing) return
        viewModelScope.launch {
            _state.update { current ->
                current.copy(
                    isRefreshing = true,
                    isLoading = current.cards.isEmpty(),
                    catalogError = null,
                )
            }
            try {
                catalog = repository.availableManifests()
                _state.update {
                    it.copy(
                        isRefreshing = false,
                        isLoading = false,
                        catalogError = repository.catalogError.value,
                    )
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                Timber.tag(TAG).w(error, "plugin catalogue refresh failed")
                _state.update {
                    it.copy(
                        isRefreshing = false,
                        isLoading = false,
                        catalogError = error.message ?: "插件清单读取失败",
                    )
                }
            }
            publish()
        }
    }

    /**
     * Installs [manifest] with the permissions the user agreed to in the consent dialog.
     *
     * An empty list is legitimate (a plugin that declares nothing, or a user who agreed to none),
     * so this does not "default to everything" — the page passes exactly what it showed.
     */
    fun install(manifest: PluginManifest, grantedPermissions: List<String>) {
        viewModelScope.launch {
            try {
                repository.install(manifest, grantedPermissions)
                _state.update { it.copy(message = "已安装「" + manifest.name + "」") }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                Timber.tag(TAG).w(error, "plugin %s install failed", manifest.id)
                _state.update { it.copy(message = "安装失败：" + (error.message ?: "未知错误")) }
            }
            publish()
        }
    }

    fun uninstall(manifest: PluginManifest) {
        viewModelScope.launch {
            try {
                repository.uninstall(manifest.id)
                _state.update { it.copy(message = "已卸载「" + manifest.name + "」") }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                Timber.tag(TAG).w(error, "plugin %s uninstall failed", manifest.id)
                _state.update { it.copy(message = "卸载失败：" + (error.message ?: "未知错误")) }
            }
            publish()
        }
    }

    /** Revokes or re-grants one permission (插件详情); the plugin itself stays installed. */
    fun setPermission(card: ForumPluginCard, permission: String, granted: Boolean) {
        val declared = card.manifest.declaredPermissions
        val next = if (granted) {
            (card.grantedList + permission).distinct().filter { it in declared }
        } else {
            card.grantedList.filterNot { it == permission }
        }
        viewModelScope.launch {
            try {
                repository.setGrantedPermissions(card.manifest.id, next)
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                Timber.tag(TAG).w(error, "plugin %s permission change failed", card.manifest.id)
                _state.update { it.copy(message = "保存权限失败") }
            }
            publish()
        }
    }

    fun setEnabled(id: String, enabled: Boolean) {
        viewModelScope.launch {
            try {
                repository.setEnabled(id, enabled)
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                Timber.tag(TAG).w(error, "plugin %s switch failed", id)
                _state.update { it.copy(message = "保存开关失败") }
            }
        }
    }

    /** Saves the owner/repo/branch of the catalogue and reloads it. */
    /** Saves the catalogue from one pasted link, e.g. `https://github.com/Rune-cn/MTForum-Plugins`. */
    fun saveRepositoryUrl(input: String) {
        val parsed = PluginRepositoryConfig.fromUrl(input)
        if (parsed == null) {
            _state.update { it.copy(message = "仓库地址无法识别，示例：https://github.com/owner/repo") }
            return
        }
        saveRepository(parsed.owner, parsed.repo, parsed.branch)
    }

    fun saveRepository(owner: String, repo: String, branch: String) {
        val config = PluginRepositoryConfig(owner = owner, repo = repo, branch = branch).normalized()
        if (!config.isComplete) {
            _state.update { it.copy(message = "owner、仓库、分支都不能为空") }
            return
        }
        viewModelScope.launch {
            try {
                repository.setRepositoryConfig(config)
                _state.update { it.copy(message = "插件仓库已保存", catalogError = null) }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                Timber.tag(TAG).w(error, "plugin repository config save failed")
                _state.update { it.copy(message = "保存失败：" + (error.message ?: "未知错误")) }
                return@launch
            }
            refresh()
        }
    }

    /** Installs every plugin found in a `.json` document picked by the user. */
    fun installFromJson(raw: String) {
        viewModelScope.launch {
            val result = try {
                repository.installFromJson(raw)
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                Timber.tag(TAG).w(error, "plugin import failed")
                _state.update { it.copy(message = "安装失败：" + (error.message ?: "未知错误")) }
                return@launch
            }
            _state.update {
                it.copy(
                    message = result.error?.let { reason -> "安装失败：" + reason }
                        ?: "已安装 " + result.installed + " 个插件",
                )
            }
            if (result.installed > 0) refresh()
        }
    }

    /** Drops the one-shot Toast line once the page has shown it. */
    fun consumeMessage() {
        _state.update { it.copy(message = null) }
    }

    /** Rebuilds the card rows out of the installed snapshot and the catalogue. */
    private fun publish() {
        val cards = installed.map { plugin ->
            ForumPluginCard(
                manifest = plugin.manifest,
                enabled = plugin.enabled,
                grantedPermissions = plugin.grantedPermissions,
            )
        }
        val known = installed.map { it.manifest.id }.toHashSet()
        val available = catalog.filterNot { it.id in known }
        _state.update { it.copy(cards = cards, available = available, isLoading = false) }
    }

    private companion object {
        const val TAG = "ForumPluginVM"
    }
}