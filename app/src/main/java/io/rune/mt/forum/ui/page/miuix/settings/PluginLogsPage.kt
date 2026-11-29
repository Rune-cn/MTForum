// SPDX-License-Identifier: GPL-3.0-only
package io.rune.mt.forum.ui.page.miuix.settings

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import io.rune.mt.forum.R
import io.rune.mt.forum.domain.plugin.PluginLogEntry
import io.rune.mt.forum.domain.plugin.PluginLogLevel
import io.rune.mt.forum.domain.plugin.PluginRepository
import io.rune.mt.forum.ui.navigation.LocalNavigator
import io.rune.mt.forum.ui.page.miuix.widgets.MiuixBackButton
import io.rune.mt.forum.ui.page.miuix.widgets.MiuixConfirmDialog
import io.rune.mt.forum.ui.page.miuix.widgets.MiuixHintTextField
import io.rune.mt.forum.ui.page.miuix.widgets.MiuixPageScaffold
import io.rune.mt.forum.ui.page.miuix.widgets.MiuixTopBarIconButton
import io.rune.mt.forum.ui.page.miuix.widgets.rememberMiuixPageChrome
import io.rune.mt.forum.ui.theme.AppTheme
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import org.koin.androidx.compose.koinViewModel
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Switch
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 设置 → 插件 → 运行日志 (`Route.PluginLogs`): the plugin run log as its own page.
 *
 * The log used to be an inline section of the 关于 page, where it fought with the app icon, the
 * update card and the sponsor card for vertical room. It is now a dedicated console:
 *
 *  - **level chips** (全部 / 调试 / 信息 / 警告 / 错误) filter by exact severity;
 *  - **plugin chips** (全部 + one per plugin that ever logged) narrow to one plugin and scroll
 *    horizontally, because a log can carry any number of plugins;
 *  - a **search field** filters on a case-insensitive substring of the message (and the plugin name);
 *  - the top bar carries 复制全部 and 清空 (both icons; 清空 sits behind a confirmation);
 *  - each row is a coloured severity bar + `HH:mm:ss` + plugin name + message; a long message is
 *    capped at 3 lines and expands on tap; error rows get a faint red background;
 *  - the list follows the newest entry until the user turns 跟随最新 off.
 *
 * Empty and no-result are different states on purpose: "还没有运行日志" means nothing was ever
 * recorded, "没有匹配的日志" means the current filters excluded everything — the same distinction
 * the drafts and search pages make (rules 18 / 27).
 */
@Composable
fun PluginLogsPage(
    enableBlur: Boolean,
    outerPadding: PaddingValues,
    viewModel: PluginLogsViewModel = koinViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val navigator = LocalNavigator.current
    val context = LocalContext.current
    val chrome = rememberMiuixPageChrome(enableBlur)
    val listState = rememberLazyListState()
    var pendingClear by remember { mutableStateOf(false) }
    var expandedKeys by remember { mutableStateOf(emptySet<String>()) }
    // The search box owns its text while typing; `state.query` is only the mirror the filter reads.
    // Feeding `state.query` back into the field made the caret jump to the end mid-pinyin whenever
    // the collected state arrived a frame late (rule 43 / HANDOVER §39).
    var queryField by remember { mutableStateOf(state.query) }

    val copiedText = stringResource(R.string.plugin_logs_copied)

    // Follow the newest entry: rows are emitted oldest-first (a console reads top to bottom), so
    // the newest row is the last item of the list. HEADER_ITEMS header items precede the rows.
    LaunchedEffect(state.rows.size, state.followLatest) {
        if (state.followLatest && state.rows.isNotEmpty()) {
            listState.scrollToItem(HEADER_ITEMS + state.rows.size - 1)
        }
    }

    MiuixPageScaffold(
        title = stringResource(R.string.plugin_logs_title),
        chrome = chrome,
        listState = listState,
        navigationIcon = { MiuixBackButton(onClick = { navigator.pop() }) },
        actions = {
            MiuixTopBarIconButton(
                onClick = {
                    val text = viewModel.copyText()
                    if (text.isNotBlank()) {
                        val clipboard =
                            context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        clipboard.setPrimaryClip(ClipData.newPlainText("plugin logs", text))
                        Toast.makeText(context, copiedText, Toast.LENGTH_SHORT).show()
                    }
                },
            ) {
                Icon(
                    imageVector = Icons.Rounded.ContentCopy,
                    contentDescription = stringResource(R.string.plugin_logs_copy_all),
                )
            }
            MiuixTopBarIconButton(onClick = { if (state.total > 0) pendingClear = true }) {
                Icon(
                    imageVector = Icons.Rounded.DeleteSweep,
                    contentDescription = stringResource(R.string.plugin_logs_clear),
                )
            }
        },
        horizontalPadding = if (AppTheme.useMiuixOs4) 16.dp else 12.dp,
        verticalPadding = 12.dp,
        outerPadding = outerPadding,
    ) {
        item(key = "levels") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                LogChip(
                    text = stringResource(R.string.plugin_logs_level_all),
                    selected = state.level == null,
                    onClick = { viewModel.setLevel(null) },
                )
                PluginLogLevel.entries.forEach { candidate ->
                    LogChip(
                        text = logLevelLabel(candidate),
                        selected = state.level == candidate,
                        onClick = { viewModel.setLevel(candidate) },
                    )
                }
            }
        }

        item(key = "plugins") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(bottom = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                LogChip(
                    text = stringResource(R.string.plugin_logs_plugin_all),
                    selected = state.pluginName == null,
                    onClick = { viewModel.setPlugin(null) },
                )
                state.plugins.forEach { name ->
                    LogChip(
                        text = name,
                        selected = state.pluginName == name,
                        onClick = { viewModel.setPlugin(name) },
                    )
                }
            }
        }

        item(key = "search") {
            Column(modifier = Modifier.fillMaxWidth()) {
                MiuixHintTextField(
                    value = queryField,
                    onValueChange = {
                        queryField = it
                        viewModel.setQuery(it)
                    },
                    labelText = stringResource(R.string.plugin_logs_search_hint),
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.plugin_logs_follow_latest),
                        modifier = Modifier.weight(1f),
                        fontSize = 13.sp,
                    )
                    Switch(checked = state.followLatest, onCheckedChange = viewModel::setFollowLatest)
                }
                Spacer(Modifier.height(4.dp))
            }
        }

        if (state.rows.isEmpty()) {
            item(key = "empty") {
                Text(
                    text = if (state.total == 0) {
                        stringResource(R.string.plugin_logs_empty)
                    } else {
                        stringResource(R.string.plugin_logs_no_match)
                    },
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 16.dp),
                    fontSize = 13.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
            }
        } else {
            items(items = state.rows, key = { row -> row.key }) { row ->
                val isExpanded = row.key in expandedKeys
                PluginLogRowView(
                    row = row,
                    expanded = isExpanded,
                    onToggle = {
                        expandedKeys = if (isExpanded) {
                            expandedKeys - row.key
                        } else {
                            expandedKeys + row.key
                        }
                    },
                )
            }
        }
    }

    if (pendingClear) {
        MiuixConfirmDialog(
            visible = true,
            title = stringResource(R.string.plugin_logs_clear_title),
            message = stringResource(R.string.plugin_logs_clear_message),
            confirmText = stringResource(R.string.plugin_logs_clear),
            dismissText = stringResource(R.string.cancel),
            onConfirm = {
                pendingClear = false
                viewModel.clear()
            },
            onDismiss = { pendingClear = false },
        )
    }
}

/** How many header items precede the rows in the lazy list above. */
private const val HEADER_ITEMS = 3

/** One filter chip: the selected one is a filled button, the rest are text buttons (Miuix pair). */
@Composable
private fun LogChip(text: String, selected: Boolean, onClick: () -> Unit) {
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

/**
 * One log entry: severity bar, time, plugin name and the message.
 *
 * The row is only tappable when there is something to expand (multi-line or clearly long text), so
 * a one-line message does not pretend to open.
 */
@Composable
private fun PluginLogRowView(
    row: PluginLogRow,
    expanded: Boolean,
    onToggle: () -> Unit,
) {
    val tint = severityColor(row.level)
    val expandable = row.message.length > EXPAND_HINT_CHARS || row.message.contains('\n')
    val background = if (row.level == PluginLogLevel.ERROR) {
        Modifier.background(
            color = MiuixTheme.colorScheme.error.copy(alpha = 0.08f),
            shape = RoundedCornerShape(8.dp),
        )
    } else {
        Modifier
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp)
            .then(background)
            .then(if (expandable) Modifier.clickable(onClick = onToggle) else Modifier)
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Box(
            modifier = Modifier
                .padding(top = 3.dp)
                .width(3.dp)
                .height(16.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(tint),
        )
        Spacer(Modifier.width(8.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = row.timeText,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
                if (row.pluginName.isNotBlank()) {
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = row.pluginName,
                        fontSize = 11.sp,
                        color = tint,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Spacer(Modifier.height(2.dp))
            Text(
                text = row.message,
                fontSize = 12.sp,
                lineHeight = 17.sp,
                color = MiuixTheme.colorScheme.onSurface,
                maxLines = if (expanded) Int.MAX_VALUE else COLLAPSED_LINES,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** Severity colour of the bar / plugin name; the chips use the same vocabulary. */
@Composable
private fun severityColor(level: PluginLogLevel) = when (level) {
    PluginLogLevel.DEBUG -> MiuixTheme.colorScheme.onSurfaceVariantSummary
    PluginLogLevel.INFO -> MiuixTheme.colorScheme.primary
    PluginLogLevel.WARN -> MiuixTheme.colorScheme.error.copy(alpha = 0.75f)
    PluginLogLevel.ERROR -> MiuixTheme.colorScheme.error
}

/** How many lines a collapsed message shows. */
private const val COLLAPSED_LINES = 3

/** Above this length a message is treated as expandable even before the layout clips it. */
private const val EXPAND_HINT_CHARS = 120

// ---- state / view model ------------------------------------------------------

/** One row of the log page; [key] is stable for the lazy list and the expanded-rows set. */
data class PluginLogRow(
    val key: String,
    val level: PluginLogLevel,
    val pluginName: String,
    val message: String,
    val timeText: String,
)

/** Everything the page renders; [total] is the unfiltered count (empty vs no-result). */
data class PluginLogsState(
    val rows: List<PluginLogRow> = emptyList(),
    /** Every plugin name that appears in the stored log, in first-seen order. */
    val plugins: List<String> = emptyList(),
    /** Null means 全部. */
    val level: PluginLogLevel? = null,
    /** Null means 全部. */
    val pluginName: String? = null,
    val query: String = "",
    val followLatest: Boolean = true,
    /** Stored entries, before any filter. */
    val total: Int = 0,
)

/** The mutable filter half of [PluginLogsState]. */
private data class PluginLogFilters(
    val level: PluginLogLevel? = null,
    val pluginName: String? = null,
    val query: String = "",
    val followLatest: Boolean = true,
)

/**
 * Backs [PluginLogsPage].
 *
 * The screen is a pure projection of two things: the store's entries
 * ([PluginRepository.pluginLogs]) and the filters the user picked. No filtering happens in the
 * lazy item loop — the published [PluginLogsState] already holds exactly the rows to draw.
 *
 * Entries are shown **oldest first** so a console scrolls downward to the newest line; 复制全部
 * copies every stored line (not just the filtered view), which is what the label promises.
 */
class PluginLogsViewModel(
    private val repository: PluginRepository,
) : ViewModel() {

    private val filters = MutableStateFlow(PluginLogFilters())
    private val _state = MutableStateFlow(PluginLogsState())
    val state: StateFlow<PluginLogsState> = _state.asStateFlow()

    private val timeFormat = SimpleDateFormat("HH:mm:ss", Locale.getDefault())
    private var latestLogs: List<PluginLogEntry> = emptyList()

    init {
        viewModelScope.launch {
            combine(repository.pluginLogs, filters) { logs, current -> build(logs, current) }
                .collect { next -> _state.value = next }
        }
    }

    fun setLevel(level: PluginLogLevel?) {
        filters.value = filters.value.copy(level = level)
    }

    fun setPlugin(name: String?) {
        filters.value = filters.value.copy(pluginName = name)
    }

    fun setQuery(query: String) {
        filters.value = filters.value.copy(query = query)
    }

    fun setFollowLatest(follow: Boolean) {
        filters.value = filters.value.copy(followLatest = follow)
    }

    fun clear() {
        viewModelScope.launch { runCatching { repository.clearPluginLogs() } }
    }

    /** Every stored line as `HH:mm:ss [LEVEL] plugin: message`; blank when nothing was logged. */
    fun copyText(): String = latestLogs.joinToString("\n") { entry ->
        val time = timeText(entry.at)
        val level = entry.level.name
        val name = entry.pluginName.takeIf { it.isNotBlank() }
        if (name == null) "$time [$level] " + entry.message else "$time [$level] " + name + ": " + entry.message
    }

    private fun build(logs: List<PluginLogEntry>, filters: PluginLogFilters): PluginLogsState {
        latestLogs = logs
        val plugins = logs.mapNotNull { it.pluginName.trim().takeIf { name -> name.isNotBlank() } }
            .distinct()
        val needle = filters.query.trim()
        val filtered = logs.filter { entry ->
            (filters.level == null || entry.level == filters.level) &&
                (filters.pluginName == null || entry.pluginName == filters.pluginName) &&
                (
                    needle.isEmpty() ||
                        entry.message.contains(needle, ignoreCase = true) ||
                        entry.pluginName.contains(needle, ignoreCase = true)
                    )
        }
        // Oldest first: the list is a console and the newest line is the one we scroll to.
        val rows = filtered.asReversed().mapIndexed { index, entry ->
            PluginLogRow(
                key = entry.at.toString() + "#" + index,
                level = entry.level,
                pluginName = entry.pluginName,
                message = entry.message,
                timeText = timeText(entry.at),
            )
        }
        return PluginLogsState(
            rows = rows,
            plugins = plugins,
            level = filters.level,
            pluginName = filters.pluginName,
            query = filters.query,
            followLatest = filters.followLatest,
            total = logs.size,
        )
    }

    private fun timeText(at: Long): String =
        if (at > 0L) timeFormat.format(Date(at)) else ""
}
