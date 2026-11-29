// SPDX-License-Identifier: GPL-3.0-only
package io.rune.mt.forum

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import io.rune.mt.forum.data.mcp.McpJsonRpcDispatcher
import io.rune.mt.forum.data.mcp.McpServerControllerImpl
import io.rune.mt.forum.data.settings.local.datastore.AppDataStore
import io.rune.mt.forum.data.settings.repository.AppSettingsRepositoryImpl
import io.rune.mt.forum.domain.plugin.PluginGate
import io.rune.mt.forum.domain.settings.repository.BooleanSetting
import io.rune.mt.forum.domain.settings.repository.IntSetting
import io.rune.mt.forum.ui.page.forum.ForumMcpPostFormatter
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * The MCP socket follows the `mcp-server` **plugin**, not just the persisted switch.
 *
 * 设置 → MCP 服务 is the plugin's control plane, so uninstalling or switching the plugin off must
 * close the loopback socket even while the stored switch still reads "on" (owner report about
 * plugin-off features staying alive: 「缓存插件关了，怎么还有缓存按钮」 — the same rule).
 */
class McpServerPluginGateTest {

    private lateinit var backing: GateMemoryDataStore
    private lateinit var repository: AppSettingsRepositoryImpl
    private lateinit var scope: CoroutineScope

    @Before
    fun setUp() {
        backing = GateMemoryDataStore()
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        repository = AppSettingsRepositoryImpl(AppDataStore(backing), scope)
    }

    @After
    fun tearDown() {
        scope.cancel()
    }

    private fun controller(gate: PluginGate): McpServerControllerImpl = McpServerControllerImpl(
        settingsRepository = repository,
        dispatcher = McpJsonRpcDispatcher(
            repository = McpFakeRepository(),
            postFormatter = ForumMcpPostFormatter(),
            serverName = "gate test",
            serverVersion = "0",
        ),
        scope = scope,
        pluginGate = gate,
    )

    @Test
    fun `the socket stays closed while the mcp-server plugin is off`() = runBlocking {
        repository.putBoolean(BooleanSetting.McpServerEnabled, true)
        repository.putInt(IntSetting.McpServerPort, 9124)

        val controller = controller(SwitchableGate(on = false))
        controller.start()
        delay(300)

        assertFalse(
            "a disabled plugin must not open its socket, whatever the stored switch says",
            controller.state.value.running,
        )
    }

    @Test
    fun `switching the plugin off closes a running socket`() = runBlocking {
        repository.putBoolean(BooleanSetting.McpServerEnabled, true)
        repository.putInt(IntSetting.McpServerPort, 9125)

        val gate = SwitchableGate(on = true)
        val controller = controller(gate)
        controller.start()
        eventually("the socket must bind while the plugin is on") { controller.state.value.running }

        gate.enabled.value = false

        eventually("switching the plugin off must close the socket") { !controller.state.value.running }
        assertTrue("no error is involved in a plugin-driven shutdown", controller.state.value.error == null)
    }

    private fun eventually(message: String, condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + 5_000
        while (System.currentTimeMillis() < deadline) {
            if (condition()) return
            Thread.sleep(10)
        }
        throw AssertionError(message)
    }
}

/** A [PluginGate] a test can flip at runtime. */
private class SwitchableGate(on: Boolean) : PluginGate {
    val enabled = MutableStateFlow(on)

    override fun observeEnabled(pluginId: String): Flow<Boolean> = enabled
}

/** In-memory [DataStore] of [Preferences], like `McpSettingsMemoryDataStore`. */
private class GateMemoryDataStore : DataStore<Preferences> {
    private val state = MutableStateFlow<Preferences>(emptyPreferences())

    override val data: Flow<Preferences> = state

    override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences {
        val updated = transform(state.value)
        state.value = updated
        return updated
    }
}
