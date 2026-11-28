// SPDX-License-Identifier: GPL-3.0-only
@file:OptIn(ExperimentalScrollBarApi::class)

package io.rune.mt.forum.ui.page.miuix.settings.preferred.about
import io.rune.mt.forum.ui.page.miuix.settings.preferred.MiuixUpdateSheet
import io.rune.mt.forum.ui.page.miuix.widgets.MiuixBlockingLoadingDialog

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.background
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.BlendMode as ComposeBlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.rune.mt.forum.BuildConfig
import io.rune.mt.forum.R
import io.rune.mt.forum.core.device.model.Level
import io.rune.mt.forum.core.env.AppConfig
import io.rune.mt.forum.ui.library.blend.ColorBlendToken
import io.rune.mt.forum.ui.library.effect.BgEffectBackground
import io.rune.mt.forum.ui.navigation.LocalNavigator
import io.rune.mt.forum.ui.navigation.Route
import io.rune.mt.forum.ui.page.main.settings.preferred.about.AboutAction
import io.rune.mt.forum.ui.page.main.settings.preferred.about.AboutEvent
import io.rune.mt.forum.ui.page.main.settings.preferred.about.AboutState
import io.rune.mt.forum.ui.page.main.settings.preferred.about.AboutViewModel
import io.rune.mt.forum.ui.page.main.settings.preferred.about.updateCheckDescription
import io.rune.mt.forum.ui.page.miuix.widgets.MiuixBackButton
import io.rune.mt.forum.ui.page.miuix.widgets.MiuixNavigationItemWidget
import io.rune.mt.forum.ui.page.miuix.widgets.MiuixProgressiveAppBarSurface
import io.rune.mt.forum.ui.page.miuix.widgets.MiuixStyleDialog
import io.rune.mt.forum.ui.page.miuix.widgets.MiuixSwitchWidget
import io.rune.mt.forum.ui.page.miuix.widgets.MiuixTopAppBar
import io.rune.mt.forum.ui.theme.AppTheme
import io.rune.mt.forum.ui.theme.miuixBlurEffect
import io.rune.mt.forum.ui.theme.rememberMiuixBlurBackdrop
import org.koin.androidx.compose.koinViewModel
import timber.log.Timber
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.basic.DropdownArrowEndAction
import top.yukonga.miuix.kmp.basic.DropdownDefaults
import top.yukonga.miuix.kmp.basic.DropdownImpl
import top.yukonga.miuix.kmp.basic.InfiniteProgressIndicator
import top.yukonga.miuix.kmp.basic.ListPopupColumn
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.PopupPositionProvider
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.ScrollBehavior
import top.yukonga.miuix.kmp.basic.Slider
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.SmallTopAppBar
import top.yukonga.miuix.kmp.basic.Switch
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TopAppBarDefaults
import top.yukonga.miuix.kmp.basic.VerticalScrollBar
import top.yukonga.miuix.kmp.basic.rememberScrollBarAdapter
import top.yukonga.miuix.kmp.blur.BlendColorEntry
import top.yukonga.miuix.kmp.blur.BlurBlendMode
import top.yukonga.miuix.kmp.blur.BlurColors
import top.yukonga.miuix.kmp.blur.BlurDefaults
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.textureBlur
import top.yukonga.miuix.kmp.glass.GlassTopAppBarDefaults
import top.yukonga.miuix.kmp.interfaces.ExperimentalScrollBarApi
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported
import top.yukonga.miuix.kmp.theme.LocalDismissState
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.overScrollVertical
import top.yukonga.miuix.kmp.utils.scrollEndHaptic

// Unified entry point
@Composable
fun MiuixAboutPage(
    useBlur: Boolean,
    useOs4: Boolean,
    viewModel: AboutViewModel = koinViewModel(),
) {
    val uiState by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    var showUpdateSheet by remember { mutableStateOf(false) }
    var updateMessage by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        Timber.i("About page shown")
        viewModel.uiEvents.collect { event ->
            when (event) {
                is AboutEvent.ShowUpdateSheet -> {
                    showUpdateSheet = true
                }

                is AboutEvent.ShowMessage -> {
                    updateMessage = context.getString(event.messageResId, *event.args.toTypedArray())
                }
            }
        }
    }

    MiuixAboutPageInternal(
        useBlur = useBlur,
        useOs4 = useOs4,
        uiState = uiState,
        viewModel = viewModel,
    )

    // Update sheet: notes rendered with MiuixMarkdownText; download/open
    // actions land on the remote URL in the system browser.
    MiuixUpdateSheet(
        show = showUpdateSheet,
        updateInfo = uiState.updateInfo,
        channelLabel = when (AppConfig.LEVEL) {
            Level.STABLE -> stringResource(R.string.stable)
            Level.PREVIEW -> stringResource(R.string.preview)
            Level.UNSTABLE -> stringResource(R.string.unstable)
        },
        releaseNotes = uiState.updateInfo?.updateLog,
        onDismissRequest = { showUpdateSheet = false },
        onOpenReleasePage = { uriHandler.openUri(it) },
        onDownload = { info ->
            val url = info.downloadUrl.ifBlank { info.releaseUrl }
            if (url.isNotBlank()) uriHandler.openUri(url)
        },
    )

    MiuixBlockingLoadingDialog(
        // Derived from the repository's check state: the checker settles it on every path
        // (skip / timeout / error / cancellation), so 「检查更新」 cannot stay up forever.
        visible = uiState.isChecking,
        text = stringResource(R.string.checking_update),
    )

    MiuixStyleDialog(
        show = updateMessage != null,
        title = stringResource(R.string.get_update),
        summary = updateMessage.orEmpty(),
        onDismissRequest = { updateMessage = null },
    ) {
        TextButton(
            text = stringResource(R.string.cancel),
            onClick = { updateMessage = null },
        )
    }
}

@Composable
private fun MiuixAboutPageInternal(
    useBlur: Boolean,
    useOs4: Boolean,
    uiState: AboutState,
    viewModel: AboutViewModel,
) {
    val navigator = LocalNavigator.current
    val uriHandler = LocalUriHandler.current

    val level = when (AppConfig.LEVEL) {
        Level.STABLE -> stringResource(id = R.string.stable)
        Level.PREVIEW -> stringResource(id = R.string.preview)
        Level.UNSTABLE -> stringResource(id = R.string.unstable)
    }

    val versionInfoText = stringResource(
        id = R.string.app_version_info_format,
        level,
        AppConfig.VERSION_NAME,
        AppConfig.VERSION_CODE,
    )
    val blurSupported = useBlur && isRuntimeShaderSupported()
    val topBarBackdrop = rememberMiuixBlurBackdrop(blurSupported)

    // Scroll state and progress calculations for animations
    val lazyListState = rememberLazyListState()
    // OS4 draws its own glass band and drives title alpha from scrollProgress, so the
    // collapsing behavior must stay out of the way or it fights that progress.
    val topAppBarScrollBehavior = MiuixScrollBehavior(canScroll = { !useOs4 })
    var logoHeightPx by remember { mutableIntStateOf(0) }

    val scrollProgress by remember {
        derivedStateOf {
            if (logoHeightPx <= 0) {
                0f
            } else {
                val index = lazyListState.firstVisibleItemIndex
                val offset = lazyListState.firstVisibleItemScrollOffset
                if (index > 0) 1f else (offset.toFloat() / logoHeightPx).coerceIn(0f, 1f)
            }
        }
    }

    Scaffold(
        topBar = {
            if (useOs4) {
                // The standard glass bar cannot express this page's large scrolling logo, so
                // OS4 uses a compact band with a manually driven title/back alpha instead.
                MiuixAboutGlassTopBar(
                    title = stringResource(id = R.string.about),
                    backdrop = topBarBackdrop,
                    titleProgress = { scrollProgress },
                    onBack = { navigator.pop() },
                )
            } else {
                SmallTopAppBar(
                    modifier = Modifier.miuixBlurEffect(
                        backdrop = topBarBackdrop,
                        enabled = scrollProgress == 1f,
                    ),
                    title = stringResource(id = R.string.about),
                    scrollBehavior = topAppBarScrollBehavior,
                    color = if (topBarBackdrop != null && scrollProgress == 1f) {
                        Color.Transparent
                    } else {
                        MiuixTheme.colorScheme.surface.copy(alpha = if (scrollProgress == 1f) 1f else 0f)
                    },
                    titleColor = MiuixTheme.colorScheme.onSurface.copy(alpha = scrollProgress),
                    defaultWindowInsetsPadding = false,
                    navigationIcon = { MiuixBackButton(onClick = { navigator.pop() }) },
                )
            }
        },
    ) { innerPadding ->
        Box(modifier = topBarBackdrop?.let { Modifier.layerBackdrop(it) } ?: Modifier) {
            AboutContentBody(
                padding = innerPadding,
                uiState = uiState,
                versionInfoText = versionInfoText,
                lazyListState = lazyListState,
                scrollProgressProvider = { scrollProgress },
                useBlur = blurSupported,
                topAppBarScrollBehavior = topAppBarScrollBehavior,
                onLogoHeightChanged = { logoHeightPx = it },
                onCheckUpdate = { viewModel.dispatch(AboutAction.CheckUpdate) },
                onSetAutoCheckUpdateOnStart = { viewModel.dispatch(AboutAction.SetAutoCheckUpdateOnStart(it)) },
                onDirectUpdate = {
                    val url = uiState.updateInfo?.releaseUrl.orEmpty()
                    if (url.isNotBlank()) uriHandler.openUri(url)
                },
                uriHandler = uriHandler,
            )
        }
    }
}

/**
 * Compact glass band for the About page.
 *
 * The page renders a large scrolling logo, so the standard glass app bar cannot be used: this
 * band has a fixed collapsed height and drives the title/back opacity from [titleProgress]
 * instead of a scroll behavior. Its controls draw outside the band, so the surface is built
 * with the progressive app bar helper.
 */
@Composable
private fun MiuixAboutGlassTopBar(
    title: String,
    backdrop: LayerBackdrop?,
    titleProgress: () -> Float,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    MiuixProgressiveAppBarSurface(backdrop = backdrop, modifier = modifier) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.systemBars.only(WindowInsetsSides.Top))
                .height(TopAppBarDefaults.CollapsedHeight)
                // Swallow taps so the band does not pass them through to the list behind it.
                .pointerInput(Unit) { detectTapGestures { } },
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(TopAppBarDefaults.SmallTopAppBarCenterHeight),
            ) {
                MiuixBackButton(
                    onClick = onBack,
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .padding(start = TopAppBarDefaults.NavigationIconPadding),
                )
                Text(
                    text = title,
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(
                            horizontal = TopAppBarDefaults.NavigationIconPadding * 2 +
                                GlassTopAppBarDefaults.ButtonSize,
                        )
                        .graphicsLayer { alpha = titleProgress() },
                    color = MiuixTheme.colorScheme.onSurface,
                    fontSize = MiuixTheme.textStyles.title3.fontSize,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun AboutContentBody(
    padding: PaddingValues,
    uiState: AboutState,
    versionInfoText: String,
    lazyListState: LazyListState,
    scrollProgressProvider: () -> Float,
    useBlur: Boolean,
    topAppBarScrollBehavior: ScrollBehavior,
    onLogoHeightChanged: (Int) -> Unit,
    onCheckUpdate: () -> Unit,
    onSetAutoCheckUpdateOnStart: (Boolean) -> Unit,
    onDirectUpdate: () -> Unit,
    uriHandler: UriHandler,
) {
    val layoutDirection = LocalLayoutDirection.current
    val isDark = AppTheme.isDark
    // The 运行日志 row opens Route.PluginLogs; the page itself is pushed/handled by AppNavContainer.
    val navigator = LocalNavigator.current

    // Shell mode: dev texture-set sheet removed.
    var blurEnable by remember(useBlur) { mutableStateOf(useBlur) }
    val dynamicBackground = remember { mutableStateOf(isRuntimeShaderSupported()) }
    val effectBackground = remember { mutableStateOf(isRuntimeShaderSupported()) }
    var isOs3Effect by remember { mutableStateOf(true) }

    var blurRadius by remember { mutableFloatStateOf(60f) }
    var noiseCoefficient by remember { mutableFloatStateOf(BlurDefaults.NoiseCoefficient) }
    var brightness by remember { mutableFloatStateOf(0f) }
    var contrast by remember { mutableFloatStateOf(1f) }
    var saturation by remember { mutableFloatStateOf(1f) }

    val backdrop = rememberMiuixBlurBackdrop(useBlur)
    val surface = MiuixTheme.colorScheme.surface.copy(alpha = 0.6f)

    // Blend configurations map
    val blendConfigs = remember(isDark) {
        mapOf(
            "Default" to if (isDark) ColorBlendToken.Overlay_Extra_Thin_Dark else ColorBlendToken.Pured_Regular_Light,
            "None" to emptyList(),
            "SrcOver" to listOf(BlendColorEntry(surface, BlurBlendMode.SrcOver)),
            "Screen" to listOf(BlendColorEntry(surface, BlurBlendMode.Screen)),
            "Multiply" to listOf(BlendColorEntry(surface, BlurBlendMode.Multiply)),
            "Overlay" to listOf(BlendColorEntry(surface, BlurBlendMode.Overlay)),
            "Soft Light" to listOf(BlendColorEntry(surface, BlurBlendMode.SoftLight)),
            "Linear Light" to listOf(BlendColorEntry(surface, BlurBlendMode.LinearLight)),
            "Linear Light Grey" to listOf(BlendColorEntry(surface, BlurBlendMode.LinearLightWithGreyscale)),
            "Linear Light Lab" to listOf(BlendColorEntry(surface, BlurBlendMode.LinearLightLab)),
            "Lab Lighten" to listOf(BlendColorEntry(surface, BlurBlendMode.LabLightenWithGreyscale)),
            "Lab Darken" to listOf(BlendColorEntry(surface, BlurBlendMode.LabDarkenWithGreyscale)),
            "MI Difference" to listOf(BlendColorEntry(surface, BlurBlendMode.MiDifference)),
            "MI Color Dodge" to listOf(BlendColorEntry(surface, BlurBlendMode.MiColorDodge)),
            "MI Color Burn" to listOf(BlendColorEntry(surface, BlurBlendMode.MiColorBurn)),
            "Plus Lighter" to listOf(BlendColorEntry(surface, BlurBlendMode.PlusLighter)),
            "Plus Darker" to listOf(BlendColorEntry(surface, BlurBlendMode.PlusDarker)),
        )
    }

    val configEntries = blendConfigs.entries.toList()
    var blendModeIndex by remember { mutableIntStateOf(0) }
    val currentConfigValue = configEntries.getOrNull(blendModeIndex)?.value ?: emptyList()

    val logoBlend = remember(isDark) {
        if (isDark) {
            listOf(
                BlendColorEntry(Color(0xe6a1a1a1), BlurBlendMode.ColorDodge),
                BlendColorEntry(Color(0x4de6e6e6), BlurBlendMode.LinearLight),
                BlendColorEntry(Color(0xff1af500), BlurBlendMode.Lab),
            )
        } else {
            listOf(
                BlendColorEntry(Color(0xcc4a4a4a), BlurBlendMode.ColorBurn),
                BlendColorEntry(Color(0xff4f4f4f), BlurBlendMode.LinearLight),
                BlendColorEntry(Color(0xff1af200), BlurBlendMode.Lab),
            )
        }
    }

    // Layout state
    val density = LocalDensity.current
    var logoHeightDp by remember { mutableStateOf(300.dp) }
    val displayCutoutInsets = WindowInsets.displayCutout.asPaddingValues()
    val horizontalSafeInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal).asPaddingValues()

    val listContentPadding = PaddingValues(
        start = horizontalSafeInsets.calculateStartPadding(layoutDirection) + displayCutoutInsets.calculateLeftPadding(layoutDirection),
        top = padding.calculateTopPadding(),
        end = horizontalSafeInsets.calculateEndPadding(layoutDirection) + displayCutoutInsets.calculateRightPadding(layoutDirection),
        bottom = padding.calculateBottomPadding(),
    )

    val logoPadding = PaddingValues(
        top = padding.calculateTopPadding() + 40.dp,
        start = horizontalSafeInsets.calculateStartPadding(layoutDirection) + displayCutoutInsets.calculateLeftPadding(layoutDirection),
        end = horizontalSafeInsets.calculateEndPadding(layoutDirection) + displayCutoutInsets.calculateRightPadding(layoutDirection),
    )

    BgEffectBackground(
        dynamicBackground = dynamicBackground.value,
        isOs3Effect = isOs3Effect,
        modifier = Modifier.fillMaxSize(),
        bgModifier = backdrop?.let { Modifier.layerBackdrop(it) } ?: Modifier,
        effectBackground = effectBackground.value,
        alpha = { 1f - scrollProgressProvider() },
    ) {
        // Sticky animated header section
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    top = logoPadding.calculateTopPadding() + 52.dp,
                    start = logoPadding.calculateStartPadding(layoutDirection),
                    end = logoPadding.calculateEndPadding(layoutDirection),
                )
                .onSizeChanged { size ->
                    with(density) { logoHeightDp = size.height.toDp() }
                },
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(88.dp)
                    .graphicsLayer {
                        val iconProgress = ((scrollProgressProvider() - 0.35f) / 0.15f).coerceIn(0f, 1f)
                        alpha = 1 - iconProgress
                        scaleX = 1 - (iconProgress * 0.05f)
                        scaleY = 1 - (iconProgress * 0.05f)
                    },
            ) {
                if (backdrop != null) {
                    Image(
                        // Centred copy of the launcher cat: the icon keeps it in the bottom-left,
                        // but a header logo must sit on the axis of the app name below it.
                        painter = painterResource(id = R.drawable.ic_about_mark),
                        modifier = Modifier
                            .requiredSize(160.dp)
                            .textureBlur(
                                backdrop = backdrop,
                                shape = RoundedCornerShape(16.dp),
                                blurRadius = 200f,
                                noiseCoefficient = BlurDefaults.NoiseCoefficient,
                                colors = BlurColors(blendColors = logoBlend),
                                contentBlendMode = BlendMode.DstIn,
                                enabled = blurEnable,
                            ),
                        contentDescription = null,
                    )
                } else if (uiState.appIcon != null) {
                    Image(
                        bitmap = uiState.appIcon,
                        modifier = Modifier.size(80.dp),
                        contentDescription = stringResource(id = R.string.app_name),
                    )
                }
            }

            Text(
                modifier = Modifier
                    .padding(top = 12.dp, bottom = 5.dp)
                    .graphicsLayer {
                        val projectNameProgress = ((scrollProgressProvider() - 0.20f) / 0.15f).coerceIn(0f, 1f)
                        alpha = 1 - projectNameProgress
                        scaleX = 1 - (projectNameProgress * 0.05f)
                        scaleY = 1 - (projectNameProgress * 0.05f)
                    }
                    .then(
                        if (backdrop != null) {
                            Modifier.textureBlur(
                                backdrop = backdrop,
                                shape = RoundedCornerShape(16.dp),
                                blurRadius = 150f,
                                noiseCoefficient = noiseCoefficient,
                                colors = BlurColors(blendColors = logoBlend),
                                contentBlendMode = ComposeBlendMode.DstIn,
                                enabled = blurEnable,
                            )
                        } else {
                            Modifier
                        },
                    ),
                text = stringResource(id = R.string.app_name),
                fontWeight = FontWeight.Bold,
                fontSize = 35.sp,
            )

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .graphicsLayer {
                        val versionCodeProgress = ((scrollProgressProvider() - 0.05f) / 0.15f).coerceIn(0f, 1f)
                        alpha = 1 - versionCodeProgress
                        scaleX = 1 - (versionCodeProgress * 0.05f)
                        scaleY = 1 - (versionCodeProgress * 0.05f)
                    },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    text = versionInfoText,
                    fontSize = 14.sp,
                    textAlign = TextAlign.Center,
                )
                if (uiState.hasUpdate) {
                    Text(
                        modifier = Modifier.padding(top = 4.dp),
                        text = stringResource(R.string.update_available, uiState.remoteVersion),
                        fontSize = 14.sp,
                        color = MiuixTheme.colorScheme.primary,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }

        // Scrollable content area
        LazyColumn(
            state = lazyListState,
            modifier = Modifier
                .fillMaxSize()
                .scrollEndHaptic()
                .overScrollVertical()
                .nestedScroll(topAppBarScrollBehavior.nestedScrollConnection),
            contentPadding = listContentPadding,
        ) {
            // Transparent spacer matching logo height
            item(key = "logoSpacer") {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(
                            logoHeightDp + 52.dp + logoPadding.calculateTopPadding() - listContentPadding.calculateTopPadding() + 126.dp,
                        )
                        .onSizeChanged { size ->
                            onLogoHeightChanged(size.height)
                        },

                    contentAlignment = Alignment.TopCenter,
                    content = { },
                )
            }

            item(key = "about_content") {
                Column(
                    modifier = Modifier
                        .fillParentMaxHeight()
                        .padding(bottom = listContentPadding.calculateBottomPadding()),
                ) {
                    SmallTitle(stringResource(R.string.about))

                    Card(
                        modifier = Modifier
                            .padding(horizontal = 12.dp)
                            .padding(bottom = 12.dp)
                            .then(
                                if (backdrop != null) {
                                    Modifier.textureBlur(
                                        backdrop = backdrop,
                                        shape = RoundedCornerShape(16.dp),
                                        blurRadius = blurRadius,
                                        noiseCoefficient = noiseCoefficient,
                                        colors = BlurColors(
                                            blendColors = currentConfigValue,
                                            brightness = brightness,
                                            contrast = contrast,
                                            saturation = saturation,
                                        ),
                                        enabled = blurEnable,
                                    )
                                } else {
                                    Modifier
                                },
                            ),
                        colors = CardDefaults.defaultColors(
                            if (backdrop != null && blurEnable) MiuixTheme.colorScheme.surfaceContainer.copy(alpha = BLUR_CARD_ALPHA) else MiuixTheme.colorScheme.surfaceContainer,
                            Color.Transparent,
                        ),
                    ) {
                        MiuixNavigationItemWidget(
                            title = stringResource(R.string.get_source_code),
                            description = stringResource(R.string.get_source_code_detail),
                            onClick = { uriHandler.openUri("https://github.com/Rune-cn/MTForum") },
                        )
                        // Shell: update actions moved to the '更新' section below.
                    }

                    SmallTitle(stringResource(R.string.settings_update))
                    Card(
                        modifier = Modifier
                            .padding(horizontal = 12.dp)
                            .padding(bottom = 12.dp)
                            .then(
                                if (backdrop != null) {
                                    Modifier.textureBlur(
                                        backdrop = backdrop,
                                        shape = RoundedCornerShape(16.dp),
                                        blurRadius = blurRadius,
                                        noiseCoefficient = noiseCoefficient,
                                        colors = BlurColors(
                                            blendColors = currentConfigValue,
                                            brightness = brightness,
                                            contrast = contrast,
                                            saturation = saturation,
                                        ),
                                        enabled = blurEnable,
                                    )
                                } else {
                                    Modifier
                                },
                            ),
                        colors = CardDefaults.defaultColors(
                            if (backdrop != null && blurEnable) MiuixTheme.colorScheme.surfaceContainer.copy(alpha = BLUR_CARD_ALPHA) else MiuixTheme.colorScheme.surfaceContainer,
                            Color.Transparent,
                        ),
                    ) {
                        MiuixNavigationItemWidget(
                            title = stringResource(R.string.get_update),
                            // Checking / last-checked time+version / failure reason / skip reason,
                            // so the row never just says "check for updates" while something is
                            // stuck. Falls back to the plain explanation when nothing ran yet.
                            description = updateCheckDescription(uiState.checkState)
                                ?: if (uiState.hasUpdate) {
                                    stringResource(R.string.update_available, uiState.remoteVersion)
                                } else {
                                    stringResource(R.string.get_update_detail)
                                },
                            // The blocking dialog already covers the row while a check runs; the
                            // guard keeps a second check from queueing behind the first.
                            onClick = { if (!uiState.isChecking) onCheckUpdate() },
                        )
                        MiuixSwitchWidget(
                            title = stringResource(R.string.auto_check_update_on_start),
                            description = stringResource(R.string.auto_check_update_on_start_desc),
                            checked = uiState.autoCheckUpdateOnStart,
                            onCheckedChange = onSetAutoCheckUpdateOnStart,
                        )
                        if (uiState.hasUpdate) {
                            MiuixNavigationItemWidget(
                                title = stringResource(R.string.get_update_directly),
                                description = stringResource(R.string.get_update_directly_desc),
                                onClick = onDirectUpdate,
                            )
                        }
                    }

                    SmallTitle(stringResource(R.string.about_sponsor_section))
                    Card(
                        modifier = Modifier
                            .padding(horizontal = 12.dp)
                            .padding(bottom = 12.dp),
                        colors = CardDefaults.defaultColors(MiuixTheme.colorScheme.surfaceContainer),
                    ) {
                        Text(
                            text = stringResource(R.string.about_sponsor_message),
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                            fontSize = 13.sp,
                            lineHeight = 20.sp,
                        )
                        Text(
                            text = stringResource(R.string.about_sponsor_voluntary),
                            modifier = Modifier.padding(horizontal = 16.dp).padding(bottom = 12.dp),
                            fontSize = 12.sp,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                        // The QR is dark-on-white artwork: it sits on a **white** surface in every
                        // theme so the modules stay scannable. Tinting it with the theme surface
                        // would quietly break scanning in dark mode.
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp)
                                .padding(bottom = 12.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color.White)
                                .padding(12.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Image(
                                painter = painterResource(R.drawable.sponsor_wechat_qr),
                                contentDescription = stringResource(R.string.about_sponsor_qr_desc),
                                modifier = Modifier.size(240.dp),
                                contentScale = ContentScale.Fit,
                            )
                        }
                        MiuixNavigationItemWidget(
                            title = stringResource(R.string.about_sponsor_github),
                            description = "docs/sponsor/wechat-sponsor-qr.png",
                            onClick = {
                                uriHandler.openUri(
                                    "https://github.com/Rune-cn/MTForum/blob/main/docs/sponsor/wechat-sponsor-qr.png",
                                )
                            },
                        )
                    }

                    Spacer(modifier = Modifier.height(12.dp))
                }
            }
            // 运行日志 is its own page now (Route.PluginLogs): the log used to be embedded right
            // here, where it crowded 关于's logo / update / sponsor cards. This is one row that
            // opens it — the plugin centre's top bar has the same entry.
            item(key = "plugin_logs") {
                Column(
                    modifier = Modifier
                        .fillParentMaxHeight()
                        .padding(bottom = listContentPadding.calculateBottomPadding()),
                ) {
                    SmallTitle(stringResource(R.string.plugin_logs_title))
                    Card(
                        modifier = Modifier
                            .padding(horizontal = 12.dp)
                            .padding(bottom = 12.dp),
                        colors = CardDefaults.defaultColors(MiuixTheme.colorScheme.surfaceContainer),
                    ) {
                        MiuixNavigationItemWidget(
                            title = stringResource(R.string.plugin_logs_title),
                            description = stringResource(R.string.plugin_logs_entry_desc),
                            onClick = { navigator.push(Route.PluginLogs) },
                        )
                    }
                }
            }
        }

        VerticalScrollBar(
            adapter = rememberScrollBarAdapter(lazyListState),
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .fillMaxHeight(),
            trackPadding = listContentPadding,
        )
    }

    // Shell mode: dev texture-set sheet removed.

}

@Suppress("FunctionName")
@Composable
private fun ValueText(text: String) {
    Text(
        text = text,
        fontSize = MiuixTheme.textStyles.body2.fontSize,
        color = MiuixTheme.colorScheme.onSurfaceVariantActions,
    )
}

// Frosted-glass card tint used while blur is enabled. Kept clearly
// translucent so cards stay visible even if the blur backdrop cannot
// paint on a given device (never fully transparent, never solid).
private const val BLUR_CARD_ALPHA = 0.45f