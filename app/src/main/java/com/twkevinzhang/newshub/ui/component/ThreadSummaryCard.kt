package com.twkevinzhang.newshub.ui.component

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.twkevinzhang.extension_api.model.Paragraph
import com.twkevinzhang.extension_api.model.ThreadSummary
import com.twkevinzhang.extension_api.model.plainText
import com.twkevinzhang.newshub.data.TimelineDisplayMode
import com.twkevinzhang.newshub.data.TranslationDisplay
import com.twkevinzhang.newshub.ui.collection.CardTranslation
import com.twkevinzhang.newshub.ui.theme.Futaba
import com.twkevinzhang.newshub.ui.theme.sourceHue

/**
 * One timeline row: no card chrome, a source-coloured edge, rows separated by a hairline.
 * A read thread fades its edge and text so unread ones stand out while scanning.
 */
@Composable
fun ThreadSummaryCard(
    summary: ThreadSummary,
    alwaysUseRawImage: Boolean,
    sourceName: String? = null,
    boardName: String? = null,
    displayMode: TimelineDisplayMode = TimelineDisplayMode.MEDIA_FIRST,
    isRead: Boolean? = null,
    translation: CardTranslation? = null,
    onClick: () -> Unit,
) {
    val content = summary.cardContent(alwaysUseRawImage)
    val presentation = summary.cardPresentation(content).translated(translation)
    val faded = isRead == true
    val hasReplyCountColumn = displayMode == TimelineDisplayMode.COMPACT

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .semantics {
                isRead?.let { stateDescription = if (it) "已讀" else "未讀" }
            },
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Min),
        ) {
            Box(
                modifier = Modifier
                    .width(3.dp)
                    .fillMaxHeight()
                    .background(if (faded) Futaba.Edge else sourceHue(summary.sourceId)),
            )
            if (hasReplyCountColumn) ReplyCountColumn(summary.replyCount, faded)
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(
                        start = if (hasReplyCountColumn) 4.dp else 13.dp,
                        end = 16.dp,
                        top = 12.dp,
                        bottom = 12.dp,
                    ),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                ThreadMetadata(
                    summary = summary,
                    label = summary.boardLabel(sourceName, boardName),
                    faded = faded,
                )
                when (displayMode) {
                    TimelineDisplayMode.COMPACT -> CompactThreadContent(presentation, content, faded)
                    TimelineDisplayMode.MEDIA_FIRST -> MediaFirstThreadContent(presentation, content, faded)
                }
            }
        }
        HorizontalDivider(thickness = 1.dp, color = Futaba.Rule)
    }
}

@Composable
private fun ThreadMetadata(
    summary: ThreadSummary,
    label: String,
    faded: Boolean,
) {
    val metaStyle = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum")
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            modifier = Modifier.weight(1f, fill = false),
            style = metaStyle,
            color = Futaba.Ink,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        summary.createdAt?.let {
            Spacer(Modifier.width(8.dp))
            Text(
                text = android.text.format.DateUtils.getRelativeTimeSpanString(it).toString(),
                style = metaStyle,
                color = Futaba.Faded,
                maxLines = 1,
            )
        }
    }
}

/** PTT-style: a big heat-coloured number to the left so busy threads read at a glance. */
@Composable
private fun ReplyCountColumn(count: Int?, faded: Boolean) {
    Box(
        modifier = Modifier
            .width(44.dp)
            .fillMaxHeight(),
        contentAlignment = Alignment.Center,
    ) {
        count?.let {
            Text(
                text = replyCountLabel(it),
                style = MaterialTheme.typography.titleLarge.copy(fontFeatureSettings = "tnum"),
                fontWeight = FontWeight.Medium,
                color = if (faded) Futaba.Faded else replyHeatColor(it),
                textAlign = TextAlign.Center,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun CompactThreadContent(
    presentation: ThreadSummaryCardPresentation,
    content: ThreadSummaryCardContent,
    faded: Boolean,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            ThreadTitle(presentation, faded)
            ThreadPreview(presentation, faded, maxLines = 2)
        }
        content.imageUrl?.let { imageUrl ->
            AsyncImage(
                model = mediaUrlOrNull(imageUrl),
                contentDescription = "貼文附圖",
                modifier = Modifier
                    .size(72.dp)
                    .clip(MaterialTheme.shapes.small)
                    .background(Futaba.Panel),
                contentScale = ContentScale.Crop,
                alpha = if (faded) 0.55f else 1f,
            )
        }
    }
}

@Composable
private fun MediaFirstThreadContent(
    presentation: ThreadSummaryCardPresentation,
    content: ThreadSummaryCardContent,
    faded: Boolean,
) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        ThreadTitle(presentation, faded)
        ThreadPreview(presentation, faded, maxLines = 2)
    }
    content.imageUrl?.let { imageUrl ->
        AsyncImage(
            model = mediaUrlOrNull(imageUrl),
            contentDescription = "貼文附圖",
            modifier = Modifier
                .padding(top = 4.dp)
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .clip(MaterialTheme.shapes.small)
                .background(Futaba.Panel),
            contentScale = ContentScale.Crop,
            alpha = if (faded) 0.55f else 1f,
        )
    }
}

@Composable
private fun ThreadTitle(presentation: ThreadSummaryCardPresentation, faded: Boolean) {
    listOfNotNull(presentation.title, presentation.titleTranslation).filter(String::isNotBlank).forEach {
        Text(
            text = it,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = if (faded) FontWeight.Normal else FontWeight.SemiBold,
            color = if (faded) Futaba.Faded else Futaba.Paper,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun ThreadPreview(presentation: ThreadSummaryCardPresentation, faded: Boolean, maxLines: Int) {
    listOfNotNull(presentation.preview, presentation.previewTranslation).forEach {
        Text(
            text = it,
            style = MaterialTheme.typography.bodyMedium,
            color = if (faded) Futaba.Faded.copy(alpha = 0.8f) else Futaba.Ink,
            maxLines = maxLines,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

internal fun replyCountLabel(count: Int): String =
    if (count >= 1000) "${count / 1000}k" else count.toString()

internal fun replyHeatColor(count: Int): Color = when {
    count >= 100 -> Futaba.Subject
    count >= 10 -> Futaba.Heat
    count > 0 -> Futaba.Name
    else -> Futaba.Faded
}

internal data class ThreadSummaryCardContent(
    val previewContent: List<Paragraph>,
    val imageUrl: String?,
)

internal data class ThreadSummaryCardPresentation(
    val title: String?,
    val preview: String?,
    /** Bilingual mode only: shown under the original. */
    val titleTranslation: String? = null,
    val previewTranslation: String? = null,
)

internal fun ThreadSummaryCardPresentation.translated(translation: CardTranslation?) = when (translation?.display) {
    null -> this
    TranslationDisplay.REPLACE -> copy(
        title = translation.title ?: title,
        preview = translation.preview ?: preview,
    )
    TranslationDisplay.BILINGUAL -> copy(
        titleTranslation = translation.title,
        previewTranslation = translation.preview,
    )
}

internal fun ThreadSummary.cardContent(alwaysUseRawImage: Boolean): ThreadSummaryCardContent {
    val videoUrls = mutableSetOf<String>()
    val uniquePreviewContent = previewContent.filter { paragraph ->
        paragraph !is Paragraph.VideoInfo || videoUrls.add(paragraph.url)
    }
    val selectedImageUrl = if (alwaysUseRawImage) rawImage else thumbnail

    return ThreadSummaryCardContent(
        previewContent = uniquePreviewContent,
        imageUrl = selectedImageUrl?.takeUnless(videoUrls::contains),
    )
}

internal fun ThreadSummaryCardContent.compactPreviewText(): String? =
    previewContent.mapNotNull { paragraph ->
        val text = when (paragraph) {
            is Paragraph.Text -> paragraph.content
            is Paragraph.RichText -> paragraph.plainText()
            is Paragraph.Quote -> "> ${paragraph.content}"
            // Host link handles are opaque capabilities, not readable text.
            is Paragraph.Link -> paragraph.content.takeUnless { it.startsWith("newshub-link://") || it.startsWith("newshub-blocked://") }
            is Paragraph.ReplyTo -> ">> ${paragraph.targetId}${paragraph.preview?.let { " ($it)" } ?: ""}"
            else -> null
        }
        text?.trim()?.takeIf(String::isNotBlank)
    }.joinToString(separator = "\n").takeIf(String::isNotBlank)

internal fun ThreadSummary.cardPresentation(
    content: ThreadSummaryCardContent,
): ThreadSummaryCardPresentation {
    val previewLines = content.compactPreviewText()
        ?.lineSequence()
        ?.map { it.trim() }
        ?.filter(String::isNotBlank)
        ?.toList()
        .orEmpty()
    val trimmedTitle = title?.trim()?.takeIf(String::isNotBlank)
    val hasPlaceholderTitle = trimmedTitle.equals("無題", ignoreCase = true) ||
        trimmedTitle.equals("untitled", ignoreCase = true)
    if (!hasPlaceholderTitle && trimmedTitle != null) {
        return ThreadSummaryCardPresentation(
            title = trimmedTitle,
            preview = previewLines.joinToString("\n").takeIf(String::isNotBlank),
        )
    }
    if (previewLines.isNotEmpty()) {
        return ThreadSummaryCardPresentation(
            title = previewLines.first(),
            preview = previewLines.drop(1).joinToString("\n").takeIf(String::isNotBlank),
        )
    }
    return ThreadSummaryCardPresentation(title = trimmedTitle, preview = null)
}

internal fun ThreadSummary.sourceBoardLabel(sourceName: String?, boardName: String?): String =
    listOfNotNull(sourceName?.takeIf(String::isNotBlank), boardName?.takeIf(String::isNotBlank))
        .joinToString(" · ")
        .ifBlank { boardUrl }

/** The board carries the row; the source is already told apart by the row's edge colour. */
internal fun ThreadSummary.boardLabel(sourceName: String?, boardName: String?): String =
    boardName?.takeIf(String::isNotBlank) ?: sourceBoardLabel(sourceName, null)
