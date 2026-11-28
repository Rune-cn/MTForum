// SPDX-License-Identifier: GPL-3.0-only
package io.rune.mt.forum.domain.plugin

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

/**
 * Whether a feature that used to be native is currently provided by an installed, enabled plugin.
 *
 * 评论屏蔽 is a plugin now: its rules live in the same store as before, but the **effect** must
 * stop the moment the plugin is switched off or uninstalled (owner report: "关了评论屏蔽还是生效").
 * Defaults to always-on so previews and unit tests keep composing without the plugin graph.
 */
interface PluginGate {
    fun observeEnabled(pluginId: String): Flow<Boolean>

    companion object {
        val AlwaysOn: PluginGate = object : PluginGate {
            override fun observeEnabled(pluginId: String): Flow<Boolean> = flowOf(true)
        }
    }
}
