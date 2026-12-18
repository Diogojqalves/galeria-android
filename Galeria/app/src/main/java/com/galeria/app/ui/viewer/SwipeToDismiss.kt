package com.galeria.app.ui.viewer

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitVerticalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.verticalDrag
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.onSizeChanged
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlin.math.abs

/** Vertical offset of the viewer content while it is being dragged to close. */
@Stable
class SwipeDismissState(private val scope: CoroutineScope) {
    private val anim = Animatable(0f)
    val offsetY: Float get() = anim.value
    var height by mutableFloatStateOf(1f)
        internal set

    /** 0 at rest, 1 when dragged a full screen height (drives scale and background fade). */
    val fraction: Float get() = (abs(offsetY) / height.coerceAtLeast(1f)).coerceIn(0f, 1f)
    val isDragging: Boolean get() = offsetY != 0f

    internal fun snapBy(dy: Float) { scope.launch { anim.snapTo(anim.value + dy) } }
    internal fun settle() { scope.launch { anim.animateTo(0f, spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMediumLow)) } }
}

@Composable
fun rememberSwipeDismissState(): SwipeDismissState {
    val scope = rememberCoroutineScope()
    return remember(scope) { SwipeDismissState(scope) }
}

/**
 * Drag down (beyond ~25% of the height, or a downward fling) to close; drag up to open the details.
 * Only starts on a mostly vertical single-finger drag that nobody below consumed: the pager consumes
 * horizontal drags and the zoomable image consumes pinch / pan while zoomed, so they never conflict.
 */
fun Modifier.swipeToDismiss(
    state: SwipeDismissState,
    enabled: Boolean,
    onDismiss: () -> Unit,
    onSwipeUp: () -> Unit = {},
): Modifier = this
    .onSizeChanged { state.height = it.height.toFloat() }
    .then(
        if (!enabled) Modifier else Modifier.pointerInput(state) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                val start = awaitVerticalTouchSlopOrCancellation(down.id) { change, over ->
                    val total = change.position - down.position
                    if (abs(total.y) > abs(total.x) * 1.5f && !change.isConsumed) {
                        change.consume()
                        state.snapBy(over)
                    }
                } ?: return@awaitEachGesture
                val tracker = VelocityTracker()
                tracker.addPosition(start.uptimeMillis, start.position)
                var total = state.offsetY
                val completed = verticalDrag(start.id) { change ->
                    val dy = change.positionChange().y
                    total += dy
                    state.snapBy(dy)
                    tracker.addPosition(change.uptimeMillis, change.position)
                    change.consume()
                }
                val velocity = if (completed) tracker.calculateVelocity().y else 0f
                val h = state.height
                when {
                    completed && (total > h * 0.25f || (velocity > 1800f && total > 0f)) -> onDismiss()
                    completed && (total < -h * 0.15f || (velocity < -1800f && total < 0f)) -> { onSwipeUp(); state.settle() }
                    else -> state.settle()
                }
            }
        },
    )
