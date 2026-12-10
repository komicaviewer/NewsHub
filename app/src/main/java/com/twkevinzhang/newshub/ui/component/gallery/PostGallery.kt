package com.twkevinzhang.newshub.ui.component.gallery

import android.text.format.DateUtils
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import coil.request.ImageRequest
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeStyle
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.hazeEffect
import dev.chrisbanes.haze.hazeSource
import kotlinx.coroutines.launch
import me.saket.telephoto.zoomable.DoubleClickToZoomListener
import me.saket.telephoto.zoomable.ZoomSpec
import me.saket.telephoto.zoomable.ZoomableState
import me.saket.telephoto.zoomable.coil.ZoomableAsyncImage
import me.saket.telephoto.zoomable.rememberZoomableImageState
import me.saket.telephoto.zoomable.rememberZoomableState
import com.twkevinzhang.extension_api.model.Paragraph
import com.twkevinzhang.extension_api.model.Post
import com.twkevinzhang.extension_api.model.plainText
import com.twkevinzhang.newshub.ui.component.Small
import com.twkevinzhang.newshub.ui.component.View
import com.twkevinzhang.newshub.ui.component.animated
import com.twkevinzhang.newshub.ui.component.mediaUrlOrNull

private val MediaCanvas = Color(0xFF08070A)
private const val ChromeFadeMillis = 200
private const val CollapsedCaptionLines = 3
private const val ExpandedPanelMaxHeightFraction = 0.6f
private const val DoubleTapZoomFactor = 2.5f
private const val MaxZoomFactor = 5f
internal const val GalleryCaptionTag = "gallery_caption"
internal const val GalleryExpandedContentTag = "gallery_expanded_content"

/**
 * Below Android 12 Haze cannot blur, so [HazeStyle.fallbackTint] carries the glass on its own and
 * is more opaque than the tint used over a real blur.
 */
private val GlassStyle = HazeStyle(
    backgroundColor = MediaCanvas,
    tint = HazeTint(Color.Black.copy(alpha = 0.35f)),
    blurRadius = 24.dp,
    noiseFactor = 0f,
    fallbackTint = HazeTint(Color.Black.copy(alpha = 0.72f)),
)

internal fun galleryMediaItems(paragraphs: List<Paragraph>): List<Paragraph> =
    paragraphs.filter { it is Paragraph.ImageInfo || it is Paragraph.VideoInfo }

internal fun galleryInitialPage(startIndex: Int, itemCount: Int): Int =
    if (itemCount <= 0) 0 else startIndex.coerceIn(0, itemCount - 1)

/** Plain-text preview of a post's non-media paragraphs, for the collapsed caption. */
internal fun galleryCaption(paragraphs: List<Paragraph>): String =
    paragraphs.mapNotNull { paragraph ->
        when (paragraph) {
            is Paragraph.Text -> paragraph.content
            is Paragraph.RichText -> paragraph.plainText()
            is Paragraph.Quote -> "> ${paragraph.content}"
            is Paragraph.ReplyTo -> ">>${paragraph.targetId}"
            is Paragraph.Link -> paragraph.content
            is Paragraph.ImageInfo, is Paragraph.VideoInfo -> null
        }?.trim()?.takeIf(String::isNotEmpty)
    }.joinToString(separator = "\n")

/** Inside keeps small images at their own size; Fit enlarges them until one side meets the screen. */
internal fun galleryContentScale(upscaleSmallImages: Boolean): ContentScale =
    if (upscaleSmallImages) ContentScale.Fit else ContentScale.Inside

internal data class GalleryChrome(val showTopBar: Boolean, val showBottomPanel: Boolean)

/**
 * A video player owns its own taps and draws its controls along the bottom edge, so on a video
 * page the top bar stays reachable and the bottom panel stays out of the controls' way.
 */
internal fun galleryChrome(chromeVisible: Boolean, isVideoPage: Boolean): GalleryChrome =
    GalleryChrome(
        showTopBar = chromeVisible || isVideoPage,
        showBottomPanel = chromeVisible && !isVideoPage,
    )

/** Zooms in around the tap from the fitted size; any zoom at all resets on the next double tap. */
private object ZoomInOrReset : DoubleClickToZoomListener {
    override suspend fun onDoubleClick(state: ZoomableState, centroid: Offset) {
        val zoomFraction = state.zoomFraction ?: return
        if (zoomFraction > 0.01f) {
            state.resetZoom()
        } else {
            state.zoomBy(zoomFactor = DoubleTapZoomFactor, centroid = centroid)
        }
    }
}

@Composable
fun PostGallery(
    post: Post,
    startIndex: Int = 0,
    upscaleSmallImages: Boolean = false,
    isSaved: Boolean = false,
    isSaving: Boolean = false,
    onToggleSave: (() -> Unit)? = null,
    onDismissRequest: () -> Unit,
    onReplyToClick: ((String) -> Unit)? = null,
    onShowReplies: (() -> Unit)? = null,
) {
    val mediaItems = remember(post.content) { galleryMediaItems(post.content) }
    val nonMediaParagraphs = remember(post.content) {
        post.content.filterNot { it is Paragraph.ImageInfo || it is Paragraph.VideoInfo }
    }

    if (mediaItems.isEmpty()) {
        LaunchedEffect(Unit) { onDismissRequest() }
        return
    }

    val initialPage = galleryInitialPage(startIndex, mediaItems.size)
    val pagerState = rememberPagerState(initialPage = initialPage) { mediaItems.size }
    val thumbnailState = rememberLazyListState(initialFirstVisibleItemIndex = initialPage)
    val coroutineScope = rememberCoroutineScope()
    val hazeState = remember { HazeState() }
    var chromeVisible by rememberSaveable { mutableStateOf(true) }
    var captionExpanded by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(pagerState.currentPage) {
        if (mediaItems.size > 1) thumbnailState.animateScrollToItem(pagerState.currentPage)
    }

    Dialog(
        onDismissRequest = onDismissRequest,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .background(MediaCanvas),
        ) {
            val expandedPanelMaxHeight = maxHeight * ExpandedPanelMaxHeightFraction
            val chrome = galleryChrome(
                chromeVisible = chromeVisible,
                isVideoPage = mediaItems[pagerState.currentPage] is Paragraph.VideoInfo,
            )

            GalleryMediaPager(
                mediaItems = mediaItems,
                pagerState = pagerState,
                contentScale = galleryContentScale(upscaleSmallImages),
                onMediaTap = { chromeVisible = !chromeVisible },
                modifier = Modifier
                    .fillMaxSize()
                    .hazeSource(hazeState),
            )

            AnimatedVisibility(
                visible = chrome.showTopBar,
                enter = fadeIn(tween(ChromeFadeMillis)),
                exit = fadeOut(tween(ChromeFadeMillis)),
                modifier = Modifier.align(Alignment.TopCenter),
            ) {
                GalleryTopBar(
                    currentPage = pagerState.currentPage,
                    pageCount = mediaItems.size,
                    isSaved = isSaved,
                    isSaving = isSaving,
                    onToggleSave = onToggleSave,
                    onDismissRequest = onDismissRequest,
                    modifier = Modifier.hazeEffect(hazeState, GlassStyle),
                )
            }

            AnimatedVisibility(
                visible = chrome.showBottomPanel,
                enter = fadeIn(tween(ChromeFadeMillis)),
                exit = fadeOut(tween(ChromeFadeMillis)),
                modifier = Modifier.align(Alignment.BottomCenter),
            ) {
                GalleryBottomPanel(
                    post = post,
                    mediaItems = mediaItems,
                    nonMediaParagraphs = nonMediaParagraphs,
                    currentPage = pagerState.currentPage,
                    thumbnailState = thumbnailState,
                    captionExpanded = captionExpanded,
                    onCaptionExpandedChange = { captionExpanded = it },
                    expandedMaxHeight = expandedPanelMaxHeight,
                    onThumbnailClick = { page ->
                        coroutineScope.launch { pagerState.animateScrollToPage(page) }
                    },
                    onDismissRequest = onDismissRequest,
                    onReplyToClick = onReplyToClick,
                    onShowReplies = onShowReplies,
                    modifier = Modifier.hazeEffect(hazeState, GlassStyle),
                )
            }
        }
    }
}

@Composable
private fun GalleryMediaPager(
    mediaItems: List<Paragraph>,
    pagerState: PagerState,
    contentScale: ContentScale,
    onMediaTap: () -> Unit,
    modifier: Modifier = Modifier,
) {
    HorizontalPager(
        state = pagerState,
        modifier = modifier,
    ) { page ->
        when (val item = mediaItems[page]) {
            is Paragraph.ImageInfo -> GalleryImage(
                item = item,
                contentDescription = "媒體 ${page + 1}，共 ${mediaItems.size} 個",
                isSettledPage = pagerState.settledPage == page,
                contentScale = contentScale,
                onTap = onMediaTap,
            )

            is Paragraph.VideoInfo -> item.youTubeVideoId?.let { videoId ->
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    YouTubeEmbed(videoId = videoId, modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f))
                }
            } ?: VideoPlayer(
                url = item.url,
                modifier = Modifier.fillMaxSize(),
            )

            else -> Unit
        }
    }
}

@Composable
private fun GalleryImage(
    item: Paragraph.ImageInfo,
    contentDescription: String,
    isSettledPage: Boolean,
    contentScale: ContentScale,
    onTap: () -> Unit,
) {
    val context = LocalContext.current
    val model = mediaUrlOrNull(item.raw)
    val request = remember(model) {
        model?.let { ImageRequest.Builder(context).data(it).animated(it).build() }
    }
    val zoomableState = rememberZoomableState(zoomSpec = ZoomSpec(maxZoomFactor = MaxZoomFactor))
    val imageState = rememberZoomableImageState(zoomableState)

    // A page swiped away keeps its saved zoom; coming back should show the whole image again.
    LaunchedEffect(isSettledPage) {
        if (!isSettledPage) zoomableState.resetZoom(animationSpec = snap())
    }

    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        ZoomableAsyncImage(
            model = request,
            contentDescription = contentDescription,
            modifier = Modifier.fillMaxSize(),
            state = imageState,
            contentScale = contentScale,
            onClick = { onTap() },
            onDoubleClick = ZoomInOrReset,
        )
        if (request != null && !imageState.isImageDisplayed) {
            CircularProgressIndicator(
                modifier = Modifier.size(32.dp),
                color = Color.White.copy(alpha = 0.7f),
                strokeWidth = 2.dp,
            )
        }
    }
}

@Composable
private fun GalleryTopBar(
    currentPage: Int,
    pageCount: Int,
    isSaved: Boolean,
    isSaving: Boolean,
    onToggleSave: (() -> Unit)?,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = 4.dp, vertical = 4.dp),
    ) {
        IconButton(onClick = onDismissRequest, modifier = Modifier.align(Alignment.CenterStart)) {
            Icon(Icons.Default.Close, contentDescription = "關閉媒體檢視器", tint = Color.White)
        }

        if (pageCount > 1) {
            Text(
                text = "${currentPage + 1} / $pageCount",
                style = MaterialTheme.typography.titleSmall,
                color = Color.White,
                modifier = Modifier.align(Alignment.Center),
            )
        }

        onToggleSave?.let { toggleSave ->
            IconButton(
                onClick = toggleSave,
                enabled = !isSaving,
                modifier = Modifier.align(Alignment.CenterEnd),
            ) {
                if (isSaving) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(22.dp),
                        color = Color.White,
                        strokeWidth = 2.dp,
                    )
                } else {
                    Icon(
                        imageVector = if (isSaved) Icons.Filled.Bookmark else Icons.Outlined.BookmarkBorder,
                        contentDescription = if (isSaved) "取消收藏討論串" else "收藏討論串",
                        tint = Color.White,
                    )
                }
            }
        }
    }
}

@Composable
private fun GalleryBottomPanel(
    post: Post,
    mediaItems: List<Paragraph>,
    nonMediaParagraphs: List<Paragraph>,
    currentPage: Int,
    thumbnailState: LazyListState,
    captionExpanded: Boolean,
    onCaptionExpandedChange: (Boolean) -> Unit,
    expandedMaxHeight: androidx.compose.ui.unit.Dp,
    onThumbnailClick: (Int) -> Unit,
    onDismissRequest: () -> Unit,
    onReplyToClick: ((String) -> Unit)?,
    onShowReplies: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val caption = remember(nonMediaParagraphs) { galleryCaption(nonMediaParagraphs) }

    Box(
        modifier = modifier.fillMaxWidth(),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 640.dp)
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(top = 12.dp, bottom = 8.dp)
                .animateContentSize(),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (mediaItems.size > 1) {
                GalleryThumbnailRail(
                    mediaItems = mediaItems,
                    currentPage = currentPage,
                    thumbnailState = thumbnailState,
                    onThumbnailClick = onThumbnailClick,
                )
            }
            PostHeader(post = post, modifier = Modifier.padding(horizontal = 20.dp))
            if (caption.isNotEmpty()) {
                if (captionExpanded) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = expandedMaxHeight)
                            .testTag(GalleryExpandedContentTag)
                            .clickable { onCaptionExpandedChange(false) }
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 20.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        nonMediaParagraphs.forEach { paragraph ->
                            when (paragraph) {
                                is Paragraph.Text -> paragraph.View()
                                is Paragraph.RichText -> paragraph.View()
                                is Paragraph.Quote -> paragraph.Small()
                                is Paragraph.ReplyTo -> paragraph.Small(onReplyToClick)
                                is Paragraph.Link -> paragraph.View()
                                is Paragraph.ImageInfo, is Paragraph.VideoInfo -> Unit
                            }
                        }
                    }
                } else {
                    Text(
                        text = caption,
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White,
                        maxLines = CollapsedCaptionLines,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag(GalleryCaptionTag)
                            .clickable { onCaptionExpandedChange(true) }
                            .padding(horizontal = 20.dp),
                    )
                }
            }
            GalleryPanelActions(
                onDismissRequest = onDismissRequest,
                onShowReplies = onShowReplies,
                modifier = Modifier.padding(horizontal = 20.dp),
            )
        }
    }
}

@Composable
private fun GalleryPanelActions(
    onDismissRequest: () -> Unit,
    onShowReplies: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        FilledTonalButton(
            onClick = onDismissRequest,
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        ) {
            Icon(Icons.Outlined.Description, contentDescription = null)
            Spacer(modifier = Modifier.width(8.dp))
            Text("回到原文")
        }
        onShowReplies?.let { showReplies ->
            TextButton(
                onClick = {
                    onDismissRequest()
                    showReplies()
                },
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            ) {
                Icon(Icons.Outlined.ChatBubbleOutline, contentDescription = null)
                Spacer(modifier = Modifier.width(8.dp))
                Text("回覆")
            }
        }
    }
}

@Composable
private fun GalleryThumbnailRail(
    mediaItems: List<Paragraph>,
    currentPage: Int,
    thumbnailState: LazyListState,
    onThumbnailClick: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyRow(
        state = thumbnailState,
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 20.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        itemsIndexed(items = mediaItems, key = { index, _ -> index }) { index, item ->
            val isSelected = index == currentPage
            Surface(
                onClick = { onThumbnailClick(index) },
                modifier = Modifier
                    .size(width = 72.dp, height = 54.dp)
                    .semantics {
                        selected = isSelected
                        contentDescription = "媒體縮圖 ${index + 1}，共 ${mediaItems.size} 個"
                    },
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHighest,
                border = BorderStroke(
                    width = if (isSelected) 2.dp else 1.dp,
                    color = if (isSelected) MaterialTheme.colorScheme.primary
                    else Color.White.copy(alpha = 0.24f),
                ),
            ) {
                when (item) {
                    is Paragraph.ImageInfo -> AsyncImage(
                        model = mediaUrlOrNull(item.thumb ?: item.raw),
                        contentDescription = null,
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop,
                    )

                    is Paragraph.VideoInfo -> Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center,
                    ) {
                        item.youTubeVideoId?.let { videoId ->
                            AsyncImage(
                                model = youTubeThumbnailUrl(videoId),
                                contentDescription = null,
                                modifier = Modifier.fillMaxSize(),
                                contentScale = ContentScale.Crop,
                            )
                        }
                        Icon(
                            imageVector = Icons.Default.PlayArrow,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    }

                    else -> Unit
                }
            }
        }
    }
}

@Composable
private fun PostHeader(post: Post, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        post.sourceIconUrl?.let { iconUrl ->
            AsyncImage(
                model = mediaUrlOrNull(iconUrl),
                contentDescription = null,
                modifier = Modifier.size(36.dp).clip(CircleShape),
                contentScale = ContentScale.Crop,
            )
            Spacer(modifier = Modifier.width(10.dp))
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = post.author?.takeIf(String::isNotBlank) ?: "未知作者",
                style = MaterialTheme.typography.titleSmall,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = postMetadata(post),
                style = MaterialTheme.typography.bodySmall,
                color = Color.White.copy(alpha = 0.7f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

private fun postMetadata(post: Post): String {
    val time = post.createdAt?.let { DateUtils.getRelativeTimeSpanString(it).toString() }
    val id = "#${post.id.takeLast(10)}"
    return listOfNotNull(time, id).joinToString(" · ")
}
