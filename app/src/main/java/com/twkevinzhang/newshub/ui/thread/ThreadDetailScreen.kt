package com.twkevinzhang.newshub.ui.thread

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.selection.DisableSelection
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.compose.material.icons.filled.Public
import com.twkevinzhang.newshub.auth.WebPageGrant
import androidx.compose.material.icons.outlined.ArrowBack
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.Email
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.ScaffoldDefaults
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import com.twkevinzhang.newshub.ui.component.gallery.youTubeThumbnailUrl
import com.twkevinzhang.newshub.ui.component.gallery.youTubeVideoId
import com.twkevinzhang.newshub.ui.theme.Futaba
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import com.twkevinzhang.extension_api.model.Comment
import com.twkevinzhang.extension_api.model.CommentContinuation
import com.twkevinzhang.extension_api.model.CommentSide
import com.twkevinzhang.extension_api.model.CommentReaction
import com.twkevinzhang.extension_api.model.Paragraph
import com.twkevinzhang.extension_api.model.Post
import com.twkevinzhang.newshub.filterRepliesBy
import com.twkevinzhang.newshub.data.ReadTrackingMode
import com.twkevinzhang.newshub.data.ReplyDisplayMode
import com.twkevinzhang.newshub.ui.component.AppCard
import com.twkevinzhang.newshub.ui.component.BodySmallText
import com.twkevinzhang.newshub.ui.component.LabelMediumText
import com.twkevinzhang.newshub.ui.component.LabelSmallText
import com.twkevinzhang.newshub.ui.component.PrefetchPostImages
import com.twkevinzhang.newshub.ui.component.Small
import com.twkevinzhang.newshub.ui.component.View
import com.twkevinzhang.newshub.ui.component.appClickable
import com.twkevinzhang.newshub.ui.component.mediaUrlOrNull
import com.twkevinzhang.newshub.ui.component.ExternalLinkChooserDialog
import com.twkevinzhang.newshub.ui.component.LINK_COPIED_MESSAGE
import com.twkevinzhang.newshub.ui.component.openExternalLink
import com.twkevinzhang.newshub.ui.component.gallery.PostGallery

private const val HIGHLIGHT_DURATION_MS = 1500

private data class GalleryRequest(
    val postId: String,
    val startIndex: Int,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ThreadDetailScreen(
    onNavigateUp: () -> Unit,
    onNavigateToBoards: () -> Unit,
    onNavigateToBoardSection: (sourceId: String) -> Unit,
    onNavigateToAiSettings: () -> Unit,
    viewModel: ThreadDetailViewModel = hiltViewModel(),
    aiViewModel: ThreadAiViewModel = hiltViewModel(),
) {
    val thread by viewModel.thread.collectAsStateWithLifecycle()
    val previewPost by viewModel.previewPost.collectAsStateWithLifecycle()
    val commentStates by viewModel.commentStates.collectAsStateWithLifecycle()
    val alwaysUseRawImage by viewModel.alwaysUseRawImage.collectAsStateWithLifecycle()
    val upscaleSmallGalleryImages by viewModel.upscaleSmallGalleryImages.collectAsStateWithLifecycle()
    val sourceBoardLabel by viewModel.sourceBoardLabel.collectAsStateWithLifecycle()
    val replyDisplayMode by viewModel.replyDisplayMode.collectAsStateWithLifecycle()
    val readTrackingMode by viewModel.readTrackingMode.collectAsStateWithLifecycle()
    val readPostIds by viewModel.readPostIds.collectAsStateWithLifecycle()
    val isLoading by viewModel.isLoading.collectAsStateWithLifecycle()
    val loadError by viewModel.loadError.collectAsStateWithLifecycle()
    val threadPaging by viewModel.threadPaging.collectAsStateWithLifecycle()
    val isSaved by viewModel.isSaved.collectAsStateWithLifecycle()
    val isSavingScreenshots by viewModel.isSavingScreenshots.collectAsStateWithLifecycle()
    val authenticationRequiredNotice by viewModel.authenticationRequiredNotice.collectAsStateWithLifecycle()
    val novelMode by viewModel.novelMode.collectAsStateWithLifecycle()
    val readingPreferences by viewModel.readingPreferences.collectAsStateWithLifecycle()
    val translation by aiViewModel.translation.collectAsStateWithLifecycle()
    val summary by aiViewModel.summary.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val clipboard = LocalClipboardManager.current
    val coroutineScope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    var repliesDialogForPostId by remember { mutableStateOf<String?>(null) }
    var webPage by remember { mutableStateOf<WebPageGrant?>(null) }
    var openChooserVisible by remember { mutableStateOf(false) }
    webPage?.let { grant ->
        InAppWebViewDialog(grant = grant, onDismiss = { webPage = null })
    }
    if (openChooserVisible) {
        val showRejected: () -> Unit = {
            coroutineScope.launch { snackbarHostState.showSnackbar(EXTERNAL_LINK_REJECTED_MESSAGE) }
        }
        // Display only; each action still requests its own link.
        var chooserUrl by remember { mutableStateOf<String?>(null) }
        LaunchedEffect(Unit) {
            viewModel.requestThreadWebLink(onReady = { chooserUrl = it }, onRejected = {})
        }
        ExternalLinkChooserDialog(
            url = chooserUrl,
            onDismiss = { openChooserVisible = false },
            onOpenInBrowser = {
                openChooserVisible = false
                viewModel.requestThreadWebLink(
                    onReady = { url ->
                        val opened = openExternalLink(url, uriHandler::openUri)
                        if (!opened) showRejected()
                    },
                    onRejected = showRejected,
                )
            },
            onOpenInWebView = {
                openChooserVisible = false
                viewModel.requestThreadWebPage(onReady = { webPage = it }, onRejected = showRejected)
            },
            onCopyLink = {
                openChooserVisible = false
                viewModel.requestThreadWebLink(
                    onReady = { url ->
                        clipboard.setText(AnnotatedString(url))
                        coroutineScope.launch { snackbarHostState.showSnackbar(LINK_COPIED_MESSAGE) }
                    },
                    onRejected = showRejected,
                )
            },
        )
    }
    var galleryRequest by remember { mutableStateOf<GalleryRequest?>(null) }
    var highlightedPostId by remember { mutableStateOf<String?>(null) }
    var preferencesMenuExpanded by remember { mutableStateOf(false) }
    val novelActive = novelMode && thread != null
    val novelPalette = readingPreferences.novelTheme.palette
    val novelListState = rememberLazyListState()
    var novelControlsVisible by remember(novelActive) { mutableStateOf(false) }
    val novelReading = remember(thread?.posts, novelActive) {
        if (novelActive) buildNovelReading(thread?.posts.orEmpty()) else null
    }
    // Back leaves the novel reader for the regular thread view before it leaves the thread.
    val navigateBack: () -> Unit = {
        if (novelActive) viewModel.setNovelMode(false) else onNavigateUp()
    }
    BackHandler(enabled = novelActive && galleryRequest == null) { viewModel.setNovelMode(false) }
    NovelSystemBars(
        active = novelActive,
        hidden = novelActive && !novelControlsVisible,
        lightBars = !readingPreferences.novelTheme.isDark,
    )

    val displayedPosts = remember(thread?.posts, replyDisplayMode) {
        val posts = thread?.posts.orEmpty()
        if (replyDisplayMode == ReplyDisplayMode.NESTED) {
            posts.asThreadedPosts(maxDepth = 3)
        } else {
            posts.map { post ->
                ThreadedPost(post = post, actualDepth = 0, visualDepth = 0, parentId = null)
            }
        }
    }
    val listEntries = remember(displayedPosts, commentStates) {
        buildThreadListEntries(displayedPosts, commentStates)
    }
    // Items placed before listEntries in the LazyColumn; index-based scrolling adds this.
    val summaryShown = thread != null && summary != SummaryUi.Hidden
    val hasErrorNotice = loadError != null && thread != null
    val leadingItemCount = (if (summaryShown) 1 else 0) + (if (hasErrorNotice) 1 else 0)
    val jumpToPost: (String) -> Unit = { postId ->
        val postIndex = listEntries.indexOfFirst { it is ThreadListEntry.PostEntry && it.post.post.id == postId }
        if (postIndex >= 0) {
            coroutineScope.launch {
                val returnIndex = listState.firstVisibleItemIndex
                val returnOffset = listState.firstVisibleItemScrollOffset
                listState.animateScrollToItem(postIndex + leadingItemCount)
                highlightedPostId = postId
                val result = snackbarHostState.showSnackbar(
                    message = "已跳到貼文 ${postId.takeLast(10)}",
                    actionLabel = "返回原位置",
                )
                if (result == SnackbarResult.ActionPerformed) {
                    listState.animateScrollToItem(returnIndex, returnOffset)
                }
            }
        }
    }
    val onReplyToClick =
        remember(viewModel) { { id: String -> viewModel.onReplyToClick(id) } }

    LaunchedEffect(readTrackingMode, thread?.posts) {
        if (readTrackingMode == ReadTrackingMode.THREAD_OPENED && thread != null) {
            viewModel.markAllPostsRead()
        }
    }

    LaunchedEffect(listState, displayedPosts, readTrackingMode) {
        if (readTrackingMode != ReadTrackingMode.POST_VISIBLE) return@LaunchedEffect
        val postIds = displayedPosts.mapTo(mutableSetOf()) { it.post.id }

        fun visiblePostIds(): Set<String> {
            val layoutInfo = listState.layoutInfo
            return layoutInfo.visibleItemsInfo.mapNotNullTo(mutableSetOf()) { itemInfo ->
                val postId = itemInfo.key as? String ?: return@mapNotNullTo null
                postId.takeIf {
                    it in postIds && visibleFraction(
                        itemOffset = itemInfo.offset,
                        itemSize = itemInfo.size,
                        viewportStartOffset = layoutInfo.viewportStartOffset,
                        viewportEndOffset = layoutInfo.viewportEndOffset,
                    ) >= 0.5f
                }
            }
        }

        snapshotFlow(::visiblePostIds).collectLatest { candidates ->
            if (candidates.isEmpty()) return@collectLatest
            delay(500)
            candidates.intersect(visiblePostIds()).forEach(viewModel::markPostRead)
        }
    }

    val summaryPosts = remember(thread?.posts, commentStates) {
        thread?.posts.orEmpty().map { post ->
            commentStates[post.id]?.visibleComments?.let { post.copy(comments = it) } ?: post
        }
    }
    // Before the posts are handed over, so novel mode never starts a translation.
    LaunchedEffect(novelActive) { aiViewModel.setPaused(novelActive) }
    LaunchedEffect(summaryPosts) { aiViewModel.onPostsLoaded(summaryPosts) }
    // The list keeps its first visible item, so a card inserted above a reader still at the top
    // would stay out of sight; show it there instead. Readers further down do not move.
    val summaryShownBefore = remember { BooleanArray(1) }
    SideEffect {
        if (summaryShown && !summaryShownBefore[0] && !novelActive &&
            listState.firstVisibleItemIndex == 0 && listState.firstVisibleItemScrollOffset == 0 &&
            !listState.isScrollInProgress
        ) {
            listState.requestScrollToItem(0)
        }
        summaryShownBefore[0] = summaryShown
    }

    ReportVisibleForTranslation(
        listState, listEntries, thread?.title.displayedThreadTitle(), translation != null, aiViewModel::onVisible,
    )

    val prefetchPosts = remember(displayedPosts) { displayedPosts.map { it.post } }
    PrefetchPostImages(listState, prefetchPosts, alwaysUseRawImage)

    LaunchedEffect(authenticationRequiredNotice) {
        val sourceId = authenticationRequiredNotice ?: return@LaunchedEffect
        val result = snackbarHostState.showSnackbar(
            message = "此看板需要登入，請到 Boards 頁面登入",
            actionLabel = "前往 Boards",
        )
        viewModel.consumeAuthenticationRequiredNotice(sourceId)
        if (result == SnackbarResult.ActionPerformed) onNavigateToBoards()
    }

    LaunchedEffect(thread?.posts, galleryRequest?.postId) {
        val request = galleryRequest ?: return@LaunchedEffect
        val currentThread = thread ?: return@LaunchedEffect
        if (currentThread.posts.none { it.id == request.postId }) {
            galleryRequest = null
        }
    }

    // Trigger screenshot capture when save is requested
    LaunchedEffect(isSavingScreenshots) {
        if (isSavingScreenshots) {
            val activity = context as? android.app.Activity ?: run {
                viewModel.onScreenshotsCaptured(emptyList())
                return@LaunchedEffect
            }
            val posts = thread?.posts ?: emptyList()
            val paths = capturePostsAsFiles(
                activity = activity,
                posts = posts,
                alwaysUseRawImage = alwaysUseRawImage,
                sourceId = viewModel.sourceKey,
                threadId = viewModel.threadId,
            )
            viewModel.onScreenshotsCaptured(paths)
        }
    }

    val threadTopBar: @Composable (NovelPalette?) -> Unit = { palette ->
        TopAppBar(
            colors = palette?.let {
                TopAppBarDefaults.topAppBarColors(
                    containerColor = it.chrome,
                    titleContentColor = it.ink,
                    navigationIconContentColor = it.ink,
                    actionIconContentColor = it.ink,
                )
            } ?: TopAppBarDefaults.topAppBarColors(),
            title = {
                Text(
                    text = sourceBoardLabel,
                    style = MaterialTheme.typography.titleSmall,
                    color = palette?.ink ?: Futaba.Ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(enabled = sourceBoardLabel.isNotBlank()) {
                            onNavigateToBoardSection(viewModel.sourceId)
                        }
                        .padding(vertical = 14.dp),
                )
            },
            navigationIcon = {
                IconButton(onClick = navigateBack) {
                    Icon(
                        imageVector = Icons.Outlined.ArrowBack,
                        contentDescription = "Back",
                    )
                }
            },
            actions = {
                if (palette == null) ThreadTranslationAction(aiViewModel, onNavigateToAiSettings)
                if (isSavingScreenshots) {
                    Box(
                        modifier = Modifier.size(48.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(24.dp),
                            strokeWidth = 2.dp,
                        )
                    }
                } else {
                    IconButton(
                        onClick = { viewModel.requestToggleSave() },
                        enabled = !isLoading,
                    ) {
                        Icon(
                            imageVector = if (isSaved) Icons.Filled.Bookmark else Icons.Outlined.BookmarkBorder,
                            contentDescription = if (isSaved) "取消收藏" else "收藏貼文",
                        )
                    }
                }
                IconButton(
                    onClick = { openChooserVisible = true },
                    enabled = thread != null && !isLoading,
                ) {
                    Icon(
                        imageVector = Icons.Default.OpenInBrowser,
                        contentDescription = "開啟原文",
                    )
                }
                Box {
                    IconButton(onClick = { preferencesMenuExpanded = true }) {
                        Icon(
                            imageVector = Icons.Default.MoreVert,
                            contentDescription = "閱讀顯示設定",
                        )
                    }
                    DropdownMenu(
                        expanded = preferencesMenuExpanded,
                        onDismissRequest = { preferencesMenuExpanded = false },
                    ) {
                        DropdownMenuItem(
                            text = { Text("小說模式") },
                            leadingIcon = {
                                if (novelMode) Icon(Icons.Default.Check, contentDescription = null)
                            },
                            onClick = {
                                viewModel.setNovelMode(!novelMode)
                                preferencesMenuExpanded = false
                            },
                        )
                        HorizontalDivider()
                        if (!novelMode) {
                            DropdownMenuItem(
                                text = { Text("時間序＋脈絡跳轉") },
                                leadingIcon = {
                                    if (replyDisplayMode == ReplyDisplayMode.CONTEXTUAL) {
                                        Icon(Icons.Default.Check, contentDescription = null)
                                    }
                                },
                                onClick = {
                                    viewModel.setReplyDisplayMode(ReplyDisplayMode.CONTEXTUAL)
                                    preferencesMenuExpanded = false
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("FB留言風格") },
                                leadingIcon = {
                                    if (replyDisplayMode == ReplyDisplayMode.NESTED) {
                                        Icon(Icons.Default.Check, contentDescription = null)
                                    }
                                },
                                onClick = {
                                    viewModel.setReplyDisplayMode(ReplyDisplayMode.NESTED)
                                    preferencesMenuExpanded = false
                                },
                            )
                            HorizontalDivider()
                        }
                        DropdownMenuItem(
                            text = { Text("滑過貼文才算已讀") },
                            leadingIcon = {
                                if (readTrackingMode == ReadTrackingMode.POST_VISIBLE) {
                                    Icon(Icons.Default.Check, contentDescription = null)
                                }
                            },
                            onClick = {
                                viewModel.setReadTrackingMode(ReadTrackingMode.POST_VISIBLE)
                                preferencesMenuExpanded = false
                            },
                        )
                        DropdownMenuItem(
                            text = { Text("進入串就算已讀") },
                            leadingIcon = {
                                if (readTrackingMode == ReadTrackingMode.THREAD_OPENED) {
                                    Icon(Icons.Default.Check, contentDescription = null)
                                }
                            },
                            onClick = {
                                viewModel.setReadTrackingMode(ReadTrackingMode.THREAD_OPENED)
                                preferencesMenuExpanded = false
                            },
                        )
                    }
                }
            }
        )
    }

    CompositionLocalProvider(LocalPostTranslation provides translation.takeUnless { novelActive }) {
        Box(modifier = Modifier.fillMaxSize()) {
            Scaffold(
                topBar = {
                    if (!novelActive) threadTopBar(null)
                },
                containerColor = if (novelActive) novelPalette.page else MaterialTheme.colorScheme.background,
                contentWindowInsets = if (novelActive) WindowInsets(0) else ScaffoldDefaults.contentWindowInsets,
                snackbarHost = { SnackbarHost(snackbarHostState) },
            ) { padding ->
                if (novelActive && novelReading != null) {
                    NovelReader(
                        reading = novelReading,
                        threadTitle = thread?.title,
                        theme = readingPreferences.novelTheme,
                        fontSize = readingPreferences.novelFontSize,
                        readPostIds = readPostIds,
                        paging = threadPaging,
                        isRefreshing = isLoading,
                        alwaysUseRawImage = alwaysUseRawImage,
                        listState = novelListState,
                        controlsVisible = novelControlsVisible,
                        onToggleControls = { novelControlsVisible = !novelControlsVisible },
                        onThemeChange = viewModel::setNovelTheme,
                        onFontSizeChange = viewModel::setNovelFontSize,
                        onLoadMore = viewModel::loadMorePosts,
                        onSectionReached = { postId ->
                            if (readTrackingMode == ReadTrackingMode.POST_VISIBLE) viewModel.markPostRead(postId)
                        },
                        onMediaClick = { postId, index -> galleryRequest = GalleryRequest(postId, index) },
                        onReplyToClick = onReplyToClick,
                        topBar = { threadTopBar(novelPalette) },
                    )
                } else {
                    PullToRefreshBox(
                        isRefreshing = isLoading,
                        onRefresh = { viewModel.refresh() },
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(padding),
                    ) {

                        Box(modifier = Modifier.fillMaxSize()) {
                            LazyColumn(
                                state = listState,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .widthIn(max = 840.dp)
                                    .align(Alignment.TopCenter),
                                contentPadding = PaddingValues(bottom = 16.dp),
                            ) {
                                if (summaryShown) {
                                    item(key = "thread-summary", contentType = "thread-summary") {
                                        ThreadSummaryPanel(
                                            state = summary,
                                            onSummarize = aiViewModel::summarize,
                                            onOpenAiSettings = onNavigateToAiSettings,
                                        )
                                    }
                                }
                                if (hasErrorNotice) {
                                    item(key = "refresh-error") {
                                        ErrorNotice(message = loadError.orEmpty(), onRetry = viewModel::refresh)
                                    }
                                }
                                itemsIndexed(
                                    listEntries,
                                    key = { _, entry -> entry.key },
                                    contentType = { _, entry -> entry.contentType },
                                ) { index, entry ->
                                    val threadedPost = entry.post
                                    val post = threadedPost.post
                                    val isOriginalPost = post.id == thread?.posts?.firstOrNull()?.id
                                    val groupModifier = if (entry.startsGroup && (index > 0 || leadingItemCount > 0)) {
                                        Modifier.padding(top = PostSpacing)
                                    } else {
                                        Modifier
                                    }
                                    when (entry) {
                                        is ThreadListEntry.PostEntry -> ExtPostCard(
                                            modifier = groupModifier,
                                            post = post,
                                            title = thread?.title,
                                            actualDepth = threadedPost.actualDepth,
                                            visualDepth = threadedPost.visualDepth,
                                            nextVisualDepth = threadedPost.nextVisualDepth,
                                            endsGroup = entry.endsGroup,
                                            isOriginalPost = isOriginalPost,
                                            isRead = post.id in readPostIds,
                                            isHighlighted = post.id == highlightedPostId,
                                            onHighlightDone = {
                                                if (post.id == highlightedPostId) highlightedPostId = null
                                            },
                                            alwaysUseRawImage = alwaysUseRawImage,
                                            onShowReplies = { repliesDialogForPostId = post.id },
                                            onReplyToClick = onReplyToClick,
                                            onMediaClick = { startIndex ->
                                                galleryRequest = GalleryRequest(post.id, startIndex)
                                            },
                                        )

                                        is ThreadListEntry.CommentEntry -> PostCommentBlock(
                                            threadedPost = threadedPost,
                                            isOriginalPost = isOriginalPost,
                                            endsGroup = entry.endsGroup,
                                        ) {
                                            CommentRowView(
                                                row = entry.row,
                                                isLoading = entry.row is CommentRow.More &&
                                                    entry.row.continuation.token in
                                                    commentStates[post.id]?.loadingContinuationTokens.orEmpty(),
                                                alwaysUseRawImage = alwaysUseRawImage,
                                                onLoadContinuation = { continuation ->
                                                    viewModel.loadCommentContinuation(post.id, continuation)
                                                },
                                            )
                                        }
                                    }
                                }
                                if (thread != null) {
                                    item(key = "thread-footer") {
                                        ThreadPagingFooter(
                                            modifier = Modifier.padding(top = PostSpacing),
                                            paging = threadPaging,
                                            isRefreshing = isLoading,
                                            onLoadMore = viewModel::loadMorePosts,
                                        )
                                    }
                                }
                            }

                            when {
                                thread == null && isLoading -> CircularProgressIndicator(
                                    modifier = Modifier.align(Alignment.Center),
                                )
                                thread == null && loadError != null -> ErrorState(
                                    message = loadError.orEmpty(),
                                    onRetry = viewModel::refresh,
                                    modifier = Modifier.align(Alignment.Center),
                                )
                            }
                        }
                    }
                }
            }

            galleryRequest?.let { request ->
                val post = thread?.posts?.firstOrNull { it.id == request.postId }
                if (post != null) {
                    PostGallery(
                        post = post,
                        startIndex = request.startIndex,
                        upscaleSmallImages = upscaleSmallGalleryImages,
                        isSaved = isSaved,
                        isSaving = isSavingScreenshots,
                        onToggleSave = { viewModel.requestToggleSave() },
                        onDismissRequest = { galleryRequest = null },
                        onReplyToClick = { targetId ->
                            galleryRequest = null
                            onReplyToClick(targetId)
                        },
                        onShowReplies = {
                            galleryRequest = null
                            repliesDialogForPostId = post.id
                        },
                    )
                }
            }

            previewPost?.let { post ->
                LaunchedEffect(post, translation != null) {
                if (translation != null) aiViewModel.onOverlayVisible(listOf(post.content))
            }
                AlertDialog(
                    onDismissRequest = { viewModel.dismissPreview() },
                    confirmButton = {
                        TextButton(onClick = { viewModel.dismissPreview() }) { Text("關閉") }
                    },
                    dismissButton = {
                        TextButton(
                            onClick = {
                                viewModel.dismissPreview()
                                jumpToPost(post.id)
                            },
                        ) { Text("跳到原文") }
                    },
                    title = {
                        Column {
                            Text("引用貼文")
                            BodySmallText(
                                text = "${post.author ?: "未知作者"} · ${post.id}",
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    },
                    text = {
                        QuotePreviewContent(
                            post = post,
                            alwaysUseRawImage = alwaysUseRawImage,
                        )
                    },
                )
            }

            repliesDialogForPostId?.let { postId ->
                val dialogReplies = remember(thread, postId) {
                    thread!!.posts.filterRepliesBy(postId)
                }
                val repliesListState = rememberLazyListState()
            ReportVisibleReplies(repliesListState, dialogReplies, translation != null, aiViewModel::onOverlayVisible)
                AlertDialog(
                    onDismissRequest = { repliesDialogForPostId = null },
                    confirmButton = {
                        TextButton(onClick = { repliesDialogForPostId = null }) { Text("關閉") }
                    },
                    title = { Text("回文清單 (${dialogReplies.size})") },
                    text = {
                        LazyColumn(state = repliesListState) {
                            items(dialogReplies, key = { it.id }) { reply ->
                                AppCard(
                                    onClick = {
                                        repliesDialogForPostId = null
                                        jumpToPost(reply.id)
                                    }
                                ) {
                                    Column(modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)) {
                                        Row(
                                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            reply.sourceIconUrl?.let {
                                                AsyncImage(
                                                    model = mediaUrlOrNull(it),
                                                    contentDescription = null,
                                                    modifier = Modifier.size(14.dp),
                                                )
                                            }
                                            LabelMediumText(
                                                text = reply.author ?: "Unknown",
                                                color = MaterialTheme.colorScheme.primary,
                                            )
                                            BodySmallText(reply.id.takeLast(10))
                                        }
                                        HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                                        ParagraphsContent(
                                            paragraphs = reply.content,
                                            alwaysUseRawImage = alwaysUseRawImage,
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.height(6.dp))
                            }
                        }
                    },
                )
            }
        }
    }
}

private const val EXTERNAL_LINK_REJECTED_MESSAGE = "網站連結被安全政策阻擋或已失效"

@Composable
private fun ThreadPagingFooter(
    paging: ThreadPagingState,
    isRefreshing: Boolean,
    onLoadMore: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 20.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        when {
            paging.isAppending -> CircularProgressIndicator(modifier = Modifier.size(28.dp))
            paging.appendError != null -> {
                Text(
                    text = paging.appendError,
                    modifier = Modifier.padding(horizontal = 24.dp),
                    color = MaterialTheme.colorScheme.error,
                )
                TextButton(onClick = onLoadMore) { Text("重試載入更多") }
            }
            paging.hasMore -> FilledTonalButton(
                onClick = onLoadMore,
                enabled = !isRefreshing,
            ) { Text("載入更多") }
            !isRefreshing -> BodySmallText("沒有更多資料")
        }
    }
}

@Composable
private fun ErrorNotice(message: String, onRetry: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = message,
            modifier = Modifier.weight(1f),
            color = MaterialTheme.colorScheme.error,
        )
        TextButton(onClick = onRetry) { Text("重試") }
    }
}

@Composable
private fun ErrorState(
    message: String,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(text = message, color = MaterialTheme.colorScheme.error)
        Button(onClick = onRetry) { Text("重新載入") }
    }
}

@Composable
private fun QuotePreviewContent(post: Post, alwaysUseRawImage: Boolean) {
    val mediaModel = remember(post.content, alwaysUseRawImage) {
        post.content.firstNotNullOfOrNull { paragraph ->
            when (paragraph) {
                is Paragraph.ImageInfo -> if (alwaysUseRawImage) paragraph.raw else paragraph.thumb ?: paragraph.raw
                is Paragraph.VideoInfo -> paragraph.youTubeVideoId?.let(::youTubeThumbnailUrl) ?: paragraph.url
                else -> null
            }
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        ParagraphsContent(
            paragraphs = post.content,
            alwaysUseRawImage = alwaysUseRawImage,
            spacing = 8.dp,
            showMedia = false,
        )
        mediaModel?.let { model ->
            AsyncImage(
                model = mediaUrlOrNull(model),
                contentDescription = "引用貼文媒體預覽",
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 240.dp)
                    .aspectRatio(16f / 9f),
                contentScale = ContentScale.Fit,
            )
        }
    }
}

@Composable
private fun ExtPostCard(
    post: Post,
    title: String?,
    modifier: Modifier = Modifier,
    actualDepth: Int,
    visualDepth: Int,
    nextVisualDepth: Int,
    endsGroup: Boolean,
    isOriginalPost: Boolean,
    isRead: Boolean,
    isHighlighted: Boolean,
    onHighlightDone: () -> Unit,
    alwaysUseRawImage: Boolean,
    onShowReplies: () -> Unit,
    onReplyToClick: (String) -> Unit,
    onMediaClick: (Int) -> Unit,
) {
    val highlightAlpha = remember { Animatable(0f) }
    LaunchedEffect(isHighlighted) {
        if (isHighlighted) {
            highlightAlpha.snapTo(0.35f)
            highlightAlpha.animateTo(0f, animationSpec = tween(durationMillis = HIGHLIGHT_DURATION_MS))
            onHighlightDone()
        }
    }

    PostBlock(
        modifier = modifier,
        visualDepth = visualDepth,
        nextVisualDepth = nextVisualDepth,
        showGuides = !isOriginalPost,
        continuesAbove = false,
        continuesBelow = !endsGroup,
    ) {
        Column {
            PostCard(
                post = post,
                isOriginalPost = isOriginalPost,
                title = title,
                isRead = isRead,
                actualDepth = actualDepth,
                flat = !isOriginalPost,
                highlightAlpha = highlightAlpha.value,
                alwaysUseRawImage = alwaysUseRawImage,
                onShowReplies = onShowReplies,
                onReplyToClick = onReplyToClick,
                onMediaClick = onMediaClick,
            )
            Spacer(modifier = Modifier.height(8.dp))
        }
    }
}

/** Places one comment-list row under its post, continuing the post's reply guides. */
@Composable
private fun PostCommentBlock(
    threadedPost: ThreadedPost,
    isOriginalPost: Boolean,
    endsGroup: Boolean,
    content: @Composable () -> Unit,
) {
    PostBlock(
        visualDepth = threadedPost.visualDepth,
        nextVisualDepth = threadedPost.nextVisualDepth,
        showGuides = !isOriginalPost,
        continuesAbove = true,
        continuesBelow = !endsGroup,
    ) {
        Box(
            modifier = Modifier.padding(
                start = if (isOriginalPost) 16.dp else PostNumberGutter,
                end = 16.dp,
            ),
        ) { content() }
    }
}

/** One LazyColumn row: a post, one of its comments, or its "load more comments" control. */
internal sealed interface ThreadListEntry {
    val post: ThreadedPost
    val key: String
    val contentType: String
    val startsGroup: Boolean
    val endsGroup: Boolean

    data class PostEntry(override val post: ThreadedPost, override val endsGroup: Boolean) : ThreadListEntry {
        override val key get() = post.post.id
        override val contentType get() = "post"
        override val startsGroup get() = true
    }

    data class CommentEntry(
        override val post: ThreadedPost,
        val row: CommentRow,
        override val endsGroup: Boolean,
    ) : ThreadListEntry {
        override val key get() = "comment\u0000${post.post.id}\u0000${row.key}"
        override val contentType get() = "comment"
        override val startsGroup get() = false
    }
}

/** A comment forest flattened so each comment is its own lazy item. */
internal sealed interface CommentRow {
    val depth: Int
    val key: String

    data class Item(val comment: Comment, override val depth: Int) : CommentRow {
        override val key get() = "c\u0000${comment.id}"
    }

    data class More(val continuation: CommentContinuation, override val depth: Int) : CommentRow {
        override val key get() = "m\u0000${continuation.token}"
    }
}

internal fun flattenCommentForest(forest: List<CommentForestItem>): List<CommentRow> = buildList {
    fun visit(item: CommentForestItem, depth: Int) {
        when (item) {
            is CommentForestItem.Node -> {
                add(CommentRow.Item(item.comment, depth))
                item.children.forEach { visit(it, depth + 1) }
            }
            is CommentForestItem.More -> add(CommentRow.More(item.continuation, depth))
        }
    }
    forest.forEach { visit(it, 0) }
}

internal fun buildThreadListEntries(
    posts: List<ThreadedPost>,
    commentStates: Map<String, CommentUiState>,
): List<ThreadListEntry> = buildList {
    posts.forEach { threadedPost ->
        val state = commentStates[threadedPost.post.id]
        val rows = state?.let {
            flattenCommentForest(buildCommentForest(it.visibleComments, it.continuations))
        }.orEmpty()
        add(ThreadListEntry.PostEntry(threadedPost, endsGroup = rows.isEmpty()))
        rows.forEachIndexed { index, row ->
            add(
                ThreadListEntry.CommentEntry(
                    post = threadedPost,
                    row = row,
                    endsGroup = index == rows.lastIndex,
                ),
            )
        }
    }
}

internal sealed interface CommentForestItem {
    data class Node(
        val comment: Comment,
        val children: List<CommentForestItem>,
    ) : CommentForestItem

    data class More(val continuation: CommentContinuation) : CommentForestItem
}

/**
 * Builds a stable forest while keeping malformed missing-parent/cyclic comments visible. Each
 * continuation sits in its level next to its anchor: above it for BEFORE, after its whole subtree
 * for AFTER; with no anchor in that level, at the level's start or end.
 */
internal fun buildCommentForest(
    comments: List<Comment>,
    continuations: List<CommentContinuation>,
): List<CommentForestItem> {
    val commentsById = comments.distinctBy(Comment::id).associateByTo(linkedMapOf(), Comment::id)
    val childrenByParent = commentsById.values.groupBy { comment ->
        comment.parentId?.takeIf { parent -> parent != comment.id && parent in commentsById }
    }
    val continuationsByParent = continuations.distinctBy(CommentContinuation::token).groupBy { continuation ->
        continuation.parentId?.takeIf { it in commentsById }
    }
    val emitted = mutableSetOf<String>()
    val visiting = mutableSetOf<String>()

    fun MutableList<CommentForestItem>.addLevel(
        level: List<Comment>,
        levelContinuations: List<CommentContinuation>,
        node: (Comment) -> CommentForestItem.Node?,
        trailing: MutableList<CommentForestItem>.() -> Unit = {},
    ) {
        val levelIds = level.mapTo(mutableSetOf(), Comment::id)
        val (anchored, edge) = levelContinuations.partition { it.anchorCommentId in levelIds }
        fun more(items: List<CommentContinuation>, side: CommentSide) =
            items.filter { it.side == side }.forEach { add(CommentForestItem.More(it)) }

        more(edge, CommentSide.BEFORE)
        level.forEach { comment ->
            val here = anchored.filter { it.anchorCommentId == comment.id }
            more(here, CommentSide.BEFORE)
            node(comment)?.let(::add)
            more(here, CommentSide.AFTER)
        }
        trailing()
        more(edge, CommentSide.AFTER)
    }

    fun node(comment: Comment): CommentForestItem.Node? {
        if (comment.id in emitted) return null
        if (!visiting.add(comment.id)) {
            emitted += comment.id
            return CommentForestItem.Node(comment.copy(parentId = null), emptyList())
        }
        emitted += comment.id
        val children = buildList {
            addLevel(childrenByParent[comment.id].orEmpty(), continuationsByParent[comment.id].orEmpty(), ::node)
        }
        visiting -= comment.id
        return CommentForestItem.Node(comment, children)
    }

    return buildList {
        addLevel(childrenByParent[null].orEmpty(), continuationsByParent[null].orEmpty(), ::node) {
            commentsById.values.forEach { orphanOrCycle ->
                if (orphanOrCycle.id !in emitted) node(orphanOrCycle.copy(parentId = null))?.let(::add)
            }
        }
    }
}

internal fun continuationLabel(continuation: CommentContinuation, isRoot: Boolean): String {
    val text = when {
        isRoot && continuation.side == CommentSide.BEFORE -> "載入較早留言"
        isRoot -> "載入較新留言"
        continuation.side == CommentSide.BEFORE -> "載入較早回覆"
        else -> "載入更多回覆"
    }
    return continuation.remainingCount?.let { "$text（$it）" } ?: text
}

/** Lays out a flattened comment with the same rails and offsets as a nested branch. */
@Composable
private fun CommentRowView(
    row: CommentRow,
    isLoading: Boolean,
    alwaysUseRawImage: Boolean,
    onLoadContinuation: (CommentContinuation) -> Unit,
) {
    val ancestorInset = (1 until row.depth).sumOf { level -> 8 * level.coerceAtMost(3) + 2 + 8 }.dp
    val visualDepth = row.depth.coerceAtMost(3)
    Row(modifier = Modifier.fillMaxWidth().padding(start = ancestorInset)) {
        if (visualDepth > 0) {
            Box(
                modifier = Modifier
                    .padding(start = (8 * visualDepth).dp)
                    .width(2.dp)
                    .heightIn(min = 28.dp)
                    .background(MaterialTheme.colorScheme.outlineVariant),
            )
        }
        Column(modifier = Modifier.weight(1f).padding(start = if (visualDepth > 0) 8.dp else 0.dp)) {
            when (row) {
                is CommentRow.Item -> CommentItem(comment = row.comment, alwaysUseRawImage = alwaysUseRawImage)
                is CommentRow.More -> if (isLoading) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                } else {
                    TextButton(
                        onClick = { onLoadContinuation(row.continuation) },
                        contentPadding = PaddingValues(0.dp),
                    ) {
                        LabelSmallText(text = continuationLabel(row.continuation, isRoot = row.depth == 0))
                    }
                }
            }
        }
    }
}

/**
 * Leaves a compact, always-visible branch gutter outside of the post surface. The content stays
 * readable at deep nesting levels, while the retained actual depth is shown by [PostCard].
 */
private val PostSpacing = 10.dp
private val ReplyIndent = 24.dp

/** A reply's guide sits just inside its start edge, left of its indented descendants. */
private val ReplyGuideInset = 6.dp

/**
 * Lays out a reply in the Reddit style: below each reply that has replies, one straight guide
 * runs beside all of its descendants, and top-level replies are separated by a divider.
 */
@Composable
private fun PostBlock(
    visualDepth: Int,
    nextVisualDepth: Int,
    showGuides: Boolean,
    modifier: Modifier = Modifier,
    /** True for comment rows: the post's top rule was already drawn above them. */
    continuesAbove: Boolean = false,
    /** True when more rows of the same post follow, so guides stop at this row's edge. */
    continuesBelow: Boolean = false,
    content: @Composable () -> Unit,
) {
    val guideColor = Futaba.Edge
    val ruleColor = Futaba.Rule
    val indentLevels = (visualDepth - 1).coerceAtLeast(0)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .drawBehind {
                if (!showGuides) return@drawBehind
                val spacing = PostSpacing.toPx()
                if (visualDepth <= 1 && !continuesAbove) {
                    drawLine(
                        color = ruleColor,
                        start = Offset(0f, -spacing / 2),
                        end = Offset(size.width, -spacing / 2),
                        strokeWidth = 1.dp.toPx(),
                    )
                }
                if (visualDepth == 0) return@drawBehind

                val strokeWidth = 2.dp.toPx()
                val spacingPx = PostSpacing.toPx()
                fun guideX(depth: Int) = ReplyIndent.toPx() * (depth - 1) + ReplyGuideInset.toPx()
                // A guide crosses the list spacing only while the next post stays in its subtree.
                fun guideEnd(depth: Int) =
                    if (!continuesBelow && nextVisualDepth > depth) size.height + spacingPx else size.height

                for (ancestorDepth in 1 until visualDepth) {
                    drawLine(
                        color = guideColor,
                        start = Offset(guideX(ancestorDepth), 0f),
                        end = Offset(guideX(ancestorDepth), guideEnd(ancestorDepth)),
                        strokeWidth = strokeWidth,
                    )
                }
                // The reply's own guide starts after its content, in the gap above its first child.
                if (!continuesBelow && nextVisualDepth > visualDepth) {
                    drawLine(
                        color = guideColor,
                        start = Offset(guideX(visualDepth), size.height),
                        end = Offset(guideX(visualDepth), size.height + spacingPx),
                        strokeWidth = strokeWidth,
                    )
                }
            },
    ) {
        Box(modifier = Modifier.padding(start = ReplyIndent * indentLevels)) {
            content()
        }
    }
}

@Composable
internal fun PostCard(
    post: Post,
    modifier: Modifier = Modifier,
    isOriginalPost: Boolean = false,
    /** Shown only on the original post, which carries the thread's subject. */
    title: String? = null,
    isRead: Boolean = true,
    actualDepth: Int = 0,
    /** Replies sit directly on the page so the guides and number gutter read as one column. */
    flat: Boolean = false,
    highlightAlpha: Float,
    alwaysUseRawImage: Boolean,
    onShowReplies: () -> Unit,
    onReplyToClick: (String) -> Unit,
    onMediaClick: (index: Int) -> Unit,
) {
    val postState = buildString {
        append(
            when {
                isOriginalPost -> "原始貼文"
                actualDepth > 0 -> "第${actualDepth}層回覆"
                else -> "回覆貼文"
            },
        )
        if (!isRead) append("，未讀")
    }
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .semantics { stateDescription = postState },
        shape = RectangleShape,
        color = if (flat) Color.Transparent else Futaba.Ground,
        contentColor = Futaba.Paper,
    ) {
        Box {
            if (isOriginalPost) {
                OriginalPostBody(
                    post = post,
                    title = title,
                    alwaysUseRawImage = alwaysUseRawImage,
                    onShowReplies = onShowReplies,
                    onReplyToClick = onReplyToClick,
                    onMediaClick = onMediaClick,
                )
            } else {
                ReplyPostBody(
                    post = post,
                    isRead = isRead,
                    alwaysUseRawImage = alwaysUseRawImage,
                    onShowReplies = onShowReplies,
                    onReplyToClick = onReplyToClick,
                    onMediaClick = onMediaClick,
                )
            }
            if (highlightAlpha > 0f) {
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .background(Futaba.Subject.copy(alpha = highlightAlpha)),
                )
            }
        }
    }
}

@Composable
private fun OriginalPostBody(
    post: Post,
    title: String?,
    alwaysUseRawImage: Boolean,
    onShowReplies: () -> Unit,
    onReplyToClick: (String) -> Unit,
    onMediaClick: (index: Int) -> Unit,
) {
    Column(
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        title.displayedThreadTitle()?.let { ThreadTitle(it) }
        PostByline(post = post, number = "No.${post.id}", numberColor = Futaba.Ink)
        ParagraphsContent(
            paragraphs = post.content,
            alwaysUseRawImage = alwaysUseRawImage,
            onReplyToClick = onReplyToClick,
            onMediaClick = onMediaClick,
            spacing = 10.dp,
        )
        PostCitations(post.replyCount, onShowReplies)
    }
}

@Composable
private fun ReplyPostBody(
    post: Post,
    isRead: Boolean,
    alwaysUseRawImage: Boolean,
    onShowReplies: () -> Unit,
    onReplyToClick: (String) -> Unit,
    onMediaClick: (index: Int) -> Unit,
) {
    Row(modifier = Modifier.padding(top = 10.dp, bottom = 6.dp, end = 16.dp)) {
        Text(
            text = post.id.takeLast(PostNumberDigits),
            modifier = Modifier
                .width(PostNumberGutter)
                .padding(end = 10.dp, top = 2.dp),
            style = PostNumberStyle(),
            color = if (isRead) Futaba.Faded else Futaba.Subject,
            textAlign = TextAlign.End,
            maxLines = 1,
        )
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            PostByline(post = post, number = null, numberColor = Futaba.Ink)
            ParagraphsContent(
                paragraphs = post.content,
                alwaysUseRawImage = alwaysUseRawImage,
                onReplyToClick = onReplyToClick,
                onMediaClick = onMediaClick,
                spacing = 6.dp,
            )
            PostCitations(post.replyCount, onShowReplies)
        }
    }
}

@Composable
private fun PostByline(post: Post, number: String?, numberColor: Color) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = post.author ?: "無名氏",
            modifier = Modifier.weight(1f, fill = false),
            style = MaterialTheme.typography.labelLarge,
            color = Futaba.Name,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        number?.let {
            Text(
                text = it,
                style = PostNumberStyle(),
                color = numberColor,
                maxLines = 1,
            )
        }
        post.createdAt?.let {
            Text(
                text = android.text.format.DateUtils.getRelativeTimeSpanString(it).toString(),
                style = PostNumberStyle(),
                color = Futaba.Faded,
                maxLines = 1,
            )
        }
        Spacer(modifier = Modifier.weight(1f))
        (post.comments.size + post.commentContinuations.orEmpty().sumOf { it.remainingCount ?: 0 })
            .takeIf { it > 0 }?.let {
            Icon(
                imageVector = Icons.Outlined.ChatBubbleOutline,
                contentDescription = "$it 則留言",
                modifier = Modifier.size(13.dp),
                tint = Futaba.Faded,
            )
            Text(text = "$it", style = PostNumberStyle(), color = Futaba.Ink)
        }
    }
}

/** "Quoted by N" opens the list of replies that point at this post. */
@Composable
private fun PostCitations(replyCount: Int?, onShowReplies: () -> Unit) {
    val count = replyCount?.takeIf { it > 0 } ?: return
    TextButton(
        onClick = onShowReplies,
        modifier = Modifier.defaultMinSize(minHeight = 48.dp),
        contentPadding = PaddingValues(horizontal = 0.dp),
    ) {
        Text(
            text = "被 $count 則引用",
            style = MaterialTheme.typography.labelMedium,
            color = Futaba.Subject,
        )
    }
}

@Composable
private fun PostNumberStyle() =
    MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum")

private const val PostNumberDigits = 6
private val CommentImageMaxHeight = 120.dp
private val PostNumberGutter = 56.dp

@Composable
private fun CommentItem(comment: Comment, alwaysUseRawImage: Boolean) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(
                horizontal = 8.dp,
                vertical = 4.dp
            ),
        verticalAlignment = Alignment.Top,
    ) {
        CommentAvatar(comment.reaction)
        Spacer(modifier = Modifier.width(8.dp))
        Column(modifier = Modifier.weight(1f)) {
            comment.author?.let {
                LabelMediumText(
                    text = it,
                    color = Futaba.Name,
                )
            }
            ParagraphsContent(
                paragraphs = comment.content,
                alwaysUseRawImage = alwaysUseRawImage,
                useSmallText = true,
            )
        }
    }
}

@Composable
private fun CommentAvatar(reaction: CommentReaction?) {
    Box(
        modifier = Modifier
            .size(36.dp)
            .background(MaterialTheme.colorScheme.surfaceVariant, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        val (label, color) = when (reaction) {
            CommentReaction.UP -> "推" to Futaba.Paper
            CommentReaction.DOWN -> "噓" to Futaba.Subject
            CommentReaction.NEUTRAL -> "→" to Futaba.Heat
            null -> return@Box
        }
        Text(
            text = label,
            color = color,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
        )
    }
}

@Composable
private fun ParagraphsContent(
    paragraphs: List<Paragraph>,
    alwaysUseRawImage: Boolean,
    onReplyToClick: ((String) -> Unit)? = null,
    onMediaClick: ((index: Int) -> Unit)? = null,
    useSmallText: Boolean = false,
    spacing: Dp = 0.dp,
    showMedia: Boolean = true,
) {
    val translation = LocalPostTranslation.current
    val showOriginal = remember(paragraphs) { mutableStateOf(false) }
    val toggleOriginal = remember(showOriginal) { { showOriginal.value = !showOriginal.value } }
    val slots = remember(paragraphs, translation, showOriginal.value) {
        paragraphSlots(paragraphs, translation, showOriginal.value)
    }
    // One container per post or comment: selection across recycled LazyColumn rows is unreliable.
    SelectionContainer {
        Column(verticalArrangement = Arrangement.spacedBy(spacing)) {
            var mediaIndex = 0
            slots.forEach { slot ->
                if (slot is ParagraphSlot.Translated) {
                    TranslatedBlock(
                        slot = slot,
                        small = useSmallText,
                        modifier = if (slot.tappable) Modifier.onPlainTap(toggleOriginal) else Modifier,
                    )
                    return@forEach
                }
                val paragraph = paragraphs[(slot as ParagraphSlot.Original).index]
                val isMedia = paragraph is Paragraph.ImageInfo || paragraph is Paragraph.VideoInfo
                if (isMedia && !showMedia) return@forEach
                val index = if (isMedia) mediaIndex++ else -1
                val content: @Composable () -> Unit = {
                    when (paragraph) {
                        is Paragraph.Text -> if (useSmallText) paragraph.Small() else paragraph.View()
                        is Paragraph.RichText -> if (useSmallText) paragraph.Small() else paragraph.View()
                        is Paragraph.Quote -> paragraph.Small()
                        is Paragraph.ReplyTo -> DisableSelection {
                            if (useSmallText) paragraph.Small() else paragraph.View(onReplyToClick)
                        }
                        is Paragraph.Link -> if (useSmallText) paragraph.Small() else paragraph.View()
                        is Paragraph.ImageInfo -> paragraph.View(
                            alwaysUseRawImage,
                            onClick = onMediaClick?.let { cb -> { cb(index) } },
                            maxHeight = if (useSmallText) CommentImageMaxHeight else null,
                        )
                        is Paragraph.VideoInfo -> paragraph.View(onClick = onMediaClick?.let { cb -> { cb(index) } })
                    }
                }
                // A wrapper is a layout node of its own; only tappable paragraphs get one, so
                // paragraphs that emit nothing add no spacing gap.
                if (slot.tappable) Box(modifier = Modifier.onPlainTap(toggleOriginal)) { content() } else content()
            }
        }
    }
}
