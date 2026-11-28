// SPDX-License-Identifier: GPL-3.0-only
package io.rune.mt.forum.data.plugin

import io.rune.mt.forum.domain.plugin.PluginGate
import io.rune.mt.forum.domain.plugin.PluginRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/** [PluginGate] backed by the install document: enabled means installed **and** switched on. */
class PluginGateImpl(
    private val repository: PluginRepository,
) : PluginGate {

    override fun observeEnabled(pluginId: String): Flow<Boolean> =
        repository.installedPlugins.map { installed ->
            installed.any { it.manifest.id == pluginId && it.enabled }
        }
}
