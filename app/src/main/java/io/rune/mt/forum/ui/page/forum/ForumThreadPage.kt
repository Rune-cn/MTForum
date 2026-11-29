// SPDX-License-Identifier: GPL-3.0-only
@file:OptIn(ExperimentalScrollBarApi::class)

package io.rune.mt.forum.ui.page.forum

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material.icons.rounded.Reply
import androidx.compose.material.icons.rounded.SaveAlt
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.ThumbUp
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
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
import androidx.compose.ui.input.nestedscroll.nestedScroll
import android.content.Intent
import android.net.Uri
import android.text.format.DateUtils

import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.rune.mt.forum.R
import io.rune.mt.forum.data.forum.network.ForumAttachmentDownloader
import io.rune.mt.forum.data.forum.network.ForumHttpClient
import io.rune.mt.forum.domain.forum.model.ForumPost
import io.rune.mt.forum.domain.forum.repository.ForumThreadHistoryRepository
import io.rune.mt.forum.domain.forum.repository.NoopForumThreadHistoryRepository
import io.rune.mt.forum.ui.navigation.LocalNavigator
import io.rune.mt.forum.ui.navigation.Route
import io.rune.mt.forum.ui.page.miuix.widgets.MiuixBackButton
import io.rune.mt.forum.ui.page.miuix.widgets.MiuixPageScrollBar
import io.rune.mt.forum.ui.page.miuix.widgets.MiuixTopAppBar
import io.rune.mt.forum.ui.page.miuix.widgets.rememberMiuixPageChrome
import io.rune.mt.forum.ui.theme.AppTheme
import kotlinx.coroutines.CancellationException
import org.koin.androidx.compose.koinViewModel
import org.koin.compose.koinInject
import timber.log.Timber
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.basic.FloatingActionButton
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.PullToRefresh
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.SnackbarHostState
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.rememberPullToRefreshState
import top.yukonga.miuix.kmp.interfaces.ExperimentalScrollBarApi
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.overScrollVertical
import top.yukonga.miuix.kmp.utils.scrollEndHaptic
/**
 * A thread: the original post followed by its replies (楼层).
 *
 * Floors are fetched one page at a time; reaching the tail appends the next page instead of
 * replacing the list, and a pull-down re-reads page 1 from the top. Chrome lives here rather
 * than in the page-scaffold helper because the list must sit inside [PullToRefresh].
 */
@Composable
fun ForumThreadPage(
    tid: Int,
    title: String,
    enableBlur: Boolean,
    outerPadding: PaddingValues,
    viewModel: ForumViewModel = koinViewModel(),
    // Attachment downloads must go through the authenticated stack (cookies + acw solver); a plain
    // browser hop of the same URL 403s. Resolved here rather than inside the controller so the
    // dependency stays explicit and the controller is testable with a stub client.
    forumHttpClient: ForumHttpClient = koinInject(),
    // Browsing-history recorder. The Noop default keeps previews/UI tests free of the device store;
    // the nav host passes the real one (see `AppNavContainer`), so an opened thread is remembered.
    threadHistory: ForumThreadHistoryRepository = NoopForumThreadHistoryRepository,
) {
    val state by viewModel.threadState.collectAsStateWithLifecycle()
    // The filtered floor list lives in the ViewModel (compiled-once matcher, cached plain text),
    // so this page only renders what it is given. See ForumViewModel.threadDisplay.
    val display by viewModel.threadDisplay.collectAsStateWithLifecycle()
    // 帖子缓存 is the thread-cache plugin's feature: with it off there is no 缓存此帖 entry and no
    // cache banner, so the menu never advertises something the app will refuse to do.
    val cacheEnabled by viewModel.cacheEnabled.collectAsStateWithLifecycle()
    // 浏览历史 belongs to the thread-history plugin as well: with it off a visit is not recorded.
    val historyEnabled by viewModel.historyEnabled.collectAsStateWithLifecycle()
    val navigator = LocalNavigator.current
    val chrome = rememberMiuixPageChrome(enableBlur)
    // OS4 frames content with a wider gutter; the shared chrome resolves the rest of the style.
    val contentGutter = if (AppTheme.useMiuixOs4) 16.dp else 12.dp
    val listState = rememberLazyListState()
    val pullToRefreshState = rememberPullToRefreshState()
    val layoutDirection = LocalLayoutDirection.current
    val context = LocalContext.current
    val clipboard = context.getSystemService(android.content.ClipboardManager::class.java)
    val copiedText = stringResource(R.string.thread_action_copied)
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    var viewerUrl by remember { mutableStateOf<String?>(null) }
    // Attachment chooser: the card reports the block, the sheet owns the download/browser choice.
    var attachmentTarget by remember { mutableStateOf<ForumBodyBlock.Attachment?>(null) }
    val downloadScope = rememberCoroutineScope()
    // The downloader rides the shared authenticated client (cookies + acw solver); a plain browser
    // hop of the same cookie-gated URL would 403 or land on the challenge page.
    val downloader = remember { ForumAttachmentDownloader(forumHttpClient.client) }
    val downloadState = remember(downloader) {
        AttachmentDownloadController(
            downloader = downloader,
            cacheDir = attachmentCacheDir(context),
            scope = downloadScope,
        )
    }
    val attachmentDone = stringResource(R.string.forum_attach_download_done)
    val attachmentFailed = stringResource(R.string.forum_attach_download_failed, "")
    val attachmentShareTitle = stringResource(R.string.forum_attach_share)
    val actionMessage by viewModel.actionMessage.collectAsStateWithLifecycle()
    LaunchedEffect(actionMessage) {
        actionMessage?.let {
            android.widget.Toast.makeText(context, it, android.widget.Toast.LENGTH_SHORT).show()
            viewModel.consumeActionMessage()
        }
    }
    val favoriteLabel = stringResource(R.string.thread_action_favorite)
    val likeLabel = stringResource(R.string.thread_action_like)
    val followLabel = stringResource(R.string.thread_action_follow_author)
    val copyLabel = stringResource(R.string.thread_action_copy_link)
    val threadUrl = "https://bbs.binmt.cc/thread-$tid-1-1.html"
    val shareLabel = stringResource(R.string.thread_action_share)
    val sharePrefix = stringResource(R.string.thread_share_prefix)
    val cacheLabel = stringResource(R.string.thread_action_cache_whole)
    val horizontalInsets = WindowInsets.safeDrawing
        .only(WindowInsetsSides.Horizontal)
        .asPaddingValues()

    // One list feeds both the top-bar button and the root-level OS4 menu. Each row carries the
    // icon its action shows under OS4; the OS3 window popup stays text-only by convention.
    val threadActions = buildList {
        add(ThreadActionItem(favoriteLabel, Icons.Rounded.FavoriteBorder) { viewModel.favoriteCurrentThread() })
        add(ThreadActionItem(likeLabel, Icons.Rounded.ThumbUp) { viewModel.recommendCurrentThread() })
        add(ThreadActionItem(followLabel, Icons.Rounded.PersonAdd) { viewModel.followCurrentThreadAuthor() })
        // 缓存此帖: the whole thread (every floor page) plus its pictures, on an explicit tap only —
        // and only while the thread-cache plugin is on (it owns the feature, see _cacheEnabled).
        if (cacheEnabled) {
            add(ThreadActionItem(cacheLabel, Icons.Rounded.SaveAlt) { viewModel.cacheWholeThread() })
        }
        add(ThreadActionItem(copyLabel, Icons.Rounded.Link) {
            clipboard?.setText(threadUrl)
            scope.launch { snackbarHostState.showSnackbar(copiedText) }
        })
        // A real system share sheet, not a clipboard copy disguised as sharing.
        add(ThreadActionItem(shareLabel, Icons.Rounded.Share) {
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_SUBJECT, state.title.ifBlank { title })
                putExtra(Intent.EXTRA_TEXT, "$sharePrefix${state.title.ifBlank { title}}\n$threadUrl")
            }
            context.startActivity(Intent.createChooser(intent, shareLabel))
        })
    }
    val actionsState = rememberThreadActionsState()

    LaunchedEffect(tid) {
        Timber.tag("ForumThreadPage").i("thread shown tid=%d", tid)
        viewModel.openThread(tid, title)
    }

    // Browsing history: one entry per tid, written only after the thread's first page actually
    // loaded (isLoading starts true, so a recomposition cannot fire it early, and a failed load
    // keeps the guard closed). Reopening the same tid only refreshes its timestamp in the store.
    LaunchedEffect(tid, state.isLoading, historyEnabled) {
        if (state.isLoading || state.error != null || state.posts.isEmpty()) return@LaunchedEffect
        // Plugin off = feature off: do not write the history store behind the user's back.
        if (!historyEnabled) return@LaunchedEffect
        try {
            threadHistory.record(
                tid = tid,
                title = state.title.ifBlank { title },
                forumName = state.forumName,
            )
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Exception) {
            // The history is a convenience: a store failure must never break reading a thread.
            Timber.tag("ForumThreadPage").w(error, "browsing history not recorded tid=%d", tid)
        }
    }

    // Floor pages chain the same way board pages do; the footer row is the manual path.
    ForumAppendEffect(
        listState = listState,
        enabled = state.canLoadMore,
        isAppending = state.isAppending,
        hasError = state.error != null,
        onLoadMore = viewModel::loadMorePosts,
    )

    // Read once, above the page root Box, because the sheet's two placement branches below are
    // mutually exclusive (OS4 inline overlay inside the Box, OS3 window sheet outside it).
    val replyState by viewModel.replyState.collectAsStateWithLifecycle()

    Box(modifier = Modifier.fillMaxSize()) {
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            topBar = {
                MiuixTopAppBar(
                    title = state.title.ifBlank { title },
                    backdrop = chrome.backdrop,
                    scrollBehavior = chrome.scrollBehavior,
                    navigationIcon = { MiuixBackButton(onClick = { navigator.pop() }) },
                    actions = {
                        // Only the button lives in the bar. The OS4 menu is an inline overlay, so
                        // it is composed at the page root below instead of inside this cell.
                        ThreadActions(items = threadActions, state = actionsState)
                    },
                )
            },
        ) { innerPadding ->
            // Reply lives on a floating button at the bottom-right so it is reachable while
            // reading, instead of competing with the title for the top bar.
            Box(modifier = Modifier.fillMaxSize()) {
                val contentPadding = forumInsets(
                    inner = innerPadding,
                    horizontal = horizontalInsets,
                    outer = outerPadding,
                    direction = layoutDirection,
                    gutter = contentGutter,
                )
                Box(modifier = chrome.contentBackdropModifier.fillMaxSize()) {
                    PullToRefresh(
                        isRefreshing = state.isRefreshing,
                        onRefresh = viewModel::refreshThread,
                        pullToRefreshState = pullToRefreshState,
                        contentPadding = contentPadding,
                    ) {
                        // The scroll bar is a sibling of the list inside PullToRefresh (exactly the
                        // shape PullToRefreshPage.kt uses in the Miuix example), so the pull
                        // gesture keeps a single owner and the thumb still tracks the drag.
                        Box(modifier = Modifier.fillMaxSize()) {
                            LazyColumn(
                                state = listState,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .scrollEndHaptic()
                                    .overScrollVertical()
                                    .nestedScroll(chrome.scrollBehavior.nestedScrollConnection),
                                contentPadding = contentPadding,
                            ) {
                                if (state.isLoading) {
                                    item { ForumLoadingCard() }
                                } else if (state.error != null && state.posts.isEmpty()) {
                                    item {
                                        ForumErrorCard(
                                            message = state.error.orEmpty(),
                                            onRetry = viewModel::refreshThread,
                                        )
                                    }
                                } else {
                                    // 帖子缓存: the floors below came from the device copy, not
                                    // from the site, so the banner dates that copy (the state is
                                    // only set by the failure path in
                                    // ForumViewModel.loadThreadPage).
                                    state.cacheProgress?.let { progress ->
                                        item {
                                            ThreadCacheProgressRow(
                                                progress = progress,
                                                onCancel = viewModel::cancelCacheWholeThread,
                                            )
                                        }
                                    }
                                    state.cachedAt?.takeIf { cacheEnabled }?.let { savedAt ->
                                        item {
                                            CachedThreadBanner(
                                                savedAt = savedAt,
                                                pages = state.cachedPages,
                                                images = state.cachedImages,
                                            )
                                        }
                                    }
if (display.posts.isEmpty()) {
                                        item { ForumEmptyCard(stringResource(R.string.forum_empty_posts)) }
                                    } else {
                                        items(items = display.posts, key = { "post_${it.pid}" }) { post ->
                                            ForumPostCard(
                                                post = post,
                                                forumName = state.forumName,
                                                // The recommend count belongs to the thread (the
                                                // OP strip), so only the OP card shows it.
                                                recommendCount = state.recommendCount.takeIf { post.isOp },
                                                onAuthorClick = { author ->
                                                    // `authorUid == 0` means the row carried no profile
                                                    // link (guest/deleted account); pushing a profile
                                                    // for uid 0 would 404, so the card skips it.
                                                    if (author.authorUid != 0) {
                                                        navigator.push(
                                                            Route.UserProfile(author.authorUid, author.authorName),
                                                        )
                                                    }
                                                },
                                                onImageClick = { viewerUrl = it },
                                                onAttachmentClick = { attachmentTarget = it },
                                                onReply = { viewModel.requestReply(it) },
                                            )
                                        }
                                    }

                                    // "N 条被屏蔽": the floors the local comment filter hid. They
                                    // stay hidden for good (no temporary reveal), so this is a
                                    // note explaining the gap, not a control.
                                    if (display.hiddenCount > 0) {
                                        item {
                                            BlockedFloorsFooter(hiddenCount = display.hiddenCount)
                                        }
                                    }

                                    item {
                                        ForumPagingFooter(
                                            page = state.page,
                                            totalPages = state.totalPages,
                                            isAppending = state.isAppending,
                                            onLoadMore = viewModel::loadMorePosts,
                                        )
                                    }
                                }
                            }
                            MiuixPageScrollBar(
                                listState = listState,
                                contentPadding = contentPadding,
                                scrollBehavior = chrome.scrollBehavior,
                            )
                        }
                    }
                }

                FloatingActionButton(
                    onClick = { viewModel.requestReply() },
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(end = contentGutter, bottom = contentGutter),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Reply,
                        contentDescription = stringResource(R.string.thread_action_reply),
                    )
                }
            }
        }

        // Root-level overlay: this fillMaxSize page box is the popup host, which is what the
        // glass panel is measured and clamped against. It samples the page-chrome content
        // layer (recorded on the list Box above, outside this overlay), never the page-level
        // backdrop that contains the popup itself — that was the hwui RenderNode cycle.
        ThreadActionsGlassMenu(
            items = threadActions,
            state = actionsState,
            backdrop = chrome.backdrop,
        )

        // Registered *after* the menu: the navigation-event dispatcher prioritises the most
        // recently composed enabled handler, so while the menu is open this predictive handler
        // previews the dismissal instead of letting the popup swallow the gesture. While the
        // menu is shut it is disabled and NavDisplay's gesture driver keeps the preview.
        ThreadActionsBackHandler(state = actionsState)

        // The reply sheet's OS4 branch is an inline glass overlay (rule 8), so it is composed at
        // the page root exactly like the overflow menu above (rule 12): inside the Scaffold it
        // would be clipped by the list/IME layout, and inside the top bar it would be clamped by
        // the action cell. It samples the page-chrome content layer, never `pageBackdrop`
        // (rules 23/28). Composed after the menu's back handler so an open sheet owns the back
        // gesture (the sheet's own handler, not a stray `BackHandler` — rule 15).
        if (AppTheme.useMiuixOs4) {
            ReplyComposer(
                state = replyState,
                onTextChange = viewModel::updateReplyText,
                onSubmit = viewModel::submitReply,
                onDismiss = viewModel::dismissReply,
                backdrop = chrome.backdrop,
            )
        }
    }

    // The reply sheet's OS3 branch stays where the old composer was: `WindowBottomSheet` is a
    // real dialog window, so its composition order is irrelevant to layout and it must not be an
    // overlay inside the page Box (that Box is the OS4 popup host).
    if (!AppTheme.useMiuixOs4) {
        ReplyComposer(
            state = replyState,
            onTextChange = viewModel::updateReplyText,
            onSubmit = viewModel::submitReply,
            onDismiss = viewModel::dismissReply,
        )
    }

    ForumImageViewer(url = viewerUrl, onDismiss = { viewerUrl = null })

    // Attachment chooser. Composed at the page root like the reply composer so it is not clipped
    // by the list item that owns the card. It goes through the shared `MiuixBottomSheet`: the OS4
    // branch is an inline overlay in the root host's dialog layer and the OS3 branch is a real
    // dialog window, so neither is affected by the `SelectionContainer` around the body.
    val finishedFile = downloadState.completedFile()
    LaunchedEffect(downloadState.state?.error, finishedFile) {
        downloadState.state?.error?.let { reason ->
            snackbarHostState.showSnackbar(attachmentFailed + reason)
        }
        if (finishedFile != null) {
            snackbarHostState.showSnackbar(attachmentDone)
        }
    }
    // Hoisted: the sheet's callbacks are plain lambdas, so resources must be resolved here.
    val shareFailedText = stringResource(R.string.forum_attach_share_failed)
    val saveFailedText = stringResource(R.string.forum_attach_save_failed)
    val savedFormat = stringResource(R.string.forum_attach_saved_format)

    AttachmentChoiceSheet(
        target = attachmentTarget,
        download = downloadState.state,
        backdrop = chrome.backdrop,
        onDismissRequest = {
            attachmentTarget = null
            // A finished or failed row is cleared on dismiss; a running one keeps going so the
            // sheet can be reopened from the card without losing the transfer.
            if (downloadState.state?.error != null || finishedFile != null) downloadState.dismiss()
        },
        onDownload = { attachment -> downloadState.download(attachment) },
        onCancelDownload = { downloadState.cancel() },
        onOpenInBrowser = { attachment ->
            attachmentTarget = null
            openInBrowser(context, attachment.url)
        },
        onShareFile = { attachment ->
            val file = downloadState.completedFile()
            if (file != null) {
                val failure = shareFile(context, file, attachment.name, attachmentShareTitle)
                if (failure != null) {
                    android.widget.Toast.makeText(
                        context,
                        shareFailedText,
                        android.widget.Toast.LENGTH_SHORT,
                    ).show()
                }
            }
        },
        onSaveFile = { attachment ->
            val file = downloadState.completedFile()
            if (file != null) {
                when (val result = saveAttachmentToDownloads(context, file, attachment.name)) {
                    is AttachmentSaveResult.Saved -> android.widget.Toast.makeText(
                        context,
                        savedFormat.format(result.label),
                        android.widget.Toast.LENGTH_LONG,
                    ).show()

                    is AttachmentSaveResult.Failed -> android.widget.Toast.makeText(
                        context,
                        saveFailedText + ": " + result.reason,
                        android.widget.Toast.LENGTH_LONG,
                    ).show()
                }
            }
        },
    )
}
/**
 * One floor of a thread.
 *
 * The site itself does not print floor numbers, so the client derives them: the OP is 「楼主」
 * and each subsequent post is 沙发/板凳/…-style ordinal. The OP keeps the tinted surface and the
 * OP badge so a long thread stays scannable, and the body is wrapped in a [SelectionContainer]
 * (text selection only; image taps still reach [ForumHtmlText]) so a reader can copy a floor.
 * Each floor carries its own 回复 action, which opens the composer with that floor quoted; the
 * floating FAB stays the plain "reply to the thread" entry.
 */
@Composable
internal fun ForumPostCard(
    post: ForumPost,
    modifier: Modifier = Modifier,
    forumName: String? = null,
    /** Thread-level 推荐 (顶) count; only the OP card receives it. */
    recommendCount: Int? = null,
    onImageClick: (String) -> Unit = {},
    onAuthorClick: (ForumPost) -> Unit = {},
    onAttachmentClick: ((ForumBodyBlock.Attachment) -> Unit)? = null,
    /** Tap 回复 on a floor: opens the composer quoting that floor. Null hides the action. */
    onReply: ((ForumPost) -> Unit)? = null,
) {
    val op = post.isOp
    val level = post.authorLevel?.takeIf { it.isNotBlank() }
    val meta = buildList {
        level?.let(::add)
        post.timeText?.takeIf { it.isNotBlank() }?.let(::add)
        post.location?.takeIf { it.isNotBlank() }?.let(::add)
    }
    val authorClickable = Modifier.clickable(enabled = post.authorUid != 0) { onAuthorClick(post) }

    // The card is Miuix's own `Card`, the container the example builds every grouped section
    // from (`component/CardSection.kt`, `GroupedCardItems.kt`): its surface color, 16dp corner
    // radius and squircle clipping come from `CardDefaults` instead of a hand-rolled
    // `clip(RoundedCornerShape(18.dp)).background(...)`. The inner paddings stay explicit so the
    // body keeps its full-bleed width for images and tables.
    Card(
        modifier = modifier
            .fillMaxWidth()
            .padding(bottom = 12.dp),
        insideMargin = PaddingValues(0.dp),
        colors = if (op) {
            CardDefaults.defaultColors(color = MiuixTheme.colorScheme.surfaceContainerHigh)
        } else {
            CardDefaults.defaultColors(color = MiuixTheme.colorScheme.surfaceContainer)
        },
    ) {
        // Board label on the OP card only: it answers "where am I?" without repeating the app bar
        // title, and a long thread's later floors do not need it.
        if (op && !forumName.isNullOrBlank()) {
            Text(
                text = stringResource(R.string.forum_thread_board_format, forumName),
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp),
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
                color = MiuixTheme.colorScheme.primary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp, top = if (op && !forumName.isNullOrBlank()) 8.dp else 14.dp),
            verticalAlignment = Alignment.Top,
        ) {
            ForumAvatar(
                url = post.authorAvatarUrl,
                name = post.authorName,
                size = 36.dp,
                modifier = authorClickable,
            )
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = post.authorName,
                        modifier = authorClickable,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.width(6.dp))
                    ForumBadge(
                        text = if (op) stringResource(R.string.forum_op_badge)
                        else stringResource(R.string.forum_reply_badge),
                    )
                }
                if (meta.isNotEmpty()) {
                    Spacer(Modifier.height(3.dp))
                    Text(
                        text = meta.joinToString(" · "),
                        fontSize = 11.sp,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (post.floor != null && post.floor > 0) {
                Text(
                    text = stringResource(R.string.forum_floor_format, post.floor),
                    modifier = Modifier.padding(start = 8.dp, top = 2.dp),
                    fontSize = 11.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
            }
            // The thread's 推荐 (顶) tally, in the OP card's meta corner where the site itself
            // prints it. It comes from the OP's recommend strip, so only the OP carries it; a
            // reply has no per-floor count. `forum_thread_likes_format` is the same string the
            // home list uses, so all three locales are already covered.
            if (op && recommendCount != null) {
                Row(
                    modifier = Modifier.padding(start = 8.dp, top = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ThumbUp,
                        contentDescription = stringResource(R.string.thread_action_like),
                        modifier = Modifier.size(12.dp),
                        tint = MiuixTheme.colorScheme.primary,
                    )
                    Spacer(Modifier.width(3.dp))
                    Text(
                        text = stringResource(R.string.forum_thread_likes_format, recommendCount),
                        fontSize = 11.sp,
                        color = MiuixTheme.colorScheme.primary,
                    )
                }
            }
        }

        // A hairline separates the byline from the body; without it a multi-paragraph post ran
        // straight into the header and the two read as one block.
        Spacer(Modifier.height(12.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .height(1.dp)
                .background(MiuixTheme.colorScheme.outline.copy(alpha = 0.2f)),
        )
        Spacer(Modifier.height(12.dp))
        SelectionContainer {
            ForumHtmlText(
                html = post.contentHtml,
                modifier = Modifier.padding(horizontal = 16.dp),
                onImageClick = onImageClick,
                onAttachmentClick = onAttachmentClick,
            )
        }
        if (onReply != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 6.dp),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(
                    text = stringResource(R.string.forum_floor_reply),
                    onClick = { onReply(post) },
                )
            }
        }
        Spacer(Modifier.height(14.dp))
    }
}

/**
 * The small footer the thread page shows when the comment filter hid some floors: "N 条被屏蔽".
 * It only reports what the ViewModel filtered. Blocked floors are hidden permanently (the rules
 * are a local setting), so there is deliberately no "show temporarily" toggle here.
 */
@Composable
internal fun BlockedFloorsFooter(hiddenCount: Int) {
    Text(
        text = stringResource(R.string.forum_comment_filter_blocked_format, hiddenCount),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp),
        fontSize = 12.sp,
        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
    )
}

/**
 * "来自缓存 · 时间" — shown above the floors when the page is rendering the device copy.
 *
 * 帖子缓存 only ever answers a **failed** load (see `ForumViewModel.loadThreadPage`), so this card
 * is the one signal that what follows may be stale. It states the time rather than offering an
 * action: the retry path is the page's own pull-to-refresh, and a second "refresh" affordance on
 * the banner would be the same request twice.
 *
 * The time uses the platform's relative formatter (as 浏览历史 does), so the wording follows the
 * system locale and no extra translated label set is needed.
 */
@Composable
internal fun CachedThreadBanner(savedAt: Long, pages: Int = 1, images: Int = 0) {
    val whenLabel = DateUtils.getRelativeTimeSpanString(
        savedAt,
        System.currentTimeMillis(),
        DateUtils.MINUTE_IN_MILLIS,
    ).toString()
    // A 缓存此帖 copy holds every page and its pictures; the automatic one holds page 1 only, so
    // the banner has to say which kind of copy this is.
    val label = if (pages > 1 || images > 0) {
        stringResource(
            R.string.thread_cache_banner_full_format,
            whenLabel,
            pages.coerceAtLeast(1),
            images.coerceAtLeast(0),
        )
    } else {
        stringResource(R.string.thread_cache_banner_format, whenLabel)
    }
    Card(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = label,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            fontSize = 12.sp,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
        )
    }
}

/**
 * Live progress of 缓存此帖, one line above the floors: floors (page N/M) first, then pictures
 * (i/j). It replaces neither the button nor the toast — the menu row starts the job, this row is
 * the "it is still working, and here is how far" answer, with 取消 as the way out.
 *
 * 0/0 means the job has not fetched its first page yet, so the label says 准备中 instead of "0/0".
 */
@Composable
internal fun ThreadCacheProgressRow(progress: ThreadCacheProgress, onCancel: () -> Unit) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, top = 2.dp, end = 4.dp, bottom = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val label = when {
                progress.totalPages <= 0 -> stringResource(R.string.thread_cache_preparing)
                progress.imagesTotal > 0 -> stringResource(
                    R.string.thread_cache_images_format,
                    progress.page.coerceAtLeast(1),
                    progress.totalPages,
                    progress.imagesDone,
                    progress.imagesTotal,
                )
                else -> stringResource(
                    R.string.thread_cache_progress_format,
                    progress.page.coerceAtLeast(1),
                    progress.totalPages,
                )
            }
            Text(
                text = label,
                modifier = Modifier.weight(1f),
                fontSize = 12.sp,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
            TextButton(text = stringResource(R.string.cancel), onClick = onCancel)
        }
    }
}
