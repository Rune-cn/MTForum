// SPDX-License-Identifier: GPL-3.0-only
package io.rune.mt.forum.ui.page.plugin

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.rune.mt.forum.data.plugin.PluginNavigation
import io.rune.mt.forum.data.plugin.PluginRunner
import io.rune.mt.forum.data.plugin.PluginUiBridge
import io.rune.mt.forum.domain.plugin.PluginAccess
import io.rune.mt.forum.domain.plugin.PluginManifest
import io.rune.mt.forum.domain.plugin.PluginRepository
import io.rune.mt.forum.domain.plugin.PluginRunResult
import io.rune.mt.forum.domain.plugui.Button
import io.rune.mt.forum.domain.plugui.Row
import io.rune.mt.forum.domain.plugui.ScreenSpec
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import timber.log.Timber

/** The three body states of a plugin screen; loading / failure / content never share a layout. */
sealed interface PluginScreenBody {
    data object Loading : PluginScreenBody

    data class Loaded(val pluginName: String, val spec: ScreenSpec) : PluginScreenBody

    data class Failed(val reason: String) : PluginScreenBody

    /**
     * A script plugin with no UI (only `main`/`onAppStart`, e.g. 自动签到): the page offers a
     * single 运行 button instead of a dead "no screen(ctx)" error.
     */
    data class ActionOnly(val pluginName: String) : PluginScreenBody
}

/** State of one [PluginScreenPage]. */
data class PluginScreenState(
    val body: PluginScreenBody = PluginScreenBody.Loading,
    /** True while an action is running and the screen is about to be re-rendered. */
    val busy: Boolean = false,
    /** One-shot Toast line (action failure / plugin toast is the plugin's own). */
    val message: String? = null,
)

/**
 * Backs [io.rune.mt.forum.ui.navigation.Route.PluginScreen].
 *
 * The whole page is: find the installed manifest → call `screen(ctx)` → render the returned
 * [ScreenSpec]; on any interaction call `action(ctx, id, data)`, then call `screen(ctx)` again so
 * the plugin stays the single source of truth.
 *
 * Nothing here throws to the UI: a script error, a malformed spec or a failed action becomes
 * [PluginScreenBody.Failed] / [PluginScreenState.message], and the app keeps running (rule 41).
 */
class PluginScreenViewModel(
    private val repository: PluginRepository,
    private val runner: PluginRunner,
    private val uiBridge: PluginUiBridge,
) : ViewModel() {

    private val _state = MutableStateFlow(PluginScreenState())
    val state: StateFlow<PluginScreenState> = _state.asStateFlow()

    /** The confirmation the script is currently blocked on (`ctx.confirm`). */
    val confirmRequest: StateFlow<io.rune.mt.forum.data.plugin.PluginConfirmRequest?> =
        uiBridge.confirmRequest

    /** `ctx.nav` requests; the page turns them into routes. */
    val navigation: SharedFlow<PluginNavigation> = uiBridge.navigation

    private var pluginId: String = ""
    private var manifest: PluginManifest? = null
    /** What the user granted this plugin; the Lua host refuses gated calls outside it. */
    private var access: PluginAccess = PluginAccess.Unrestricted
    private var loaded = false

    /** First load for [pluginId]; repeated composition calls are ignored. */
    fun load(pluginId: String) {
        if (loaded && this.pluginId == pluginId) return
        this.pluginId = pluginId
        loaded = true
        viewModelScope.launch {
            _state.value = PluginScreenState(body = PluginScreenBody.Loading)
            val installed = try {
                repository.installed().firstOrNull { it.manifest.id == pluginId }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                Timber.tag(TAG).w(error, "plugin %s not readable", pluginId)
                _state.value = PluginScreenState(
                    body = PluginScreenBody.Failed(error.message ?: "读取插件失败"),
                )
                return@launch
            }
            val plugin = installed
            if (plugin == null) {
                manifest = null
                access = PluginAccess.Unrestricted
                _state.value = PluginScreenState(body = PluginScreenBody.Failed("插件未安装"))
                return@launch
            }
            manifest = plugin.manifest
            access = PluginAccess.of(plugin)
            render()
        }
    }

    /** Re-runs `screen(ctx)` (the top-bar refresh). */
    fun refresh() {
        if (manifest == null) {
            loaded = false
            load(pluginId)
        } else {
            viewModelScope.launch { render() }
        }
    }

    /** Runs a UI-less script plugin from the [PluginScreenBody.ActionOnly] card. */
    fun runScript() {
        val current = manifest ?: return
        viewModelScope.launch {
            _state.update { it.copy(busy = true) }
            val result = runCatching { repository.run(current.id) }.getOrNull()
            _state.update {
                it.copy(busy = false, message = result?.message ?: "运行失败")
            }
            if (result?.ok == true) render()
        }
    }

    /** The failure card's 重试. */
    fun retry() {
        loaded = false
        load(pluginId)
    }

    /** Tapping a row body with an `actionId`. */
    fun onRowClick(row: Row) {
        val actionId = row.actionId ?: return
        val data = mutableMapOf<String, Any?>()
        if (row.id.isNotBlank()) data["rowId"] = row.id
        performAction(actionId, data)
    }

    /** Flipping a row's switch: always `action(ctx, "toggle", { rowId, key, value })`. */
    fun onToggle(row: Row, checked: Boolean) {
        val data = mutableMapOf<String, Any?>()
        if (row.id.isNotBlank()) data["rowId"] = row.id
        row.toggle?.key?.takeIf { it.isNotBlank() }?.let { data["key"] = it }
        data["value"] = checked
        performAction(ACTION_TOGGLE, data)
    }

    /** Tapping an Actions button; the collected form fields travel with the button id. */
    fun onButton(button: Button, fields: Map<String, String>) {
        val data = mutableMapOf<String, Any?>()
        data.putAll(fields)
        data["key"] = button.id
        performAction(button.id, data)
    }

    /** Answers the pending `ctx.confirm`. */
    fun resolveConfirm(confirmed: Boolean) = uiBridge.resolveConfirm(confirmed)

    /** Marks this screen as the live `ctx.ui.open` subscriber for as long as it is composed. */
    fun setScreenActive(active: Boolean) = uiBridge.setScreenActive(active)

    fun consumeMessage() {
        _state.update { it.copy(message = null) }
    }

    private fun performAction(actionId: String, data: Map<String, Any?>) {
        val current = manifest ?: return
        if (_state.value.busy) return
        viewModelScope.launch {
            _state.update { it.copy(busy = true) }
            val result = try {
                runner.runAction(current, access, actionId, data)
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                Timber.tag(TAG).w(error, "plugin %s action %s failed", current.id, actionId)
                PluginRunResult(ok = false, message = error.message ?: "运行失败")
            }
            // Always re-ask the plugin for the screen: even a failed action may have half-applied
            // (e.g. a write succeeded and the reply timed out), and the spec is the source of truth.
            val rendered = try {
                runner.renderScreen(current, access)
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                Timber.tag(TAG).w(error, "plugin %s screen refresh failed", current.id)
                null
            }
            val message = if (result.ok) null else "插件运行失败：" + result.message.ifBlank { "未知错误" }
            _state.value = when {
                rendered != null && rendered.ok && rendered.spec != null -> PluginScreenState(
                    body = PluginScreenBody.Loaded(
                        pluginName = current.name,
                        spec = rendered.spec,
                    ),
                    busy = false,
                    message = message,
                )

                else -> PluginScreenState(
                    body = PluginScreenBody.Failed(
                        rendered?.message?.takeIf { it.isNotBlank() }
                            ?: result.message.ifBlank { "刷新界面失败" },
                    ),
                    busy = false,
                    message = message,
                )
            }
        }
    }

    private suspend fun render() {
        val current = manifest ?: return
        val rendered = try {
            runner.renderScreen(current, access)
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Exception) {
            Timber.tag(TAG).w(error, "plugin %s screen failed", current.id)
            null
        }
        val reason = rendered?.message.orEmpty()
        _state.value = when {
            rendered != null && rendered.ok && rendered.spec != null ->
                PluginScreenState(
                    body = PluginScreenBody.Loaded(pluginName = current.name, spec = rendered.spec),
                )

            reason.contains("没有定义 screen") ->
                PluginScreenState(body = PluginScreenBody.ActionOnly(pluginName = current.name))

            else -> PluginScreenState(
                body = PluginScreenBody.Failed(reason.takeIf { it.isNotBlank() } ?: "插件运行失败"),
            )
        }
    }

    private companion object {
        const val TAG = "PluginScreenVM"
        const val ACTION_TOGGLE = "toggle"
    }
}