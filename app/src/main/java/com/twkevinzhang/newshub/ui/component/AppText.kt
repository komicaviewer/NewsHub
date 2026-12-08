package com.twkevinzhang.newshub.ui.component

import androidx.compose.ui.draw.clip
import com.twkevinzhang.newshub.ui.theme.Futaba
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.coerceAtMost
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import com.twkevinzhang.extension_api.model.Paragraph
import com.twkevinzhang.extension_api.model.RichTextColor
import com.twkevinzhang.extension_api.model.RichTextEmphasis
import com.twkevinzhang.extension_api.model.RichTextLayout
import com.twkevinzhang.newshub.ui.component.gallery.VideoPlayer
import com.twkevinzhang.newshub.ui.component.gallery.YouTubeEmbed
import com.twkevinzhang.newshub.ui.component.gallery.youTubeVideoId

@Composable
fun AppText(
    text: String,
    style: TextStyle,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    maxLines: Int = Int.MAX_VALUE,
    overflow: TextOverflow = TextOverflow.Clip,
    padding: Dp? = null,
    paddingHorizontal: Dp? = null,
    paddingVertical: Dp? = null,
    paddingStart: Dp? = null,
    paddingTop: Dp? = null,
    paddingEnd: Dp? = null,
    paddingBottom: Dp? = null,
) {
    val paddingModifier = Modifier.padding(
        start = paddingStart ?: paddingHorizontal ?: padding ?: 0.dp,
        top = paddingTop ?: paddingVertical ?: padding ?: 0.dp,
        end = paddingEnd ?: paddingHorizontal ?: padding ?: 0.dp,
        bottom = paddingBottom ?: paddingVertical ?: padding ?: 0.dp
    )

    Text(
        text = text,
        style = style,
        modifier = modifier.then(paddingModifier),
        color = color,
        maxLines = maxLines,
        overflow = overflow,
    )
}

@Composable
fun BodySmallText(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    maxLines: Int = Int.MAX_VALUE,
    overflow: TextOverflow = TextOverflow.Clip,
    padding: Dp? = null,
    paddingHorizontal: Dp? = null,
    paddingVertical: Dp? = null,
    paddingStart: Dp? = null,
    paddingTop: Dp? = null,
    paddingEnd: Dp? = null,
    paddingBottom: Dp? = null,
) {
    AppText(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        modifier = modifier,
        color = color,
        maxLines = maxLines,
        overflow = overflow,
        padding = padding,
        paddingHorizontal = paddingHorizontal,
        paddingVertical = paddingVertical,
        paddingStart = paddingStart,
        paddingTop = paddingTop,
        paddingEnd = paddingEnd,
        paddingBottom = paddingBottom,
    )
}

@Composable
fun BodyMediumText(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    maxLines: Int = Int.MAX_VALUE,
    overflow: TextOverflow = TextOverflow.Clip,
    padding: Dp? = null,
    paddingHorizontal: Dp? = null,
    paddingVertical: Dp? = null,
    paddingStart: Dp? = null,
    paddingTop: Dp? = null,
    paddingEnd: Dp? = null,
    paddingBottom: Dp? = null,
) {
    AppText(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        modifier = modifier,
        color = color,
        maxLines = maxLines,
        overflow = overflow,
        padding = padding,
        paddingHorizontal = paddingHorizontal,
        paddingVertical = paddingVertical,
        paddingStart = paddingStart,
        paddingTop = paddingTop,
        paddingEnd = paddingEnd,
        paddingBottom = paddingBottom,
    )
}

@Composable
fun BodyLargeText(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    maxLines: Int = Int.MAX_VALUE,
    overflow: TextOverflow = TextOverflow.Clip,
    padding: Dp? = null,
    paddingHorizontal: Dp? = null,
    paddingVertical: Dp? = null,
    paddingStart: Dp? = null,
    paddingTop: Dp? = null,
    paddingEnd: Dp? = null,
    paddingBottom: Dp? = null,
) {
    AppText(
        text = text,
        style = MaterialTheme.typography.bodyLarge,
        modifier = modifier,
        color = color,
        maxLines = maxLines,
        overflow = overflow,
        padding = padding,
        paddingHorizontal = paddingHorizontal,
        paddingVertical = paddingVertical,
        paddingStart = paddingStart,
        paddingTop = paddingTop,
        paddingEnd = paddingEnd,
        paddingBottom = paddingBottom,
    )
}

@Composable
fun TitleSmallText(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    maxLines: Int = Int.MAX_VALUE,
    overflow: TextOverflow = TextOverflow.Clip,
    padding: Dp? = null,
    paddingHorizontal: Dp? = null,
    paddingVertical: Dp? = null,
    paddingStart: Dp? = null,
    paddingTop: Dp? = null,
    paddingEnd: Dp? = null,
    paddingBottom: Dp? = null,
) {
    AppText(
        text = text,
        style = MaterialTheme.typography.titleSmall,
        modifier = modifier,
        color = color,
        maxLines = maxLines,
        overflow = overflow,
        padding = padding,
        paddingHorizontal = paddingHorizontal,
        paddingVertical = paddingVertical,
        paddingStart = paddingStart,
        paddingTop = paddingTop,
        paddingEnd = paddingEnd,
        paddingBottom = paddingBottom,
    )
}

@Composable
fun TitleMediumText(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    maxLines: Int = Int.MAX_VALUE,
    overflow: TextOverflow = TextOverflow.Clip,
    padding: Dp? = null,
    paddingHorizontal: Dp? = null,
    paddingVertical: Dp? = null,
    paddingStart: Dp? = null,
    paddingTop: Dp? = null,
    paddingEnd: Dp? = null,
    paddingBottom: Dp? = null,
) {
    AppText(
        text = text,
        style = MaterialTheme.typography.titleMedium,
        modifier = modifier,
        color = color,
        maxLines = maxLines,
        overflow = overflow,
        padding = padding,
        paddingHorizontal = paddingHorizontal,
        paddingVertical = paddingVertical,
        paddingStart = paddingStart,
        paddingTop = paddingTop,
        paddingEnd = paddingEnd,
        paddingBottom = paddingBottom,
    )
}

@Composable
fun TitleLargeText(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    maxLines: Int = Int.MAX_VALUE,
    overflow: TextOverflow = TextOverflow.Clip,
    padding: Dp? = null,
    paddingHorizontal: Dp? = null,
    paddingVertical: Dp? = null,
    paddingStart: Dp? = null,
    paddingTop: Dp? = null,
    paddingEnd: Dp? = null,
    paddingBottom: Dp? = null,
) {
    AppText(
        text = text,
        style = MaterialTheme.typography.titleLarge,
        modifier = modifier,
        color = color,
        maxLines = maxLines,
        overflow = overflow,
        padding = padding,
        paddingHorizontal = paddingHorizontal,
        paddingVertical = paddingVertical,
        paddingStart = paddingStart,
        paddingTop = paddingTop,
        paddingEnd = paddingEnd,
        paddingBottom = paddingBottom,
    )
}

@Composable
fun LabelSmallText(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    maxLines: Int = Int.MAX_VALUE,
    overflow: TextOverflow = TextOverflow.Clip,
    padding: Dp? = null,
    paddingHorizontal: Dp? = null,
    paddingVertical: Dp? = null,
    paddingStart: Dp? = null,
    paddingTop: Dp? = null,
    paddingEnd: Dp? = null,
    paddingBottom: Dp? = null,
) {
    AppText(
        text = text,
        style = MaterialTheme.typography.labelSmall,
        modifier = modifier,
        color = color,
        maxLines = maxLines,
        overflow = overflow,
        padding = padding,
        paddingHorizontal = paddingHorizontal,
        paddingVertical = paddingVertical,
        paddingStart = paddingStart,
        paddingTop = paddingTop,
        paddingEnd = paddingEnd,
        paddingBottom = paddingBottom,
    )
}

@Composable
fun LabelMediumText(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    maxLines: Int = Int.MAX_VALUE,
    overflow: TextOverflow = TextOverflow.Clip,
    padding: Dp? = null,
    paddingHorizontal: Dp? = null,
    paddingVertical: Dp? = null,
    paddingStart: Dp? = null,
    paddingTop: Dp? = null,
    paddingEnd: Dp? = null,
    paddingBottom: Dp? = null,
) {
    AppText(
        text = text,
        style = MaterialTheme.typography.labelMedium,
        modifier = modifier,
        color = color,
        maxLines = maxLines,
        overflow = overflow,
        padding = padding,
        paddingHorizontal = paddingHorizontal,
        paddingVertical = paddingVertical,
        paddingStart = paddingStart,
        paddingTop = paddingTop,
        paddingEnd = paddingEnd,
        paddingBottom = paddingBottom,
    )
}

@Composable
fun LabelLargeText(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    maxLines: Int = Int.MAX_VALUE,
    overflow: TextOverflow = TextOverflow.Clip,
    padding: Dp? = null,
    paddingHorizontal: Dp? = null,
    paddingVertical: Dp? = null,
    paddingStart: Dp? = null,
    paddingTop: Dp? = null,
    paddingEnd: Dp? = null,
    paddingBottom: Dp? = null,
) {
    AppText(
        text = text,
        style = MaterialTheme.typography.labelLarge,
        modifier = modifier,
        color = color,
        maxLines = maxLines,
        overflow = overflow,
        padding = padding,
        paddingHorizontal = paddingHorizontal,
        paddingVertical = paddingVertical,
        paddingStart = paddingStart,
        paddingTop = paddingTop,
        paddingEnd = paddingEnd,
        paddingBottom = paddingBottom,
    )
}

@Composable
fun HeadlineSmallText(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    maxLines: Int = Int.MAX_VALUE,
    overflow: TextOverflow = TextOverflow.Clip,
    padding: Dp? = null,
    paddingHorizontal: Dp? = null,
    paddingVertical: Dp? = null,
    paddingStart: Dp? = null,
    paddingTop: Dp? = null,
    paddingEnd: Dp? = null,
    paddingBottom: Dp? = null,
) {
    AppText(
        text = text,
        style = MaterialTheme.typography.headlineSmall,
        modifier = modifier,
        color = color,
        maxLines = maxLines,
        overflow = overflow,
        padding = padding,
        paddingHorizontal = paddingHorizontal,
        paddingVertical = paddingVertical,
        paddingStart = paddingStart,
        paddingTop = paddingTop,
        paddingEnd = paddingEnd,
        paddingBottom = paddingBottom,
    )
}


@Composable
fun Paragraph.Text.View() {
    BodyMediumText(text = content)
}

@Composable
fun Paragraph.Text.Small() {
    BodySmallText(text = content)
}

@Composable
fun Paragraph.RichText.View() {
    RichTextParagraph(
        runs = runs,
        layout = layout,
        style = MaterialTheme.typography.bodyMedium,
    )
}

@Composable
fun Paragraph.RichText.Small() {
    RichTextParagraph(
        runs = runs,
        layout = layout,
        style = MaterialTheme.typography.bodySmall,
    )
}

/**
 * Renders extension supplied semantic rich text without changing the surrounding post layout.
 * [RichTextLayout.PREFORMATTED_WRAP] preserves the source's whitespace/newlines in a monospaced
 * face, while Compose's soft wrapping keeps it readable on a phone screen.
 */
@Composable
private fun RichTextParagraph(
    runs: List<com.twkevinzhang.extension_api.model.RichTextRun>,
    layout: RichTextLayout,
    style: TextStyle,
) {
    val isDark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val uriHandler = LocalUriHandler.current
    // Releasing a long press (text selection) on a link also fires its listener; ignore those.
    val longPressTimeout = LocalViewConfiguration.current.longPressTimeoutMillis
    var heldMillis by remember { mutableLongStateOf(0L) }
    val text = buildAnnotatedString {
        runs.forEach { run ->
            val start = length
            append(run.text)
            val end = length
            if (start != end) {
                addStyle(
                    style = SpanStyle(
                        color = run.color.resolveForTheme(isDark, run.emphasis),
                        fontWeight = if (run.emphasis == RichTextEmphasis.BRIGHT) {
                            FontWeight.SemiBold
                        } else {
                            FontWeight.Normal
                        },
                    ),
                    start = start,
                    end = end,
                )
                run.linkUrl?.takeIf(String::isNotBlank)?.let { url ->
                    addLink(
                        LinkAnnotation.Clickable(tag = url) {
                            if (heldMillis < longPressTimeout) openExternalLink(url, uriHandler::openUri)
                        },
                        start = start,
                        end = end,
                    )
                }
            }
        }
    }
    Text(
        text = text,
        style = if (layout == RichTextLayout.PREFORMATTED_WRAP) {
            style.copy(fontFamily = FontFamily.Monospace)
        } else {
            style
        },
        softWrap = true,
        modifier = Modifier.pointerInput(Unit) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                heldMillis = 0L
                do {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    heldMillis = event.changes.first().uptimeMillis - down.uptimeMillis
                } while (event.changes.any { it.pressed })
            }
        },
    )
}

private fun RichTextColor.resolveForTheme(
    isDark: Boolean,
    emphasis: RichTextEmphasis,
): Color {
    val normal = if (isDark) {
        when (this) {
            RichTextColor.DEFAULT, RichTextColor.WHITE -> Color(0xFFF1EFF4)
            RichTextColor.BLACK -> Color(0xFFC9C5D0)
            RichTextColor.RED -> Color(0xFFFFB4AB)
            RichTextColor.GREEN -> Color(0xFFA8DDA0)
            RichTextColor.YELLOW -> Color(0xFFFFDA6A)
            RichTextColor.BLUE -> Color(0xFFB6CBFF)
            RichTextColor.MAGENTA -> Color(0xFFFFB1E5)
            RichTextColor.CYAN -> Color(0xFF8BE7ED)
        }
    } else {
        when (this) {
            RichTextColor.DEFAULT, RichTextColor.BLACK -> Color(0xFF1D1B20)
            RichTextColor.WHITE -> Color(0xFF57525E)
            RichTextColor.RED -> Color(0xFFB3261E)
            RichTextColor.GREEN -> Color(0xFF24752A)
            RichTextColor.YELLOW -> Color(0xFF7A5900)
            RichTextColor.BLUE -> Color(0xFF2356A8)
            RichTextColor.MAGENTA -> Color(0xFF8D245C)
            RichTextColor.CYAN -> Color(0xFF006970)
        }
    }
    return if (emphasis == RichTextEmphasis.BRIGHT) {
        normal.copy(alpha = 1f)
    } else {
        normal.copy(alpha = if (isDark) 0.88f else 0.92f)
    }
}

@Composable
fun Paragraph.Quote.Small() {
    BodyMediumText(
        text = "> $content",
        color = Futaba.Greentext,
    )
}

@Composable
fun Paragraph.ReplyTo.View(onReplyToClick: ((String) -> Unit)? = null) {
    ReplyReference(
        targetId = targetId,
        preview = preview,
        compact = false,
        onClick = onReplyToClick?.let { callback -> { callback(targetId) } },
    )
}

@Composable
fun Paragraph.ReplyTo.Small(onReplyToClick: ((String) -> Unit)? = null) {
    ReplyReference(
        targetId = targetId,
        preview = preview,
        compact = true,
        onClick = onReplyToClick?.let { callback -> { callback(targetId) } },
    )
}

@Composable
private fun ReplyReference(
    targetId: String,
    preview: String?,
    compact: Boolean,
    onClick: (() -> Unit)?,
) {
    val clickModifier = if (onClick == null) {
        Modifier
    } else {
        Modifier.appClickable(
            onClickLabel = "跳到被引用貼文",
            onClick = onClick,
        )
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 40.dp)
            .then(clickModifier),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(4.dp))
                .background(Futaba.Rule)
                .padding(horizontal = 8.dp, vertical = if (compact) 3.dp else 5.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = ">>${targetId.takeLast(10)}",
                style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                color = Futaba.Subject,
                maxLines = 1,
            )
            preview?.takeIf(String::isNotBlank)?.let { previewText ->
                Text(
                    text = previewText,
                    style = MaterialTheme.typography.labelMedium,
                    color = Futaba.Ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
fun Paragraph.Link.View() {
    ExternalLinkButton(content) { Text(it) }
}

@Composable
fun Paragraph.Link.Small() {
    ExternalLinkButton(content) { BodySmallText(it) }
}

@Composable
fun Paragraph.ImageInfo.View(
    alwaysUseRawImage: Boolean,
    onClick: (() -> Unit)? = null,
    maxHeight: Dp? = null,
) {
    val url = selectImageUrl(raw, thumb, alwaysUseRawImage)
    val model = mediaUrlOrNull(url)
    var aspectRatio by remember(url) { mutableStateOf(ImageAspectRatioCache.get(url)) }
    var naturalWidthPx by remember(url) { mutableStateOf(ImageAspectRatioCache.widthPx(url)) }
    val maxImageHeight = LocalConfiguration.current.screenHeightDp.dp
    val context = LocalContext.current
    val density = LocalDensity.current
    BoxWithConstraints(
        modifier = Modifier.fillMaxWidth(),
        contentAlignment = Alignment.CenterStart,
    ) {
        val frameModifier = if (maxHeight == null) {
            // Never stretch an image past its natural size; small images stay left-aligned.
            val naturalWidth = naturalWidthPx?.let { with(density) { it.toDp() } }
            val width = naturalWidth?.coerceAtMost(maxWidth) ?: maxWidth
            val height = (width / (aspectRatio ?: PLACEHOLDER_ASPECT_RATIO)).coerceAtMost(maxImageHeight)
            Modifier
                .size(width = width, height = height)
                .background(MaterialTheme.colorScheme.surfaceContainerHighest)
        } else {
            // Comment images (stickers) sit inline at a bounded size instead of spanning the column.
            val ratio = aspectRatio ?: 1f
            val height = (maxWidth / ratio).coerceAtMost(maxHeight)
            Modifier.size(width = height * ratio, height = height)
        }
        if (model == null) {
            Box(modifier = frameModifier, contentAlignment = Alignment.Center) {
                Text(
                    text = "遠端圖片已封鎖",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            val widthPx = with(LocalDensity.current) { maxWidth.roundToPx() }
            val request = remember(model, widthPx, url) { inlineImageRequest(context, model, widthPx, url) }
            AsyncImage(
                model = request,
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = if (onClick == null) frameModifier else frameModifier.appClickable(onClick = onClick),
                onSuccess = {
                    aspectRatio = ImageAspectRatioCache.get(url)
                    naturalWidthPx = ImageAspectRatioCache.widthPx(url)
                },
            )
        }
    }
}

private const val PLACEHOLDER_ASPECT_RATIO = 16f / 9f


@Composable
fun Paragraph.VideoInfo.View(onClick: (() -> Unit)? = null) {
    youTubeVideoId?.let { videoId ->
        YouTubeEmbed(videoId, Modifier.fillMaxWidth().aspectRatio(16f / 9f))
        return
    }
    VideoPlayer(
        url = url,
        modifier = Modifier.fillMaxWidth().height(220.dp),
    )
}

/**
 * Opens an http(s) link in the user's browser. Other schemes (intent:, javascript:, file: ...)
 * are rejected so an extension cannot launch apps or run code through a link.
 */
internal fun openExternalLink(
    url: String,
    openUri: (String) -> Unit,
): Boolean {
    val httpUrl = url.toHttpUrlOrNull() ?: return false
    return runCatching {
        openUri(httpUrl.toString())
        true
    }.getOrDefault(false)
}
