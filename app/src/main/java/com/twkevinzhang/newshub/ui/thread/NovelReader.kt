package com.twkevinzhang.newshub.ui.thread

import android.app.Activity
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsIgnoringVisibility
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsIgnoringVisibility
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextIndent
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.material3.LocalContentColor
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.launch
import com.twkevinzhang.extension_api.model.Paragraph
import com.twkevinzhang.extension_api.model.Post
import com.twkevinzhang.newshub.data.NOVEL_FONT_SIZE_MAX
import com.twkevinzhang.newshub.data.NOVEL_FONT_SIZE_MIN
import com.twkevinzhang.newshub.data.NovelTheme
import com.twkevinzhang.newshub.ui.component.Small
import com.twkevinzhang.newshub.ui.component.View
import java.util.Locale

internal data class NovelPalette(val page: Color, val ink: Color, val faded: Color) {
    val chrome: Color get() = ink.copy(alpha = 0.07f).compositeOver(page)
}

internal val NovelTheme.palette: NovelPalette
    get() = when (this) {
        NovelTheme.NIGHT -> NovelPalette(Color(0xFF1C1B19), Color(0xFFCFC8BA), Color(0xFF7D776C))
        NovelTheme.PAPER -> NovelPalette(Color(0xFFE9E6DF), Color(0xFF2B2925), Color(0xFF8A857B))
        NovelTheme.MOSS -> NovelPalette(Color(0xFF1E2420), Color(0xFFC3CCBF), Color(0xFF76806F))
    }

internal val NovelTheme.isDark: Boolean get() = this != NovelTheme.PAPER

private sealed interface NovelItem {
    val key: String

    /** Index into [NovelReading.sections]; -1 for items outside the poster's sections. */
    val sectionIndex: Int

    data class Heading(val title: String?, val author: String?) : NovelItem {
        override val key = "novel-heading"
        override val sectionIndex = 0
    }

    data class ChapterTitle(val chapter: NovelSection.Chapter, override val sectionIndex: Int) : NovelItem {
        override val key = "novel-title-${chapter.post.id}"
    }

    data class Block(
        val post: Post,
        val block: NovelBlock,
        val position: Int,
        val isNote: Boolean,
        override val sectionIndex: Int,
    ) : NovelItem {
        override val key = "novel-${post.id}-$position"
    }

    data class Skipped(val postId: String, val count: Int, override val sectionIndex: Int) : NovelItem {
        override val key = "novel-skipped-$postId"
    }

    data class OthersHeading(val count: Int) : NovelItem {
        override val key = "novel-others"
        override val sectionIndex = -1
    }

    data class OtherReply(val post: Post, val blocks: List<NovelBlock>) : NovelItem {
        override val key = "novel-other-${post.id}"
        override val sectionIndex = -1
    }
}

private data class NovelLayout(
    val items: List<NovelItem>,
    /** Item key that closes each section, used to mark the post read once it is reached. */
    val sectionEndKeys: Map<String, String>,
)

private fun layoutNovel(
    reading: NovelReading,
    title: String?,
    showOthers: Boolean,
): NovelLayout {
    val items = mutableListOf<NovelItem>(
        NovelItem.Heading(title, reading.sections.firstOrNull()?.post?.author),
    )
    val endKeys = mutableMapOf<String, String>()
    reading.sections.forEachIndexed { sectionIndex, section ->
        if (section is NovelSection.Chapter) items += NovelItem.ChapterTitle(section, sectionIndex)
        section.blocks.forEachIndexed { position, block ->
            items += NovelItem.Block(section.post, block, position, section is NovelSection.Note, sectionIndex)
        }
        endKeys[items.last().key] = section.post.id
        if (section.skippedReplies > 0) {
            items += NovelItem.Skipped(section.post.id, section.skippedReplies, sectionIndex)
        }
    }
    if (showOthers && reading.otherReplies.isNotEmpty()) {
        items += NovelItem.OthersHeading(reading.otherReplies.size)
        reading.otherReplies.forEach { items += NovelItem.OtherReply(it, novelBlocks(it.content)) }
    }
    return NovelLayout(items, endKeys)
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
internal fun NovelReader(
    reading: NovelReading,
    threadTitle: String?,
    theme: NovelTheme,
    fontSize: Int,
    readPostIds: Set<String>,
    paging: ThreadPagingState,
    isRefreshing: Boolean,
    alwaysUseRawImage: Boolean,
    listState: LazyListState,
    controlsVisible: Boolean,
    onToggleControls: () -> Unit,
    onThemeChange: (NovelTheme) -> Unit,
    onFontSizeChange: (Int) -> Unit,
    onLoadMore: () -> Unit,
    onSectionReached: (postId: String) -> Unit,
    onMediaClick: (postId: String, index: Int) -> Unit,
    onReplyToClick: (String) -> Unit,
    topBar: @Composable () -> Unit,
) {
    val palette = theme.palette
    val coroutineScope = rememberCoroutineScope()
    val layout = remember(reading, threadTitle, paging.hasMore) {
        layoutNovel(reading, threadTitle, showOthers = !paging.hasMore)
    }
    val items = layout.items
    var fontPanelOpen by remember { mutableStateOf(false) }
    var chaptersOpen by remember { mutableStateOf(false) }

    val progress by remember(listState) {
        derivedStateOf {
            val info = listState.layoutInfo
            val total = info.totalItemsCount
            val first = info.visibleItemsInfo.firstOrNull() ?: return@derivedStateOf 0f
            if (total <= 1) return@derivedStateOf 0f
            val within = if (first.size > 0) -first.offset.toFloat() / first.size else 0f
            val lastFullyShown = info.visibleItemsInfo.last().let {
                it.index == total - 1 && it.offset + it.size <= info.viewportEndOffset
            }
            if (lastFullyShown) 1f else ((first.index + within) / (total - 1)).coerceIn(0f, 1f)
        }
    }
    val currentSectionIndex by remember(listState, items) {
        derivedStateOf {
            items.getOrNull(listState.firstVisibleItemIndex)?.sectionIndex
                ?.takeIf { it >= 0 } ?: reading.sections.lastIndex
        }
    }

    val latestPaging by rememberUpdatedState(paging)
    LaunchedEffect(listState) {
        snapshotFlow {
            val info = listState.layoutInfo
            val last = info.visibleItemsInfo.lastOrNull()?.index ?: -1
            info.totalItemsCount > 0 && last >= info.totalItemsCount - NovelPrefetchItems
        }
            .distinctUntilChanged()
            .filter { it }
            .collect { if (latestPaging.canAppend) onLoadMore() }
    }

    val endKeys by rememberUpdatedState(layout.sectionEndKeys)
    LaunchedEffect(listState) {
        snapshotFlow { listState.layoutInfo.visibleItemsInfo.mapNotNull { endKeys[it.key] } }
            .distinctUntilChanged()
            .collectLatest { postIds -> postIds.forEach(onSectionReached) }
    }

    val statusInset = WindowInsets.statusBarsIgnoringVisibility.asPaddingValues().calculateTopPadding()
    val navInset = WindowInsets.navigationBarsIgnoringVisibility.asPaddingValues().calculateBottomPadding()

    CompositionLocalProvider(LocalContentColor provides palette.ink) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(palette.page),
        ) {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 720.dp)
                    .align(Alignment.TopCenter)
                    .pointerInput(Unit) { detectTapGestures(onTap = { onToggleControls() }) },
                contentPadding = PaddingValues(
                    start = NovelMargin,
                    end = NovelMargin,
                    top = statusInset + 40.dp,
                    bottom = navInset + 72.dp,
                ),
            ) {
                itemsIndexed(items, key = { _, item -> item.key }) { _, item ->
                    NovelItemView(
                        item = item,
                        palette = palette,
                        fontSize = fontSize,
                        alwaysUseRawImage = alwaysUseRawImage,
                        onMediaClick = onMediaClick,
                        onReplyToClick = onReplyToClick,
                    )
                }
                item(key = "novel-footer") {
                    NovelFooter(paging, isRefreshing, palette, onLoadMore)
                }
            }

            NovelProgressLine(
                progress = progress,
                palette = palette,
                modifier = Modifier.align(Alignment.TopStart),
            )

            AnimatedVisibility(
                visible = controlsVisible,
                modifier = Modifier.align(Alignment.TopCenter),
                enter = slideInVertically { -it } + fadeIn(),
                exit = slideOutVertically { -it } + fadeOut(),
            ) {
                topBar()
            }

            NovelControls(
                visible = controlsVisible,
                palette = palette,
                theme = theme,
                fontSize = fontSize,
                progress = progress,
                fontPanelOpen = fontPanelOpen,
                onFontPanelToggle = { fontPanelOpen = !fontPanelOpen },
                onThemeChange = onThemeChange,
                onFontSizeChange = onFontSizeChange,
                onChaptersOpen = { chaptersOpen = true },
            )
        }

        if (chaptersOpen) {
            ModalBottomSheet(
                onDismissRequest = { chaptersOpen = false },
                containerColor = palette.chrome,
                contentColor = palette.ink,
            ) {
                NovelChapterList(
                    reading = reading,
                    currentSectionIndex = currentSectionIndex,
                    readPostIds = readPostIds,
                    paging = paging,
                    palette = palette,
                    onChapterClick = { chapter ->
                        chaptersOpen = false
                        val index = items.indexOfFirst {
                            it is NovelItem.ChapterTitle && it.chapter.post.id == chapter.post.id
                        }
                        if (index >= 0) coroutineScope.launch { listState.scrollToItem(index) }
                    },
                    onOthersClick = {
                        chaptersOpen = false
                        val index = items.indexOfFirst { it is NovelItem.OthersHeading }
                        if (index >= 0) coroutineScope.launch { listState.scrollToItem(index) }
                    },
                    onLoadMore = onLoadMore,
                )
            }
        }
    }
}

private const val NovelPrefetchItems = 6
private val NovelMargin = 24.dp

@Composable
private fun novelProseStyle(fontSize: Int, color: Color, indent: Boolean = true) = TextStyle(
    fontFamily = FontFamily.Serif,
    fontSize = fontSize.sp,
    lineHeight = (fontSize * 1.85f).sp,
    textIndent = if (indent) TextIndent(firstLine = (fontSize * 2).sp) else TextIndent.None,
    textAlign = TextAlign.Justify,
    lineBreak = LineBreak.Paragraph,
    color = color,
)

@Composable
private fun NovelItemView(
    item: NovelItem,
    palette: NovelPalette,
    fontSize: Int,
    alwaysUseRawImage: Boolean,
    onMediaClick: (postId: String, index: Int) -> Unit,
    onReplyToClick: (String) -> Unit,
) {
    when (item) {
        is NovelItem.Heading -> Column(modifier = Modifier.padding(bottom = (fontSize * 2).dp)) {
            item.title?.takeUnless { it.isBlank() || it == "無題" }?.let {
                Text(
                    text = it,
                    style = TextStyle(
                        fontFamily = FontFamily.Serif,
                        fontSize = (fontSize * 1.45f).sp,
                        lineHeight = (fontSize * 1.45f * 1.4f).sp,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.ink,
                    ),
                )
            }
            item.author?.let {
                Text(
                    text = it,
                    modifier = Modifier.padding(top = 10.dp),
                    style = TextStyle(fontSize = (fontSize * 0.8f).sp, color = palette.faded),
                )
            }
        }

        is NovelItem.ChapterTitle -> Text(
            text = item.chapter.title,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = (fontSize * 2.5f).dp, bottom = (fontSize * 1.4f).dp)
                .semantics { contentDescription = item.chapter.title },
            style = TextStyle(
                fontFamily = FontFamily.Serif,
                fontSize = (fontSize * 1.2f).sp,
                lineHeight = (fontSize * 1.2f * 1.5f).sp,
                fontWeight = FontWeight.Medium,
                color = palette.ink,
            ),
        )

        is NovelItem.Block -> {
            val size = if (item.isNote) (fontSize * 0.85f).toInt() else fontSize
            val color = if (item.isNote) palette.faded else palette.ink
            NovelBlockView(
                block = item.block,
                post = item.post,
                fontSize = size,
                color = color,
                alwaysUseRawImage = alwaysUseRawImage,
                onMediaClick = onMediaClick,
                onReplyToClick = onReplyToClick,
                modifier = Modifier.padding(
                    top = if (item.isNote && item.position == 0) (fontSize * 1.5f).dp else 0.dp,
                    bottom = (size * 0.6f).dp,
                ),
            )
        }

        is NovelItem.Skipped -> Text(
            text = "略過 ${item.count} 則回覆",
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = (fontSize * 0.8f).dp),
            style = TextStyle(fontSize = (fontSize * 0.7f).sp, color = palette.faded, textAlign = TextAlign.Center),
        )

        is NovelItem.OthersHeading -> Column(modifier = Modifier.padding(top = (fontSize * 3).dp, bottom = 12.dp)) {
            Box(
                modifier = Modifier
                    .width(32.dp)
                    .height(1.dp)
                    .background(palette.faded),
            )
            Text(
                text = "其他回覆 ${item.count} 則",
                modifier = Modifier.padding(top = 16.dp),
                style = TextStyle(fontSize = (fontSize * 0.85f).sp, color = palette.faded),
            )
        }

        is NovelItem.OtherReply -> Column(modifier = Modifier.padding(vertical = 10.dp)) {
            val size = (fontSize * 0.85f).toInt()
            Text(
                text = item.post.author ?: "匿名",
                style = TextStyle(fontSize = (size * 0.85f).sp, color = palette.faded),
            )
            item.blocks.forEach { block ->
                NovelBlockView(
                    block = block,
                    post = item.post,
                    fontSize = size,
                    color = palette.ink,
                    indent = false,
                    alwaysUseRawImage = alwaysUseRawImage,
                    onMediaClick = onMediaClick,
                    onReplyToClick = onReplyToClick,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
        }
    }
}

@Composable
private fun NovelBlockView(
    block: NovelBlock,
    post: Post,
    fontSize: Int,
    color: Color,
    alwaysUseRawImage: Boolean,
    onMediaClick: (postId: String, index: Int) -> Unit,
    onReplyToClick: (String) -> Unit,
    modifier: Modifier = Modifier,
    indent: Boolean = true,
) {
    when (block) {
        is NovelBlock.Prose -> SelectionContainer(modifier = modifier) {
            Text(
                text = block.text,
                modifier = Modifier.fillMaxWidth(),
                style = novelProseStyle(fontSize, color, indent),
            )
        }

        is NovelBlock.Embedded -> Box(modifier = modifier.padding(vertical = 8.dp)) {
            val onClick = block.mediaIndex?.let { index -> { onMediaClick(post.id, index) } }
            when (val paragraph = block.paragraph) {
                is Paragraph.ImageInfo -> paragraph.View(alwaysUseRawImage, onClick = onClick)
                is Paragraph.VideoInfo -> paragraph.View(onClick = onClick)
                is Paragraph.Link -> paragraph.View()
                is Paragraph.Quote -> paragraph.Small()
                is Paragraph.ReplyTo -> paragraph.View(onReplyToClick)
                is Paragraph.Text, is Paragraph.RichText -> Unit
            }
        }
    }
}

@Composable
private fun NovelProgressLine(progress: Float, palette: NovelPalette, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .fillMaxWidth(progress)
            .height(2.dp)
            .background(palette.faded.copy(alpha = 0.7f)),
    )
}

@Composable
private fun BoxScope.NovelControls(
    visible: Boolean,
    palette: NovelPalette,
    theme: NovelTheme,
    fontSize: Int,
    progress: Float,
    fontPanelOpen: Boolean,
    onFontPanelToggle: () -> Unit,
    onThemeChange: (NovelTheme) -> Unit,
    onFontSizeChange: (Int) -> Unit,
    onChaptersOpen: () -> Unit,
) {
    AnimatedVisibility(
        visible = visible,
        modifier = Modifier.align(Alignment.BottomCenter),
        enter = slideInVertically { it } + fadeIn(),
        exit = slideOutVertically { it } + fadeOut(),
    ) {
        Surface(color = palette.chrome, contentColor = palette.ink) {
            Column(modifier = Modifier.navigationBarsPadding().padding(horizontal = 12.dp, vertical = 4.dp)) {
                if (fontPanelOpen) {
                    var draft by remember(fontSize) { mutableFloatStateOf(fontSize.toFloat()) }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("A", fontSize = 13.sp, fontFamily = FontFamily.Serif)
                        Slider(
                            value = draft,
                            onValueChange = { draft = it },
                            onValueChangeFinished = { onFontSizeChange(draft.toInt()) },
                            valueRange = NOVEL_FONT_SIZE_MIN.toFloat()..NOVEL_FONT_SIZE_MAX.toFloat(),
                            steps = (NOVEL_FONT_SIZE_MAX - NOVEL_FONT_SIZE_MIN) / 2 - 1,
                            modifier = Modifier
                                .weight(1f)
                                .padding(horizontal = 12.dp),
                            colors = SliderDefaults.colors(
                                thumbColor = palette.ink,
                                activeTrackColor = palette.ink,
                                inactiveTrackColor = palette.faded.copy(alpha = 0.4f),
                                activeTickColor = palette.page,
                                inactiveTickColor = palette.faded,
                            ),
                        )
                        Text("A", fontSize = 22.sp, fontFamily = FontFamily.Serif)
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onFontPanelToggle) {
                        Text(
                            text = "Aa",
                            fontFamily = FontFamily.Serif,
                            fontSize = 18.sp,
                            modifier = Modifier.semantics { contentDescription = "字級" },
                        )
                    }
                    IconButton(onClick = { onThemeChange(theme.next()) }) {
                        Box(
                            modifier = Modifier
                                .size(22.dp)
                                .background(theme.next().palette.page, CircleShape)
                                .border(1.5.dp, palette.ink, CircleShape)
                                .semantics { contentDescription = "切換底色" },
                        )
                    }
                    IconButton(onClick = onChaptersOpen) {
                        Icon(Icons.AutoMirrored.Filled.List, contentDescription = "章節")
                    }
                    Spacer(modifier = Modifier.weight(1f))
                    Text(
                        text = "${(progress * 100).toInt()}%",
                        modifier = Modifier.padding(end = 12.dp),
                        style = TextStyle(fontSize = 13.sp, color = palette.faded),
                    )
                }
            }
        }
    }
}

@Composable
private fun NovelChapterList(
    reading: NovelReading,
    currentSectionIndex: Int,
    readPostIds: Set<String>,
    paging: ThreadPagingState,
    palette: NovelPalette,
    onChapterClick: (NovelSection.Chapter) -> Unit,
    onOthersClick: () -> Unit,
    onLoadMore: () -> Unit,
) {
    val currentPostId = reading.sections.getOrNull(currentSectionIndex)?.post?.id
    LazyColumn(modifier = Modifier.padding(bottom = 24.dp)) {
        items(reading.chapters, key = { it.post.id }) { chapter ->
            val marker = when {
                chapter.post.id == currentPostId -> "◐"
                chapter.post.id in readPostIds -> "●"
                else -> "○"
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onChapterClick(chapter) }
                    .padding(horizontal = 24.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Text(marker, color = palette.faded, fontSize = 14.sp)
                Text(
                    text = chapter.title,
                    modifier = Modifier.weight(1f),
                    fontFamily = FontFamily.Serif,
                    fontSize = 16.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    fontWeight = if (chapter.post.id == currentPostId) FontWeight.SemiBold else FontWeight.Normal,
                )
                Text(chapter.charCount.charCountLabel(), color = palette.faded, fontSize = 13.sp)
            }
        }
        item(key = "chapters-tail") {
            when {
                paging.isAppending -> Box(
                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                    contentAlignment = Alignment.Center,
                ) { CircularProgressIndicator(modifier = Modifier.size(20.dp), color = palette.faded) }

                paging.hasMore -> TextButton(
                    onClick = onLoadMore,
                    modifier = Modifier.padding(horizontal = 12.dp),
                ) { Text("載入更多章節", color = palette.ink) }

                reading.otherReplies.isNotEmpty() -> Text(
                    text = "其他回覆 ${reading.otherReplies.size} 則",
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClick = onOthersClick)
                        .padding(horizontal = 24.dp, vertical = 14.dp),
                    color = palette.faded,
                    fontSize = 14.sp,
                )
            }
        }
    }
}

private fun Int.charCountLabel(): String =
    if (this >= 1000) String.format(Locale.ROOT, "%.1fk 字", this / 1000f) else "$this 字"

@Composable
private fun NovelFooter(
    paging: ThreadPagingState,
    isRefreshing: Boolean,
    palette: NovelPalette,
    onLoadMore: () -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 32.dp),
        contentAlignment = Alignment.Center,
    ) {
        when {
            paging.isAppending -> CircularProgressIndicator(modifier = Modifier.size(24.dp), color = palette.faded)
            paging.appendError != null -> TextButton(onClick = onLoadMore) {
                Text(paging.appendError, color = palette.ink, textAlign = TextAlign.Center)
            }
            paging.hasMore -> TextButton(onClick = onLoadMore, enabled = !isRefreshing) {
                Text("載入更多", color = palette.ink)
            }
            else -> Box(
                modifier = Modifier
                    .size(4.dp)
                    .background(palette.faded, CircleShape),
            )
        }
    }
}

/** Hides the system bars while reading and matches their icon colour to the page. */
@Composable
internal fun NovelSystemBars(active: Boolean, hidden: Boolean, lightBars: Boolean) {
    val view = LocalView.current
    DisposableEffect(view, active, hidden, lightBars) {
        val window = (view.context as? Activity)?.window
        val controller = window?.let { WindowCompat.getInsetsController(it, view) }
        val previousLight = controller?.isAppearanceLightStatusBars
        val previousNavLight = controller?.isAppearanceLightNavigationBars
        if (controller != null && active) {
            controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller.isAppearanceLightStatusBars = lightBars
            controller.isAppearanceLightNavigationBars = lightBars
            if (hidden) {
                controller.hide(WindowInsetsCompat.Type.systemBars())
            } else {
                controller.show(WindowInsetsCompat.Type.systemBars())
            }
        }
        onDispose {
            if (controller != null && active) {
                controller.show(WindowInsetsCompat.Type.systemBars())
                previousLight?.let { controller.isAppearanceLightStatusBars = it }
                previousNavLight?.let { controller.isAppearanceLightNavigationBars = it }
            }
        }
    }
}
