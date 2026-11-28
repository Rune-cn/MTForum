// SPDX-License-Identifier: GPL-3.0-only
package io.rune.mt.forum.domain.plugin

import kotlinx.serialization.Serializable

/** Severity of one plugin log line; the settings page filters on it. */
@Serializable
enum class PluginLogLevel(val rank: Int) {
    DEBUG(0),
    INFO(1),
    WARN(2),
    ERROR(3),
}

/** One persisted plugin log line: which plugin, how bad, what, and when. */
@Serializable
data class PluginLogEntry(
    val pluginId: String,
    val pluginName: String = "",
    val level: PluginLogLevel = PluginLogLevel.INFO,
    val message: String,
    val at: Long = 0L,
)
