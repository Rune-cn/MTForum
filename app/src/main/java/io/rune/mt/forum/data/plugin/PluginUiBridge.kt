// SPDX-License-Identifier: GPL-3.0-only
package io.rune.mt.forum.data.plugin

import io.rune.mt.forum.domain.plugui.PluginPages
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withTimeoutOrNull
import timber.log.Timber

/** Where a plugin asked the app to navigate. Routes stay in `ui/navigation`; this is ids only. */
sealed interface PluginNavigation {
    /** Open the thread [tid] with a title already known to the plugin. */
    data class OpenThread(val tid: Int, val title: String) : PluginNavigation

    /**
     * Open a named host page (`ctx.ui.open(page, args?)`).
     *
     * [page] is a [PluginPages] id and [args] is the plain string map the plugin passed; the page
     * resolves both into a `Route` and completes [result] with the outcome, so the Lua call gets
     * an honest `{ ok, message }` instead of a fire-and-forget "true".
     */
    data class Open(
        val page: String,
        val args: Map<String, String>,
        internal val result: CompletableDeferred<PluginOpenResult>,
    ) : PluginNavigation
}

/** What `ctx.ui.open` answered: a table-shaped `{ ok, message }` on the Lua side. */
data class PluginOpenResult(val ok: Boolean, val message: String = "")

/**
 * A confirmation the plugin is waiting on.
 *
 * [result] is completed by the page once the user answers; the Lua host blocks on it inside
 * `ctx.confirm`, so the script resumes with `true`/`false`. It is deliberately not data a plugin
 * can inspect.
 */
data class PluginConfirmRequest(
    val message: String,
    internal val result: CompletableDeferred<Boolean>,
)

/**
 * The one channel between a running plugin and the UI.
 *
 * A Lua script runs on an IO thread with no composition and no navigator, so its `ctx.nav` and
 * `ctx.confirm` cannot call the UI directly. They publish here; [io.rune.mt.forum.ui.page.plugin]
 * (the plugin screen) is the single subscriber while a plugin screen is open:
 *
 *  - **navigation** is a fire-and-forget flow — a stale tap must never open two pages;
 *  - **confirmation** is a one-shot [PluginConfirmRequest] with a [CompletableDeferred] the script
 *    awaits, so the dialog's answer flows straight back into the Lua call.
 *
 * Keeping this in the data layer means the plugin host never holds a Navigator, and the UI owns
 * every actual transition.
 */
class PluginUiBridge {

    private val _navigation = MutableSharedFlow<PluginNavigation>(
        replay = 0,
        extraBufferCapacity = 4,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )

    /** Open-page requests made by a running plugin. */
    val navigation: SharedFlow<PluginNavigation> = _navigation.asSharedFlow()

    /** The confirmation currently on screen, or `null` when nothing is waiting. */
    private val _confirmRequest = MutableStateFlow<PluginConfirmRequest?>(null)
    val confirmRequest: StateFlow<PluginConfirmRequest?> = _confirmRequest.asStateFlow()

    /** Asks the UI to open thread [tid]; ignored for a non-positive id. */
    fun openThread(tid: Int, title: String) {
        if (tid <= 0) {
            Timber.tag(TAG).w("openThread ignored non-positive tid=%d", tid)
            return
        }
        if (!_navigation.tryEmit(PluginNavigation.OpenThread(tid, title))) {
            Timber.tag(TAG).w("openThread dropped, no collector ready tid=%d", tid)
        }
    }

    /**
     * Shows [message] and suspends until the user confirms or dismisses it.
     *
     * Called from the Lua host through a blocking bridge, so it must be `suspend`. A second call
     * while one is pending replaces the pending request (the older one resolves to `false`) rather
     * than leaving two dialogs fighting over the slot.
     */
    suspend fun confirm(message: String): Boolean {
        val text = message.trim().ifEmpty { "确定继续吗？" }
        _confirmRequest.value?.let { previous ->
            _confirmRequest.value = null
            if (!previous.result.isCompleted) previous.result.complete(false)
        }
        val request = PluginConfirmRequest(message = text, result = CompletableDeferred())
        _confirmRequest.value = request
        return try {
            request.result.await()
        } finally {
            if (_confirmRequest.value === request) _confirmRequest.value = null
        }
    }

    /** Answers the pending confirmation; a no-op when there is none. */
    fun resolveConfirm(confirmed: Boolean) {
        val request = _confirmRequest.value ?: return
        _confirmRequest.value = null
        if (!request.result.isCompleted) request.result.complete(confirmed)
    }

    /** True while a plugin screen is composed, i.e. while there is someone to consume a request. */
    private val _screenActive = MutableStateFlow(false)

    /** Called by the plugin screen on enter (true) and dispose (false). */
    fun setScreenActive(active: Boolean) {
        _screenActive.value = active
    }

    /**
     * `ctx.ui.open(page, args?)`: validates the page id, publishes one [PluginNavigation.Open] and
     * waits for the page to acknowledge the transition.
     *
     * The page (the only subscriber) maps the id to a `Route`; it completes the deferred with
     * `ok = true` after navigating, or `ok = false` plus a reason when a page is unavailable. When
     * no plugin screen is open (an `onRun`/`onAppStart` script) the call fails immediately rather
     * than pretending a page opened. A short cap keeps a misbehaving UI from eating the script's
     * 10 s budget.
     */
    suspend fun openPage(page: String, args: Map<String, String>): PluginOpenResult {
        PluginPages.validate(page, args)?.let { reason -> return PluginOpenResult(false, reason) }
        if (!_screenActive.value) return PluginOpenResult(false, "没有打开的插件页面，无法跳转")
        val request = PluginNavigation.Open(
            page = page.trim().lowercase(),
            args = args,
            result = CompletableDeferred(),
        )
        if (!_navigation.tryEmit(request)) {
            return PluginOpenResult(false, "页面跳转请求被丢弃，请重试")
        }
        return withTimeoutOrNull(OPEN_ACK_TIMEOUT_MS) { request.result.await() }
            ?: PluginOpenResult(false, "页面跳转超时")
    }

    private companion object {
        const val TAG = "PluginUi"

        /** How long `ctx.ui.open` waits for the page to acknowledge the transition. */
        const val OPEN_ACK_TIMEOUT_MS = 2_500L
    }
}
