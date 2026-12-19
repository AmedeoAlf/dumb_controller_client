package io.github.amedeoalf.dumb_controller

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp

// `onDragCallback` will be called with null upon release/cancellation
data class TrackPadState(
    val dragStart: MutableState<Offset?> = mutableStateOf(null),
    val lastPos: MutableState<Offset?> = mutableStateOf(null),
    val onDragCallback: TrackPadState.(Offset?) -> Unit,
) {
    fun onDragStop() {
        onDragCallback(null)
        dragStart.value = null
        lastPos.value = null
    }

    fun onDragStart(pos: Offset) {
        dragStart.value = pos
    }

    fun onDrag(newPos: Offset) {
        dragStart.value?.let {
            onDragCallback(newPos - it)
        }
        lastPos.value = newPos
    }
}

@Composable
fun TrackPad(
    state: TrackPadState,
    modifier: Modifier = Modifier,
    content: @Composable TrackPadState.() -> Unit = {}
) {
    Box(
        Modifier
            .asTrackPad(state)
            .clip(RoundedCornerShape(10.dp))
            .background(MaterialTheme.colorScheme.surfaceBright)
            .then(modifier), contentAlignment = Alignment.TopEnd
    ) {
        state.content()
    }
}

@Composable
fun Modifier.drawJoyStick(state: TrackPadState, radius: Float) =
    MaterialTheme.colorScheme.secondary.let { color ->
        drawBehind {
            state.dragStart.value?.let { dragStart ->
                drawCircle(color, radius, dragStart, style = Stroke(3f))
                state.lastPos.value?.let { lastPos ->
                    val pos = dragStart + (lastPos - dragStart).clampToRadius(radius)
                    drawCircle(color, 50f, pos)
                }
            }
        }
    }

fun Offset.clampToRadius(radius: Float): Offset {
    val len = getDistance()
    return if (len <= radius) this
    else this / len * radius
}

fun Modifier.asTrackPad(state: TrackPadState) = this.pointerInput(state) {
    detectDragGestures(
        onDragStart = state::onDragStart,
        onDragEnd = state::onDragStop,
        onDragCancel = state::onDragStop
    ) { change, _ ->
        state.onDrag(change.position)
    }
}

fun TrackPadState.followStick(radius: Float) {
    val start = dragStart.value ?: return
    val curr = lastPos.value ?: return
    val distance = (curr - start).getDistanceSquared()
    if (distance <= radius * radius) return

    dragStart.value = curr - (curr - start).clampToRadius(radius)
}