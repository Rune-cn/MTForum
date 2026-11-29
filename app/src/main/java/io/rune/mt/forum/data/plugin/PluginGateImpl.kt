// SPDX-License-Identifier: GPL-3.0-only
package io.rune.mt.forum.data.plugin

import io.rune.mt.forum.domain.plugin.PluginGate
import io.rune.mt.forum.domain.plugin.PluginRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/**
 * [PluginGate] backed by the install document: enabled means installed **and** switched on.
 *
 * The repository is reached through [repositoryProvider] instead of a constructor field, and that
 * is a **cycle breaker**, not a style choice: `McpServerController` needs this gate, and the plugin
 * graph reaches the controller the other way round
 * (`PluginRepository` → `PluginRunner` → `PluginUiApiImpl` → `McpServerController`). Resolving the
 * repository here at construction time made Koin recurse into the same definition until the main
 * thread died with `StackOverflowError` (device crash, 2026-11-29). With the provider, the gate is
 * built without touching the plugin graph; the repository is resolved on first collection, by
 * which time the controller already exists and Koin hands back the cached singleton.
 */
class PluginGateImpl(
    private val repositoryProvider: () -> PluginRepository,
) : PluginGate {

    override fun observeEnabled(pluginId: String): Flow<Boolean> =
        repositoryProvider().installedPlugins.map { installed ->
            installed.any { it.manifest.id == pluginId && it.enabled }
        }
}
