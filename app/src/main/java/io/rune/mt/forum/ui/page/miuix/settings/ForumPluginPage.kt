// SPDX-License-Identifier: GPL-3.0-only
package io.rune.mt.forum.ui.page.miuix.settings

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Article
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.rune.mt.forum.R
import io.rune.mt.forum.data.plugin.PluginPermissionCatalog
import io.rune.mt.forum.domain.plugin.PluginManifest
import io.rune.mt.forum.domain.plugin.PluginRepositoryConfig
import io.rune.mt.forum.domain.plugin.PluginPermissions
import io.rune.mt.forum.ui.navigation.LocalNavigator
import io.rune.mt.forum.ui.navigation.Route
import io.rune.mt.forum.ui.page.miuix.widgets.MiuixBackButton
import io.rune.mt.forum.ui.page.miuix.widgets.MiuixConfirmDialog
import io.rune.mt.forum.ui.page.miuix.widgets.MiuixInputTextField
import io.rune.mt.forum.ui.page.miuix.widgets.MiuixPageScaffold
import io.rune.mt.forum.ui.page.miuix.widgets.MiuixStyleDialog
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
 * Every installed plugin is one card: identity, description, the enable switch, the **permission
 * tags** it currently holds, and two icon actions — **open** (push [Route.PluginScreen], which
 * renders the script's declarative UI) and **uninstall** (behind a confirmation). A 详情 action
 * next to the tags opens the permission sheet, where each permission can be revoked or granted
 * again without touching the plugin (rule 41).
 *
 * **Consent gate**: installing a plugin that declares permissions first shows a dialog listing
 * every permission with a one-line explanation; only 同意并安装 writes the install state, and it
 * writes exactly the declaration. Dismissing installs nothing. A plugin that declares nothing
 * installs directly (there is nothing to ask).
 *
 * The top bar carries 运行日志 (push [Route.PluginLogs]), 刷新 (re-read the remote `plugins.json`)
 * and 本地安装 (pick a `.json` document). All chrome goes through the shared Miuix widgets
 * ([MiuixPageScaffold], [Card], [Switch], [MiuixStyleDialog] → OS4 glass / OS3 window), so OS3 and
 * OS4 are both correct without a style flag here.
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
    var pendingInstall by remember { mutableStateOf<PluginManifest?>(null) }
    var pendingDetail by remember { mutableStateOf<ForumPluginCard?>(null) }

    // Repository fields are edited locally and only written on 保存, so a half-typed owner never
    // triggers a fetch. The key is the stored value: a save (or an external change) re-seeds them.
    // One link instead of three fields: paste https://github.com/owner/repo (a /tree/<branch>
    // suffix and the owner/repo shorthand are both accepted).
    var repoUrl by remember(state.config.owner, state.config.repo, state.config.branch) {
        mutableStateOf(state.config.url())
    }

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
                // An imported document is an explicit install: the manifest's declarations are the
                // grant (the file picker cannot run a per-plugin dialog for a multi-plugin file).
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
            // 运行日志: the log moved out of 关于 to its own page; this is its only entry.
            MiuixTopBarIconButton(onClick = { navigator.push(Route.PluginLogs) }) {
                Icon(
                    imageVector = Icons.Rounded.Article,
                    contentDescription = stringResource(R.string.plugin_logs_title),
                )
            }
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
                card = card,
                enabled = card.enabled,
                onEnabledChange = { enabled -> viewModel.setEnabled(card.manifest.id, enabled) },
                onOpen = { navigator.push(Route.PluginScreen(pluginId = card.manifest.id)) },
                onUninstall = { pendingUninstall = card.manifest },
                onDetails = { pendingDetail = card },
            )
        }

        if (state.available.isNotEmpty()) {
            item { SmallTitle(stringResource(R.string.plugin_section_available)) }
            items(items = state.available, key = { "plugin_available_" + it.id }) { manifest ->
                AvailablePluginCard(
                    manifest = manifest,
                    onInstall = {
                        // A plugin with no declared permission has nothing to consent to.
                        if (manifest.declaredPermissions.isEmpty()) {
                            viewModel.install(manifest, emptyList())
                        } else {
                            pendingInstall = manifest
                        }
                    },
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
                    Spacer(Modifier.height(10.dp))
                    // A link is long: the label sits above a left-aligned, wrapping field, and the
                    // whole box takes the caret on tap (an empty right-aligned row was untappable).
                    MiuixInputTextField(
                        value = repoUrl,
                        onValueChange = { repoUrl = it },
                        labelText = stringResource(R.string.plugin_source_url_label),
                        hintText = stringResource(R.string.plugin_source_url_hint),
                        maxLines = 3,
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Uri,
                            imeAction = ImeAction.Done,
                        ),
                        testTag = "plugin_repo_url",
                    )
                    Spacer(Modifier.height(8.dp))
                    // What the next refresh will actually request: proves the paste parsed into
                    // owner/repo/branch without the user having to guess.
                    Text(
                        text = stringResource(
                            R.string.plugin_source_effective_format,
                            PluginRepositoryConfig.fromUrl(repoUrl)?.manifestUrl
                                ?: stringResource(R.string.plugin_source_url_invalid),
                        ),
                        fontSize = 10.sp,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                    Spacer(Modifier.height(10.dp))
                    Button(
                        onClick = { viewModel.saveRepositoryUrl(repoUrl) },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(text = stringResource(R.string.plugin_source_save))
                    }
                }
            }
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

    pendingInstall?.let { manifest ->
        InstallConsentDialog(
            manifest = manifest,
            onConfirm = {
                pendingInstall = null
                viewModel.install(manifest, manifest.declaredPermissions)
            },
            onDismiss = { pendingInstall = null },
        )
    }

    pendingDetail?.let { card ->
        PluginDetailDialog(
            card = card,
            onDismiss = { pendingDetail = null },
            onPermission = { permission, granted ->
                pendingDetail = null
                viewModel.setPermission(card, permission, granted)
            },
        )
    }
}

/**
 * One installed plugin: identity, description, the switch, permission tags and the two icon
 * actions.
 *
 * The two icons are 8dp apart and each sits in a 40dp tappable box (a 24dp glyph inside it), so the
 * touch target is comfortable without making the card taller than a settings row.
 */
@Composable
private fun PluginCard(
    card: ForumPluginCard,
    enabled: Boolean,
    onEnabledChange: (Boolean) -> Unit,
    onOpen: () -> Unit,
    onUninstall: () -> Unit,
    onDetails: () -> Unit,
) {
    val manifest = card.manifest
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
            // Permission tags: one chip per declared permission. A revoked one stays visible but
            // muted, so the card explains itself without opening the detail sheet.
            if (manifest.declaredPermissions.isNotEmpty()) {
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    manifest.declaredPermissions.forEach { permission ->
                        PermissionChip(
                            label = permissionName(permission),
                            granted = card.isGranted(permission),
                        )
                    }
                }
            }
            Spacer(Modifier.height(4.dp))
            Row(
                modifier = Modifier.align(Alignment.End),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(
                    text = stringResource(R.string.plugin_detail_action),
                    onClick = onDetails,
                )
                Spacer(Modifier.width(4.dp))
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

/** One permission tag; a revoked permission is muted instead of hidden. */
@Composable
private fun PermissionChip(label: String, granted: Boolean) {
    val tint = if (granted) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.onSurfaceVariantSummary
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(tint.copy(alpha = if (granted) 0.12f else 0.06f))
            .padding(horizontal = 8.dp, vertical = 3.dp),
    ) {
        Text(
            text = label,
            fontSize = 10.sp,
            color = tint,
            maxLines = 1,
        )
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
                if (manifest.declaredPermissions.isNotEmpty()) {
                    Text(
                        text = stringResource(
                            R.string.plugin_permissions_count_format,
                            manifest.declaredPermissions.size,
                        ),
                        fontSize = 11.sp,
                        color = MiuixTheme.colorScheme.primary,
                    )
                }
            }
            Button(onClick = onInstall) {
                Text(text = stringResource(R.string.plugin_install_action))
            }
        }
    }
}

/**
 * The install consent sheet: every declared permission with its explanation.
 *
 * Nothing is written unless 同意并安装 is tapped; dismissing the dialog is a refusal, so a plugin
 * can never be installed with permissions the user did not read.
 */
@Composable
private fun InstallConsentDialog(
    manifest: PluginManifest,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    MiuixStyleDialog(
        show = true,
        onDismissRequest = onDismiss,
        title = stringResource(R.string.plugin_install_permissions_title, manifest.name),
        summary = stringResource(R.string.plugin_install_permissions_message),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            manifest.declaredPermissions.forEach { permission ->
                Column(modifier = Modifier.padding(vertical = 6.dp)) {
                    Text(
                        text = permissionName(permission),
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                    )
                    Text(
                        text = permissionDescription(permission),
                        fontSize = 11.sp,
                        lineHeight = 16.sp,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
            ) {
                TextButton(
                    text = stringResource(R.string.cancel),
                    onClick = onDismiss,
                )
                TextButton(
                    text = stringResource(R.string.plugin_install_consent_action),
                    onClick = onConfirm,
                )
            }
        }
    }
}

/**
 * 插件详情: identity, description and the permission sheet.
 *
 * Each declared permission is listed with its explanation and a 撤销授权 / 授权 action. Revoking
 * keeps the plugin installed and its screen reachable; the gated calls simply answer
 * `{ok=false, message="缺少权限 …"}` on the next run.
 */
@Composable
private fun PluginDetailDialog(
    card: ForumPluginCard,
    onDismiss: () -> Unit,
    onPermission: (permission: String, granted: Boolean) -> Unit,
) {
    val manifest = card.manifest
    MiuixStyleDialog(
        show = true,
        onDismissRequest = onDismiss,
        title = manifest.name,
        summary = "v" + manifest.version + (if (manifest.description.isNotBlank()) {
            " · " + manifest.description
        } else {
            ""
        }),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = stringResource(R.string.plugin_permissions_title),
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.padding(top = 4.dp, bottom = 4.dp),
            )
            if (manifest.declaredPermissions.isEmpty()) {
                Text(
                    text = stringResource(R.string.plugin_permissions_none),
                    fontSize = 12.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    modifier = Modifier.padding(vertical = 6.dp),
                )
            } else {
                manifest.declaredPermissions.forEach { permission ->
                    val granted = card.isGranted(permission)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = permissionName(permission),
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Medium,
                                color = if (granted) {
                                    MiuixTheme.colorScheme.onSurface
                                } else {
                                    MiuixTheme.colorScheme.onSurfaceVariantSummary
                                },
                            )
                            Text(
                                text = permissionDescription(permission),
                                fontSize = 11.sp,
                                lineHeight = 16.sp,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        TextButton(
                            text = if (granted) {
                                stringResource(R.string.plugin_permission_revoke)
                            } else {
                                stringResource(R.string.plugin_permission_grant)
                            },
                            onClick = { onPermission(permission, !granted) },
                        )
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
            ) {
                TextButton(
                    text = stringResource(R.string.cancel),
                    onClick = onDismiss,
                )
            }
        }
    }
}

/** Three-language permission name for [id]; an unknown id falls back to the data-layer table. */
@Composable
private fun permissionName(id: String): String = when (id) {
    PluginPermissions.NETWORK -> stringResource(R.string.plugin_permission_network)
    PluginPermissions.SESSION -> stringResource(R.string.plugin_permission_session)
    PluginPermissions.STORAGE -> stringResource(R.string.plugin_permission_storage)
    PluginPermissions.IMAGE_HOST -> stringResource(R.string.plugin_permission_image_host)
    PluginPermissions.UI -> stringResource(R.string.plugin_permission_ui)
    PluginPermissions.NOTIFY -> stringResource(R.string.plugin_permission_notify)
    else -> PluginPermissionCatalog.nameZh(id)
}

/** Three-language one-line explanation for [id]. */
@Composable
private fun permissionDescription(id: String): String = when (id) {
    PluginPermissions.NETWORK -> stringResource(R.string.plugin_permission_network_desc)
    PluginPermissions.SESSION -> stringResource(R.string.plugin_permission_session_desc)
    PluginPermissions.STORAGE -> stringResource(R.string.plugin_permission_storage_desc)
    PluginPermissions.IMAGE_HOST -> stringResource(R.string.plugin_permission_image_host_desc)
    PluginPermissions.UI -> stringResource(R.string.plugin_permission_ui_desc)
    PluginPermissions.NOTIFY -> stringResource(R.string.plugin_permission_notify_desc)
    else -> PluginPermissionCatalog.descriptionZh(id)
}