// SPDX-License-Identifier: GPL-3.0-only
package io.rune.mt.forum.ui.page.plugin

import android.widget.Toast
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.SnapshotStateMap
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.rune.mt.forum.R
import io.rune.mt.forum.data.plugin.PluginNavigation
import io.rune.mt.forum.data.plugin.PluginOpenResult
import io.rune.mt.forum.domain.plugui.Button as PluginButton
import io.rune.mt.forum.domain.plugui.Field
import io.rune.mt.forum.domain.plugui.FieldKind
import io.rune.mt.forum.domain.plugui.PluginPages
import io.rune.mt.forum.domain.plugui.Row as PluginRowSpec
import io.rune.mt.forum.domain.plugui.Section
import io.rune.mt.forum.domain.plugui.ScreenSpec
import io.rune.mt.forum.ui.navigation.LocalNavigator
import io.rune.mt.forum.ui.navigation.MAIN_PAGE_FORUM
import io.rune.mt.forum.ui.navigation.MAIN_PAGE_MESSAGES
import io.rune.mt.forum.ui.navigation.MAIN_PAGE_SETTINGS
import io.rune.mt.forum.ui.navigation.Navigator
import io.rune.mt.forum.ui.navigation.Route
import io.rune.mt.forum.ui.page.main.settings.SettingsSharedViewModel
import io.rune.mt.forum.ui.page.miuix.widgets.MiuixBackButton
import io.rune.mt.forum.ui.page.miuix.widgets.MiuixConfirmDialog
import io.rune.mt.forum.ui.page.miuix.widgets.MiuixHintTextField
import io.rune.mt.forum.ui.page.miuix.widgets.MiuixPageScaffold
import io.rune.mt.forum.ui.page.miuix.widgets.MiuixTopBarIconButton
import io.rune.mt.forum.ui.page.miuix.widgets.miuixGroupedItems
import io.rune.mt.forum.ui.page.miuix.widgets.rememberMiuixPageChrome
import io.rune.mt.forum.ui.theme.AppTheme
import org.koin.androidx.compose.koinViewModel
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Switch
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * One script plugin's screen: the host renders the declarative [ScreenSpec] the plugin returns from
 * `screen(ctx)` and sends every interaction back to `action(ctx, id, data)`.
 *
 * The page owns no plugin knowledge — it only knows the five section kinds. All Miuix styling comes
 * from the shared widgets ([MiuixPageScaffold], [Card], [Switch], [MiuixConfirmDialog] →
 * `MiuixStyleDialog`, [miuixGroupedItems]), so OS3 and OS4 are both correct without a style flag
 * here. A confirmation the script awaits (`ctx.confirm`) is answered by this page's dialog; a
 * `ctx.nav.openThread` request is turned into a normal [Route.ForumThread] push.
 */
@Composable
fun PluginScreenPage(
    pluginId: String,
    enableBlur: Boolean,
    outerPadding: PaddingValues,
    /**
     * The shell's shared state, used only to select a bottom-bar tab for
     * `ctx.ui.open("home"|"messages"|"settings")`. Null in previews/tests: the tab pages then
     * answer `ok = false` instead of pretending to navigate.
     */
    sharedViewModel: SettingsSharedViewModel? = null,
    viewModel: PluginScreenViewModel = koinViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val confirm by viewModel.confirmRequest.collectAsStateWithLifecycle()
    val navigator = LocalNavigator.current
    val context = LocalContext.current
    val chrome = rememberMiuixPageChrome(enableBlur)

    LaunchedEffect(pluginId) { viewModel.load(pluginId) }

    // The page is the **only** subscriber of the host bridge: it is where a page id becomes a
    // `Route` (or a bottom-bar tab), and it acknowledges `ctx.ui.open` with an honest result.
    LaunchedEffect(viewModel, sharedViewModel) {
        viewModel.navigation.collect { request ->
            when (request) {
                is PluginNavigation.OpenThread ->
                    navigator.push(Route.ForumThread(tid = request.tid, title = request.title))

                is PluginNavigation.Open ->
                    request.result.complete(
                        openPluginPage(
                            page = request.page,
                            args = request.args,
                            navigator = navigator,
                            sharedViewModel = sharedViewModel,
                        ),
                    )
            }
        }
    }

    LaunchedEffect(state.message) {
        state.message?.let { line ->
            Toast.makeText(context, line, Toast.LENGTH_SHORT).show()
            viewModel.consumeMessage()
        }
    }

    // If the page leaves while `ctx.confirm` is waiting, answer "no" so the blocked Lua thread
    // is released instead of leaking until the process dies.
    // Mark the screen live so `ctx.ui.open` knows a subscriber exists, and answer a pending
    // `ctx.confirm` with "no" if the page leaves while the Lua thread is blocked on it.
    DisposableEffect(viewModel) {
        viewModel.setScreenActive(true)
        onDispose {
            viewModel.setScreenActive(false)
            viewModel.resolveConfirm(false)
        }
    }

    val body = state.body
    val spec = (body as? PluginScreenBody.Loaded)?.spec
    // Form state lives at page scope (not inside a lazy item) so typing survives a row recompose.
    // Re-seeded when the spec instance changes, e.g. after a successful 新增.
    val textValues = remember(spec) {
        mutableStateMapOf<String, String>().apply {
            spec?.sections?.forEach { section ->
                if (section is Section.Form) {
                    section.fields.filter { it.kind == FieldKind.TEXT }.forEach { put(it.key, it.value) }
                }
            }
        }
    }
    val switchValues = remember(spec) {
        mutableStateMapOf<String, Boolean>().apply {
            spec?.sections?.forEach { section ->
                if (section is Section.Form) {
                    section.fields.filter { it.kind == FieldKind.SWITCH }.forEach { put(it.key, false) }
                }
            }
        }
    }

    val title = when (body) {
        is PluginScreenBody.Loaded -> body.spec.title.ifBlank { body.pluginName }
        else -> stringResource(R.string.plugin_page_title)
    }

    MiuixPageScaffold(
        title = title,
        chrome = chrome,
        navigationIcon = { MiuixBackButton(onClick = { navigator.pop() }) },
        actions = {
            MiuixTopBarIconButton(onClick = viewModel::refresh) {
                Icon(
                    imageVector = Icons.Rounded.Refresh,
                    contentDescription = stringResource(R.string.plugin_refresh_action),
                )
            }
        },
        horizontalPadding = if (AppTheme.useMiuixOs4) 16.dp else 12.dp,
        verticalPadding = 12.dp,
        outerPadding = outerPadding,
    ) {
        when (val current = body) {
            PluginScreenBody.Loading -> item(key = "loading") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 48.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = stringResource(R.string.forum_loading),
                        fontSize = 13.sp,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                }
            }

            is PluginScreenBody.ActionOnly -> item(key = "action_only") {
                ActionOnlyCard(
                    pluginName = current.pluginName,
                    busy = state.busy,
                    onRun = viewModel::runScript,
                )
            }

            is PluginScreenBody.Failed -> item(key = "failed") {
                FailedCard(reason = current.reason, onRetry = viewModel::retry)
            }

            is PluginScreenBody.Loaded -> emitSections(
                spec = current.spec,
                textValues = textValues,
                switchValues = switchValues,
                onRowClick = viewModel::onRowClick,
                onToggle = viewModel::onToggle,
                onButton = viewModel::onButton,
            )
        }
        if (state.busy) {
            item(key = "busy") {
                Spacer(Modifier.height(8.dp))
            }
        }
    }

    confirm?.let { request ->
        MiuixConfirmDialog(
            visible = true,
            title = stringResource(R.string.plugin_screen_confirm_title),
            message = request.message,
            confirmText = stringResource(R.string.confirm),
            dismissText = stringResource(R.string.cancel),
            onConfirm = { viewModel.resolveConfirm(true) },
            onDismiss = { viewModel.resolveConfirm(false) },
        )
    }
}

/** Emits every section of [spec] into the page's lazy list. */
private fun LazyListScope.emitSections(
    spec: ScreenSpec,
    textValues: SnapshotStateMap<String, String>,
    switchValues: SnapshotStateMap<String, Boolean>,
    onRowClick: (PluginRowSpec) -> Unit,
    onToggle: (PluginRowSpec, Boolean) -> Unit,
    onButton: (PluginButton, Map<String, String>) -> Unit,
) {
    spec.sections.forEachIndexed { index, section ->
        when (section) {
            is Section.Text -> item(key = "text_" + index) {
                SimpleTextCard(text = section.text, muted = false)
            }

            is Section.Note -> item(key = "note_" + index) {
                SimpleTextCard(text = section.text, muted = true)
            }

            is Section.List -> {
                if (section.rows.isNotEmpty()) {
                    miuixGroupedItems(
                        items = section.rows,
                        keyPrefix = "rows_" + index,
                        outerTopPadding = 8.dp,
                        outerBottomPadding = 12.dp,
                    ) { row, _ ->
                        PluginRowContent(
                            row = row,
                            onRowClick = onRowClick,
                            onToggle = onToggle,
                        )
                    }
                }
            }

            is Section.Form -> item(key = "form_" + index) {
                FormCard(
                    fields = section.fields,
                    textValues = textValues,
                    switchValues = switchValues,
                )
            }

            is Section.Actions -> item(key = "actions_" + index) {
                ActionsCard(buttons = section.buttons) { button ->
                    onButton(button, textValues.toMap())
                }
            }
        }
    }
}

@Composable
private fun SimpleTextCard(text: String, muted: Boolean) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 8.dp),
    ) {
        Text(
            text = text,
            modifier = Modifier.padding(16.dp),
            fontSize = if (muted) 12.sp else 14.sp,
            color = if (muted) {
                MiuixTheme.colorScheme.onSurfaceVariantSummary
            } else {
                MiuixTheme.colorScheme.onSurface
            },
        )
    }
}

/** One grouped row: title / subtitle on the left, an optional switch on the right. */
@Composable
private fun PluginRowContent(
    row: PluginRowSpec,
    onRowClick: (PluginRowSpec) -> Unit,
    onToggle: (PluginRowSpec, Boolean) -> Unit,
) {
    val clickable = row.actionId != null
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (clickable) Modifier.clickable { onRowClick(row) } else Modifier)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = row.title,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                color = if (row.destructive) MiuixTheme.colorScheme.error else Color.Unspecified,
            )
            row.subtitle?.takeIf { it.isNotBlank() }?.let { subtitle ->
                Spacer(Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    fontSize = 12.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
            }
        }
        row.toggle?.let { toggle ->
            Spacer(Modifier.width(12.dp))
            Switch(
                checked = toggle.isOn,
                onCheckedChange = { checked -> onToggle(row, checked) },
            )
        }
    }
}

/** Renders the plugin's [Section.Form] fields; values are collected by the page before a button. */
@Composable
private fun FormCard(
    fields: List<Field>,
    textValues: SnapshotStateMap<String, String>,
    switchValues: SnapshotStateMap<String, Boolean>,
) {
    if (fields.isEmpty()) return
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 8.dp),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            fields.forEach { field ->
                when (field.kind) {
                    FieldKind.TEXT -> MiuixHintTextField(
                        value = textValues[field.key] ?: field.value,
                        onValueChange = { textValues[field.key] = it },
                        labelText = field.label.ifBlank { field.key },
                    )

                    FieldKind.SWITCH -> Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = field.label.ifBlank { field.key },
                            modifier = Modifier.weight(1f),
                            fontSize = 14.sp,
                        )
                        Switch(
                            checked = switchValues[field.key] ?: false,
                            onCheckedChange = { switchValues[field.key] = it },
                        )
                    }
                }
            }
        }
    }
}

/** Renders [Section.Actions]; a destructive button uses the error palette. */
@Composable
private fun ActionsCard(
    buttons: List<PluginButton>,
    onButton: (PluginButton) -> Unit,
) {
    if (buttons.isEmpty()) return
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 8.dp),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            buttons.forEach { button ->
                if (button.destructive) {
                    Button(
                        onClick = { onButton(button) },
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.buttonColors(
                            color = MiuixTheme.colorScheme.error,
                            contentColor = MiuixTheme.colorScheme.onError,
                        ),
                    ) {
                        Text(text = button.label.ifBlank { button.id })
                    }
                } else {
                    Button(
                        onClick = { onButton(button) },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(text = button.label.ifBlank { button.id })
                    }
                }
            }
        }
    }
}

/** A script-only plugin: no declarative screen, so the page just runs it. */
@Composable
private fun ActionOnlyCard(
    pluginName: String,
    busy: Boolean,
    onRun: () -> Unit,
) {
    Card(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = pluginName,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = stringResource(R.string.plugin_action_only_hint),
                fontSize = 12.sp,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
            Spacer(Modifier.height(12.dp))
            Button(onClick = { if (!busy) onRun() }, modifier = Modifier.fillMaxWidth()) {
                Text(text = stringResource(R.string.plugin_run_action))
            }
        }
    }
}

/** The failure body: "插件运行失败" plus the reason and a retry. */
@Composable
private fun FailedCard(reason: String, onRetry: () -> Unit) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 8.dp),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = stringResource(R.string.plugin_screen_error_title),
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                color = MiuixTheme.colorScheme.error,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = reason,
                fontSize = 12.sp,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
            Spacer(Modifier.height(12.dp))
            Button(onClick = onRetry) {
                Text(text = stringResource(R.string.retry))
            }
        }
    }
}

/**
 * Maps one `ctx.ui.open(page, args?)` request to the real host page.
 *
 * This is the only conversion point: the data layer carries ids and plain strings, never a
 * `Route` (rule 41). Shell tabs (home / messages / settings) are pager pages rather than routes, so
 * they request the tab and collapse back to the shell; everything else is a normal push, keeping
 * the plugin page underneath so back returns to it.
 */
private fun openPluginPage(
    page: String,
    args: Map<String, String>,
    navigator: Navigator,
    sharedViewModel: SettingsSharedViewModel?,
): PluginOpenResult = when (page) {
    PluginPages.HOME -> openMainTab(MAIN_PAGE_FORUM, navigator, sharedViewModel)
    PluginPages.MESSAGES -> openMainTab(MAIN_PAGE_MESSAGES, navigator, sharedViewModel)
    PluginPages.SETTINGS -> openMainTab(MAIN_PAGE_SETTINGS, navigator, sharedViewModel)

    PluginPages.FORUM -> {
        val fid = args["fid"]?.toIntOrNull() ?: 0
        if (fid <= 0) {
            PluginOpenResult(false, "fid 必须是正整数")
        } else {
            navigator.push(Route.ForumList(fid = fid, name = args["name"].orEmpty()))
            PluginOpenResult(true)
        }
    }

    PluginPages.THREAD -> {
        val tid = args["tid"]?.toIntOrNull() ?: 0
        if (tid <= 0) {
            PluginOpenResult(false, "tid 必须是正整数")
        } else {
            navigator.push(Route.ForumThread(tid = tid, title = args["title"].orEmpty()))
            PluginOpenResult(true)
        }
    }

    PluginPages.SEARCH -> {
        val keyword = args["keyword"].orEmpty()
        if (keyword.isBlank()) {
            PluginOpenResult(false, "keyword 不能为空")
        } else {
            navigator.push(Route.ForumSearch(keyword = keyword))
            PluginOpenResult(true)
        }
    }

    PluginPages.PROFILE -> {
        val uid = args["uid"]?.toIntOrNull() ?: 0
        if (uid <= 0) {
            PluginOpenResult(false, "uid 必须是正整数")
        } else {
            navigator.push(Route.UserProfile(uid = uid, name = args["name"].orEmpty()))
            PluginOpenResult(true)
        }
    }

    PluginPages.NOTICES -> {
        navigator.push(Route.Notices)
        PluginOpenResult(true)
    }

    PluginPages.FAVORITES -> {
        navigator.push(Route.Favorites)
        PluginOpenResult(true)
    }

    PluginPages.DRAFTS -> {
        navigator.push(Route.Drafts)
        PluginOpenResult(true)
    }

    PluginPages.LOGIN -> {
        navigator.push(Route.Login)
        PluginOpenResult(true)
    }

    PluginPages.PLUGINS -> {
        navigator.push(Route.Plugins)
        PluginOpenResult(true)
    }

    PluginPages.LOGS -> {
        navigator.push(Route.PluginLogs)
        PluginOpenResult(true)
    }

    PluginPages.BOARD_MANAGER -> {
        navigator.push(Route.BoardSettings)
        PluginOpenResult(true)
    }

    else -> PluginOpenResult(false, "未知页面：$page")
}

/**
 * Selects one bottom-bar tab of the main shell and collapses back to it.
 *
 * A tab is not a route: the shell owns `pendingMainPageIndex`, so a page without the shared
 * ViewModel (a preview/test) answers honestly instead of silently doing nothing.
 */
private fun openMainTab(
    index: Int,
    navigator: Navigator,
    sharedViewModel: SettingsSharedViewModel?,
): PluginOpenResult {
    val shell = sharedViewModel ?: return PluginOpenResult(false, "当前页面无法切换到主界面")
    shell.requestMainPage(index)
    navigator.navigateToDeepLink(Route.Main)
    return PluginOpenResult(true)
}

