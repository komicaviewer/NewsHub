package com.twkevinzhang.newshub.ui.thread

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Translate
import androidx.compose.material3.Icon
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.twkevinzhang.extension_api.model.Paragraph
import com.twkevinzhang.newshub.ai.textBlocks
import com.twkevinzhang.newshub.data.TranslationDisplay
import com.twkevinzhang.newshub.ui.component.BodyMediumText
import com.twkevinzhang.newshub.ui.component.BodySmallText
import com.twkevinzhang.newshub.ui.component.TranslationErrorButton
import com.twkevinzhang.newshub.ui.theme.Futaba
import kotlinx.coroutines.flow.distinctUntilChanged

/** Original block text to its translation, and how translations are shown. */
data class PostTranslation(val byText: Map<String, String>, val display: TranslationDisplay)

/** Provided only by the regular thread view: novel mode and screenshots keep the originals. */
val LocalPostTranslation = compositionLocalOf<PostTranslation?> { null }

/** How [ParagraphsContent] lays out one post: original paragraphs and translated blocks in order. */
internal sealed interface ParagraphSlot {
    /** [tappable]: tapping switches the post between its translation and its original. */
    data class Original(val index: Int, val tappable: Boolean) : ParagraphSlot
    data class Translated(val text: String, val isQuote: Boolean, val tappable: Boolean) : ParagraphSlot
}

internal fun paragraphSlots(
    paragraphs: List<Paragraph>,
    translation: PostTranslation?,
    showOriginal: Boolean,
): List<ParagraphSlot> {
    val translated = translation?.let { t ->
        paragraphs.textBlocks().mapNotNull { block -> t.byText[block.text]?.let { block to it } }
    }.orEmpty().associateBy { (block, _) -> block.range.first }
    val bilingual = translation?.display == TranslationDisplay.BILINGUAL
    return buildList {
        var index = 0
        while (index < paragraphs.size) {
            val hit = translated[index]
            if (hit == null) {
                add(ParagraphSlot.Original(index++, tappable = false))
                continue
            }
            val (block, text) = hit
            when {
                bilingual -> {
                    block.range.forEach { add(ParagraphSlot.Original(it, tappable = false)) }
                    add(ParagraphSlot.Translated(text, block.isQuote, tappable = false))
                }
                showOriginal -> block.range.forEach { add(ParagraphSlot.Original(it, tappable = true)) }
                else -> add(ParagraphSlot.Translated(text, block.isQuote, tappable = true))
            }
            index = block.range.last + 1
        }
    }
}

/** Contents of the visible rows and the [ahead] rows after them, in list order. */
internal fun translationWindow(
    entries: List<ThreadListEntry>,
    visibleKeys: Set<Any>,
    ahead: Int = 10,
): List<List<Paragraph>> {
    val visible = entries.indices.filter { entries[it].key in visibleKeys }
    if (visible.isEmpty()) return emptyList()
    return entries.subList(visible.first(), (visible.last() + ahead + 1).coerceAtMost(entries.size))
        .mapNotNull { entry ->
            when (entry) {
                is ThreadListEntry.PostEntry -> entry.post.post.content
                is ThreadListEntry.CommentEntry -> (entry.row as? CommentRow.Item)?.comment?.content
            }
        }
}

/** The subject the original post shows, or null when the source left it empty. */
internal fun String?.displayedThreadTitle(): String? = this?.trim()?.takeUnless { it.isBlank() || it == "無題" }

/** Reports the rows in view, plus some ahead, while translation is on. */
@Composable
internal fun ReportVisibleForTranslation(
    listState: LazyListState,
    entries: List<ThreadListEntry>,
    title: String?,
    active: Boolean,
    onVisible: (title: String?, contents: List<List<Paragraph>>) -> Unit,
) {
    val report by rememberUpdatedState(onVisible)
    LaunchedEffect(listState, entries, title, active) {
        if (!active) return@LaunchedEffect
        snapshotFlow { listState.layoutInfo.visibleItemsInfo.mapTo(HashSet<Any>()) { it.key } }
            .distinctUntilChanged()
            .collect { keys ->
                val originalPostVisible = entries.firstOrNull()?.let { it.key in keys } == true
                report(title.takeIf { originalPostVisible }, translationWindow(entries, keys))
            }
    }
}

/** Top-bar translation switch; it becomes the error menu after a failure. Absent without AI. */
@Composable
internal fun ThreadTranslationAction(viewModel: ThreadAiViewModel, onOpenAiSettings: () -> Unit) {
    val enabled by viewModel.aiEnabled.collectAsStateWithLifecycle()
    val on by viewModel.translateOn.collectAsStateWithLifecycle()
    val error by viewModel.error.collectAsStateWithLifecycle()
    if (!enabled) return
    error?.let {
        TranslationErrorButton(
            error = it,
            onRetry = viewModel::retry,
            onOpenAiSettings = onOpenAiSettings,
            onTurnOff = viewModel::toggle,
        )
        return
    }
    IconToggleButton(checked = on, onCheckedChange = { viewModel.toggle() }) {
        Icon(imageVector = Icons.Outlined.Translate, contentDescription = "翻譯")
    }
}

/** A tap that leaves long presses (text selection), drags and child taps (links) alone. */
internal fun Modifier.onPlainTap(onTap: () -> Unit): Modifier = pointerInput(onTap) {
    val longPressMillis = viewConfiguration.longPressTimeoutMillis
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        val up = waitForUpOrCancellation() ?: return@awaitEachGesture
        if (up.uptimeMillis - down.uptimeMillis < longPressMillis) onTap()
    }
}

@Composable
internal fun TranslatedBlock(slot: ParagraphSlot.Translated, small: Boolean, modifier: Modifier = Modifier) {
    val text = if (slot.isQuote) slot.text.lines().joinToString("\n") { "> $it" } else slot.text
    val color = if (slot.isQuote) Futaba.Greentext else Color.Unspecified
    val content: @Composable (Modifier) -> Unit = { textModifier ->
        when {
            slot.isQuote || !small -> BodyMediumText(text = text, modifier = textModifier, color = color)
            else -> BodySmallText(text = text, modifier = textModifier, color = color)
        }
    }
    if (slot.tappable) {
        content(modifier)
    } else {
        // Bilingual: a rule sets the translation apart without dimming it.
        Row(modifier = modifier.height(IntrinsicSize.Min)) {
            Box(
                Modifier.width(2.dp).fillMaxHeight().background(Futaba.Edge),
            )
            content(Modifier.padding(start = 8.dp))
        }
    }
}

/** The original post's subject, translated like the post body. */
@Composable
internal fun ThreadTitle(title: String) {
    val translation = LocalPostTranslation.current
    val translated = translation?.byText?.get(title)
    var showOriginal by remember(title) { mutableStateOf(false) }
    val style = MaterialTheme.typography.titleLarge
    val toggle = remember(title) { { showOriginal = !showOriginal } }
    when {
        translated == null -> Text(text = title, style = style, fontWeight = FontWeight.SemiBold, color = Futaba.Subject)
        translation.display == TranslationDisplay.BILINGUAL -> Column {
            Text(text = title, style = style, fontWeight = FontWeight.SemiBold, color = Futaba.Subject)
            Text(text = translated, style = MaterialTheme.typography.titleMedium, color = Futaba.Subject)
        }
        else -> Text(
            text = if (showOriginal) title else translated,
            modifier = Modifier.onPlainTap(toggle),
            style = style,
            fontWeight = FontWeight.SemiBold,
            color = Futaba.Subject,
        )
    }
}
