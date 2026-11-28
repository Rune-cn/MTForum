// SPDX-License-Identifier: GPL-3.0-only
package io.rune.mt.forum.ui.page.miuix.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import io.rune.mt.forum.R
import io.rune.mt.forum.domain.plugin.PluginLogEntry
import io.rune.mt.forum.domain.plugin.PluginLogLevel
import io.rune.mt.forum.domain.plugin.PluginRepository
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.koin.androidx.compose.koinViewModel
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * The plugin run log, hosted on the 关于 page.
 *
 * It used to sit under the plugin cards; the owner moved it here so 设置 → 插件 stays a pure
 * catalogue. The severity chips pick the *minimum* level kept on screen (调试 widens it to every
 * `ctx.log` line the scripts wrote), the second row narrows to one plugin.
 */
class PluginRunLogViewModel(
    private val repository: PluginRepository,
) : ViewModel() {

    val logs: StateFlow<List<PluginLogEntry>> = repository.pluginLogs
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val level: StateFlow<PluginLogLevel> = repository.pluginLogLevel
        .stateIn(viewModelScope, SharingStarted.Eagerly, PluginLogLevel.INFO)

    fun setLevel(level: PluginLogLevel) {
        viewModelScope.launch { runCatching { repository.setPluginLogLevel(level) } }
    }

    fun clear() {
        viewModelScope.launch { runCatching { repository.clearPluginLogs() } }
    }
}

/** The whole log section: title, severity chips, plugin chips, rows and 清空. */
@Composable
fun PluginRunLogSection(viewModel: PluginRunLogViewModel = koinViewModel()) {
    val logs by viewModel.logs.collectAsStateWithLifecycle()
    val level by viewModel.level.collectAsStateWithLifecycle()
    var onlyPlugin by remember { mutableStateOf<String?>(null) }
    val names = remember(logs) {
        logs.mapNotNull { it.pluginName.takeIf { name -> name.isNotBlank() } }.distinct()
    }
    val shown = logs.filter { entry ->
        entry.level.rank >= level.rank && (onlyPlugin == null || entry.pluginName == onlyPlugin)
    }

    SmallTitle(stringResource(R.string.plugin_logs_title))
    Row(
        modifier = Modifier.padding(horizontal = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        PluginLogLevel.entries.forEach { candidate ->
            PluginLogChip(
                text = logLevelLabel(candidate),
                selected = level == candidate,
                onClick = { viewModel.setLevel(candidate) },
            )
        }
    }
    if (names.isNotEmpty()) {
        Row(
            modifier = Modifier.padding(start = 4.dp, end = 4.dp, top = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            PluginLogChip(
                text = stringResource(R.string.plugin_logs_plugin_all),
                selected = onlyPlugin == null,
                onClick = { onlyPlugin = null },
            )
            names.take(3).forEach { name ->
                PluginLogChip(text = name, selected = onlyPlugin == name, onClick = { onlyPlugin = name })
            }
        }
    }
    if (shown.isEmpty()) {
        Text(
            text = stringResource(R.string.plugin_logs_empty),
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp),
            fontSize = 12.sp,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
        )
    } else {
        shown.take(100).forEach { entry -> PluginLogRow(entry) }
    }
    TextButton(
        text = stringResource(R.string.plugin_logs_clear),
        onClick = viewModel::clear,
        modifier = Modifier.padding(start = 8.dp),
    )
}

@Composable
private fun PluginLogChip(text: String, selected: Boolean, onClick: () -> Unit) {
    if (selected) {
        Button(onClick = onClick) { Text(text = text) }
    } else {
        TextButton(text = text, onClick = onClick)
    }
}

@Composable
private fun logLevelLabel(level: PluginLogLevel): String = when (level) {
    PluginLogLevel.DEBUG -> stringResource(R.string.plugin_log_level_debug)
    PluginLogLevel.INFO -> stringResource(R.string.plugin_log_level_info)
    PluginLogLevel.WARN -> stringResource(R.string.plugin_log_level_warn)
    PluginLogLevel.ERROR -> stringResource(R.string.plugin_log_level_error)
}

@Composable
private fun PluginLogRow(entry: PluginLogEntry) {
    val tint = when (entry.level) {
        PluginLogLevel.DEBUG -> MiuixTheme.colorScheme.onSurfaceVariantSummary
        PluginLogLevel.INFO -> MiuixTheme.colorScheme.primary
        PluginLogLevel.WARN -> MiuixTheme.colorScheme.error.copy(alpha = 0.75f)
        PluginLogLevel.ERROR -> MiuixTheme.colorScheme.error
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 4.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Text(
            text = entry.level.name.take(1),
            modifier = Modifier.width(18.dp),
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            color = tint,
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = entry.message,
                fontSize = 12.sp,
                lineHeight = 17.sp,
                color = MiuixTheme.colorScheme.onSurface,
            )
            if (entry.pluginName.isNotBlank()) {
                Text(
                    text = entry.pluginName,
                    fontSize = 10.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
            }
        }
    }
}
