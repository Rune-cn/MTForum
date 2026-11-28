// SPDX-License-Identifier: GPL-3.0-only
package io.rune.mt.forum.ui.page.miuix.settings

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.FileOpen
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.rune.mt.forum.R
import io.rune.mt.forum.domain.plugin.PluginLogEntry
import io.rune.mt.forum.domain.plugin.PluginLogLevel
import io.rune.mt.forum.domain.plugin.PluginManifest
import io.rune.mt.forum.ui.navigation.LocalNavigator
import io.rune.mt.forum.ui.navigation.Route
import io.rune.mt.forum.ui.page.miuix.widgets.MiuixBackButton
import io.rune.mt.forum.ui.page.miuix.widgets.MiuixConfirmDialog
import io.rune.mt.forum.ui.page.miuix.widgets.MiuixHintTextField
import io.rune.mt.forum.ui.page.miuix.widgets.MiuixPageScaffold
import io.rune.mt.forum.ui.page.miuix.widgets.MiuixTopBarIconButton
import io.rune.mt.forum.ui.page.miuix.widgets.rememberMiuixPageChrome
import io.rune.mt.forum.ui.theme.AppTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.koin.androidx.compose.koinViewModel
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Switch
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 设置 → 插件: the plugin centre.
 *
 * Every installed plugin is one card: identity, description, the enable switch, and two icon
 * actions — **open** (push [Route.PluginScreen], which renders the script's declarative UI) and
 * **uninstall** (behind a confirmation). There is no "打开原生页" path any more and no 运行 button:
 * a plugin is a self-describing screen, not a shortcut to a hard-coded page (rule 41).
 *
 * The top bar carries the two things the page cannot do inline: 刷新 (re-read the remote
 * `plugins.json`) and 本地安装 (pick a `.json` document with the system file picker). The second
 * section is the remote catalogue minus what is installed.
 *
 * All chrome goes through the shared Miuix widgets ([MiuixPageScaffold], [Card], [Switch],
 * [MiuixConfirmDialog] → `MiuixStyleDialog`), so OS3 and OS4 are both correct without a style flag
 * here; network/parse work stays in the ViewModel and the repository (rules 2 / 8).
 */
@Composable
fun ForumPluginPage(
    enableBlur: Boolean,
    outerPadding: PaddingValues,
    viewModel: ForumPluginViewModel = koinViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val navigator = LocalNavigator.current
    val context = LocalContext.current
    val chrome = rememberMiuixPageChrome(enableBlur)
    val scope = rememberCoroutineScope()

    var pendingUninstall by remember { mutableStateOf<PluginManifest?>(null) }

    // 运行日志: severity floor + optional single-plugin filter, both local to the page.
    val pluginLogs by viewModel.pluginLogs.collectAsStateWithLifecycle()
    val logLevel: PluginLogLevel by viewModel.logLevel.collectAsStateWithLifecycle()
    var logPlugin by remember { mutableStateOf<String?>(null) }
    val logPluginNames = remember(pluginLogs) { pluginLogs.map { it.pluginName }.filter { it.isNotBlank() }.distinct() }
    val filteredLogs = pluginLogs.filter { entry ->
        entry.level.rank >= logLevel.rank && (logPlugin == null || entry.pluginName == logPlugin)
    }

    // Repository fields are edited locally and only written on 保存, so a half-typed owner never
    // triggers a fetch. The key is the stored value: a save (or an external change) re-seeds them.
    var owner by remember(state.config.owner) { mutableStateOf(state.config.owner) }
    var repo by remember(state.config.repo) { mutableStateOf(state.config.repo) }
    var branch by remember(state.config.branch) { mutableStateOf(state.config.branch) }

    val unreadableFile = stringResource(R.string.plugin_install_local_unreadable)
    val pickFile = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            // Reading a picked document is blocking IO: never on the composition thread (rule 2).
            val text = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openInputStream(uri)?.use { stream ->
                        stream.bufferedReader().readText()
                    }
                }.getOrNull()
            }
            if (text.isNullOrBlank()) {
                Toast.makeText(context, unreadableFile, Toast.LENGTH_SHORT).show()
            } else {
                viewModel.installFromJson(text)
            }
        }
    }

    // One-shot outcome lines (install / save) surface as a Toast; the state keeps the rest.
    LaunchedEffect(state.message) {
        state.message?.let { line ->
            Toast.makeText(context, line, Toast.LENGTH_SHORT).show()
            viewModel.consumeMessage()
        }
    }

    MiuixPageScaffold(
        title = stringResource(R.string.plugin_page_title),
        chrome = chrome,
        navigationIcon = { MiuixBackButton(onClick = { navigator.pop() }) },
        actions = {
            MiuixTopBarIconButton(onClick = viewModel::refresh) {
                Icon(
                    imageVector = Icons.Rounded.Refresh,
                    contentDescription = stringResource(R.string.plugin_refresh_action),
                )
            }
            MiuixTopBarIconButton(
                onClick = { pickFile.launch(arrayOf("application/json", "*/*")) },
            ) {
                Icon(
                    imageVector = Icons.Rounded.FileOpen,
                    contentDescription = stringResource(R.string.plugin_install_local_action),
                )
            }
        },
        horizontalPadding = if (AppTheme.useMiuixOs4) 16.dp else 12.dp,
        verticalPadding = 12.dp,
        outerPadding = outerPadding,
    ) {
        item { Spacer(Modifier.size(4.dp)) }

        // A failed catalogue fetch is one line, not an error screen: installed plugins still work.
        state.catalogError?.let { reason ->
            item {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 8.dp),
                ) {
                    Text(
                        text = stringResource(R.string.plugin_catalog_error_format, reason),
                        modifier = Modifier.padding(16.dp),
                        fontSize = 12.sp,
                        color = MiuixTheme.colorScheme.error,
                    )
                }
            }
        }

        item { SmallTitle(stringResource(R.string.plugin_section_installed)) }
        if (state.cards.isEmpty()) {
            item {
                Text(
                    text = if (state.isLoading) {
                        stringResource(R.string.forum_loading)
                    } else {
                        stringResource(R.string.plugin_empty)
                    },
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                    fontSize = 13.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
            }
        }
        items(items = state.cards, key = { "plugin_card_" + it.manifest.id }) { card ->
            PluginCard(
                manifest = card.manifest,
                enabled = card.enabled,
                onEnabledChange = { enabled -> viewModel.setEnabled(card.manifest.id, enabled) },
                onOpen = { navigator.push(Route.PluginScreen(pluginId = card.manifest.id)) },
                onUninstall = { pendingUninstall = card.manifest },
            )
        }

        if (state.available.isNotEmpty()) {
            item { SmallTitle(stringResource(R.string.plugin_section_available)) }
            items(items = state.available, key = { "plugin_available_" + it.id }) { manifest ->
                AvailablePluginCard(
                    manifest = manifest,
                    onInstall = { viewModel.install(manifest) },
                )
            }
        }

        // ---- 插件仓库 ---------------------------------------------------------
        item { SmallTitle(stringResource(R.string.plugin_source_title)) }
        item {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 12.dp),
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = stringResource(R.string.plugin_source_desc),
                        fontSize = 11.sp,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                    Spacer(Modifier.height(8.dp))
                    MiuixHintTextField(
                        value = owner,
                        onValueChange = { owner = it },
                        labelText = stringResource(R.string.plugin_source_owner_label),
                    )
                    Spacer(Modifier.height(6.dp))
                    MiuixHintTextField(
                        value = repo,
                        onValueChange = { repo = it },
                        labelText = stringResource(R.string.plugin_source_repo_label),
                    )
                    Spacer(Modifier.height(6.dp))
                    MiuixHintTextField(
                        value = branch,
                        onValueChange = { branch = it },
                        labelText = stringResource(R.string.plugin_source_branch_label),
                    )
                    Spacer(Modifier.height(10.dp))
                    Button(
                        onClick = { viewModel.saveRepository(owner, repo, branch) },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(text = stringResource(R.string.plugin_source_save))
                    }
                }
            }
        }

        // ---- 运行日志 ---------------------------------------------------------
        item { SmallTitle(stringResource(R.string.plugin_logs_title)) }
        item {
            Row(
                modifier = Modifier.padding(horizontal = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                PluginLogLevel.entries.forEach { level ->
                    LogChip(
                        text = logLevelLabel(level),
                        selected = logLevel == level,
                        onClick = { viewModel.setLogLevel(level) },
                    )
                }
            }
        }
        if (logPluginNames.isNotEmpty()) {
            item {
                Row(
                    modifier = Modifier.padding(start = 4.dp, end = 4.dp, top = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    LogChip(
                        text = stringResource(R.string.plugin_logs_plugin_all),
                        selected = logPlugin == null,
                        onClick = { logPlugin = null },
                    )
                    logPluginNames.take(3).forEach { name ->
                        LogChip(text = name, selected = logPlugin == name, onClick = { logPlugin = name })
                    }
                }
            }
        }
        if (filteredLogs.isEmpty()) {
            item {
                Text(
                    text = stringResource(R.string.plugin_logs_empty),
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp),
                    fontSize = 12.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
            }
        } else {
            items(items = filteredLogs.take(100), key = { "log_" + it.at + "_" + it.message.hashCode() }) { entry ->
                PluginLogRow(entry)
            }
        }
        item {
            TextButton(
                text = stringResource(R.string.plugin_logs_clear),
                onClick = viewModel::clearLogs,
                modifier = Modifier.padding(start = 8.dp),
            )
        }
    }

    pendingUninstall?.let { manifest ->
        MiuixConfirmDialog(
            visible = true,
            title = stringResource(R.string.plugin_uninstall_title),
            message = stringResource(R.string.plugin_uninstall_message_format, manifest.name),
            confirmText = stringResource(R.string.plugin_uninstall_action),
            dismissText = stringResource(R.string.cancel),
            onConfirm = {
                pendingUninstall = null
                viewModel.uninstall(manifest)
            },
            onDismiss = { pendingUninstall = null },
        )
    }
}

/**
 * One installed plugin: identity, description, the switch, and the two icon actions.
 *
 * The two icons are 8dp apart and each sits in a 40dp tappable box (a 24dp glyph inside it), so the
 * touch target is comfortable without making the card taller than a settings row.
 */
@Composable
private fun PluginCard(
    manifest: PluginManifest,
    enabled: Boolean,
    onEnabledChange: (Boolean) -> Unit,
    onOpen: () -> Unit,
    onUninstall: () -> Unit,
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 8.dp),
    ) {
        Column(modifier = Modifier.padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = manifest.name,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Spacer(Modifier.size(6.dp))
                        Text(
                            text = "v" + manifest.version,
                            fontSize = 11.sp,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                    }
                    Text(
                        text = stringResource(R.string.plugin_script_label),
                        fontSize = 11.sp,
                        color = MiuixTheme.colorScheme.primary,
                    )
                }
                Switch(checked = enabled, onCheckedChange = onEnabledChange)
            }
            if (manifest.description.isNotBlank()) {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = manifest.description,
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.height(4.dp))
            Row(
                modifier = Modifier.align(Alignment.End),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // 打开：渲染插件的声明式界面
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clickable(onClick = onOpen),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.OpenInNew,
                        contentDescription = stringResource(R.string.plugin_open_action),
                    )
                }
                Spacer(Modifier.width(8.dp))
                // 卸载：先二次确认
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clickable(onClick = onUninstall),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Delete,
                        contentDescription = stringResource(R.string.plugin_uninstall_action),
                    )
                }
            }
        }
    }
}

/** One catalogue row that is not installed yet: what it is, plus 安装. */
@Composable
private fun AvailablePluginCard(manifest: PluginManifest, onInstall: () -> Unit) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 8.dp),
    ) {
        Row(
            modifier = Modifier.padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = manifest.name,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.size(6.dp))
                    Text(
                        text = "v" + manifest.version,
                        fontSize = 11.sp,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                }
                if (manifest.description.isNotBlank()) {
                    Text(
                        text = manifest.description,
                        fontSize = 12.sp,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Button(onClick = onInstall) {
                Text(text = stringResource(R.string.plugin_install_action))
            }
        }
    }
}

/** One filter chip of the log section (severity floor / plugin name). */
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

/** One log line: severity tag, plugin name and the message. */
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
