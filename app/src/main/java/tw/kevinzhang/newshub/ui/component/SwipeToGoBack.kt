package tw.kevinzhang.newshub.ui.component

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.foundation.layout.offset
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.unit.IntOffset
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * Window areas where a drag belongs to embedded content (e.g. a WebView video's seek bar) and
 * must not start a swipe back. Compose sees the drag before the embedded view does, so the
 * content cannot claim it itself.
 */
class SwipeBackExclusions {
    internal val areas = mutableMapOf<Any, Rect>()

    internal fun contains(windowPosition: androidx.compose.ui.geometry.Offset): Boolean =
        areas.values.any { it.contains(windowPosition) }
}

val LocalSwipeBackExclusions = staticCompositionLocalOf<SwipeBackExclusions?> { null }

/** Drags that start inside this element do not trigger the enclosing [swipeToGoBack]. */
fun Modifier.excludeFromSwipeBack(): Modifier = composed {
    val exclusions = LocalSwipeBackExclusions.current ?: return@composed this
    val key = remember { Any() }
    DisposableEffect(exclusions, key) { onDispose { exclusions.areas.remove(key) } }
    onGloballyPositioned { exclusions.areas[key] = it.boundsInWindow() }
}

/**
 * [staysOnScreen] is for a back action that changes the screen instead of leaving it, so the
 * content slides back into place afterwards. Drags starting in a [excludeFromSwipeBack] area are
 * ignored.
 */
fun Modifier.swipeToGoBack(onGoBack: () -> Unit, staysOnScreen: Boolean = false): Modifier = composed {
    val coroutineScope = rememberCoroutineScope()
    val offsetX = remember { Animatable(0f) }
    val currentOnGoBack by rememberUpdatedState(onGoBack)
    val currentStaysOnScreen by rememberUpdatedState(staysOnScreen)
    val exclusions = LocalSwipeBackExclusions.current
    val layout = remember { arrayOfNulls<LayoutCoordinates>(1) }

    this
        .offset { IntOffset(offsetX.value.roundToInt(), 0) }
        .onGloballyPositioned { layout[0] = it }
        .pointerInput(Unit) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                val windowPosition = layout[0]?.takeIf { it.isAttached }?.localToWindow(down.position)
                if (windowPosition != null && exclusions?.contains(windowPosition) == true) {
                    return@awaitEachGesture
                }
                val start = awaitHorizontalTouchSlopOrCancellation(down.id) { change, overSlop ->
                    change.consume()
                    coroutineScope.launch { offsetX.snapTo((offsetX.value + overSlop).coerceAtLeast(0f)) }
                } ?: return@awaitEachGesture
                val completed = horizontalDrag(start.id) { change ->
                    val dragAmount = change.positionChange().x
                    change.consume()
                    coroutineScope.launch {
                        offsetX.snapTo((offsetX.value + dragAmount).coerceAtLeast(0f))
                    }
                }
                coroutineScope.launch {
                    if (completed && offsetX.value > size.width * 0.2f) {
                        offsetX.animateTo(
                            targetValue = size.width.toFloat(),
                            animationSpec = tween(durationMillis = 200),
                        )
                        val returning = currentStaysOnScreen
                        currentOnGoBack()
                        if (returning) offsetX.snapTo(0f)
                    } else {
                        offsetX.animateTo(0f, animationSpec = spring())
                    }
                }
            }
        }
}
