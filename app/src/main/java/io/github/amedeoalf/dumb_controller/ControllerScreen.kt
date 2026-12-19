package io.github.amedeoalf.dumb_controller

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.GestureCancellationException
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeContentPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyHorizontalGrid
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.delete
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.tooling.preview.Devices
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import io.github.amedeoalf.dumb_controller.ui.theme.DumbControllerTheme
import kotlinx.coroutines.launch

@Preview(name = "Telefono", device = Devices.PHONE + ",orientation=landscape", showSystemUi = true)
@Preview(
    name = "Telefono dark",
    device = Devices.PHONE + ",orientation=landscape",
    uiMode = Configuration.UI_MODE_NIGHT_YES
)
@Preview(name = "Tablet", device = Devices.TABLET)
@Composable
fun ControllerScreenPreview() = ControllerScreen(
    null,
    {},
    { null }
)

@Composable
fun ControllerScreen(
    conn: ServerConnection?,
    connectTo: ((String) -> Unit),
    sync: (suspend () -> ServerConnection?),
) {
    val trackpadMode = remember { mutableStateOf(false) }
    val coroutineScope = rememberCoroutineScope()
    DumbControllerTheme {
        Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
            Column(
                Modifier
                    .fillMaxSize()
                    .safeContentPadding(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Row(
                    Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    ServerConnectCard(conn, connectTo) {
                        coroutineScope.launch {
                            sync()
                        }
                    }
                    TrackpadToggle(trackpadMode)
                }
                Row(
                    Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    LeftStick(conn)

                    @Composable
                    fun Button(name: String, onAction: suspend (press: Boolean) -> Unit) =
                        ButtonElement(
                            name,
                            Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(MaterialTheme.colorScheme.secondary),
                            MaterialTheme.colorScheme.onSecondary,
                            onAction
                        )

                    LazyHorizontalGrid(
                        rows = GridCells.FixedSize(80.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        userScrollEnabled = false
                    ) {
                        item {
                            Button("LT") {
                                conn?.mutateState { lt = (if (it) 255 else 0).toByte() }
                            }
                        }
                        item {
                            Button("RT") {
                                conn?.mutateState { rt = (if (it) 255 else 0).toByte() }
                            }
                        }
                        for (btn in listOf(
                            ControllerButton.LB,
                            ControllerButton.RB,
                            ControllerButton.LS,
                            ControllerButton.RS,
                            ControllerButton.START,
                            ControllerButton.SELECT
                        )) item {
                            Button(btn.name) { pressed ->
                                conn?.mutateState {
                                    setButton(btn, pressed)
                                }
                            }
                        }
                        item {
                            var lastDpad by remember { mutableStateOf(HatValue.MID) }
                            TrackPad(
                                remember(conn) {
                                    TrackPadState {
                                        if (conn == null) return@TrackPadState
                                        fun Float.toSign() =
                                            if (this < -100) -1 else if (this > 100) 1 else 0

                                        val (x, y) = it ?: Offset.Zero
                                        val currDpad = HatValue(x.toSign(), y.toSign())
                                        if (currDpad != lastDpad) {
                                            lastDpad = currDpad
                                            conn.mutateState { hatValue = currDpad }
                                        }
                                    }
                                }, Modifier.aspectRatio(1f)
                            ) {
                                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                    Text(lastDpad.name)
                                }
                            }
                        }
                    }
                    Spacer(Modifier.weight(1f))
                    RightSide(
                        conn = conn,
                        modifier = Modifier
                            .fillMaxHeight()
                            .padding(5.dp),
                        trackpadMode = trackpadMode
                    )
                }
            }
        }
    }
}

@Composable
fun TrackpadToggle(state: MutableState<Boolean>) {
    Card {
        Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Trackpad mode")
            Checkbox(state.value, { state.value = it })
        }
    }
}

@Composable
fun LeftStick(conn: ServerConnection?) {
    val state = remember(conn) {
        TrackPadState { offset ->
            followStick(100f)

            val (x, y) = (offset ?: Offset.Zero) / 100f

            conn?.mutateState {
                setAxis(ControllerAxis.X, x)
                setAxis(ControllerAxis.Y, y)
            }
        }
    }
    TrackPad(
        state, modifier = Modifier
            .fillMaxHeight()
            .drawJoyStick(state, 100f)
            .width(200.dp)
    )
}


@Composable
fun TrackPadState.DraggableButton(
    name: String,
    modifier: Modifier = Modifier,
    textColor: Color = Color.Unspecified,
    onAction: (press: Boolean) -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    Box(
        Modifier
            .aspectRatio(1f)
            .then(modifier)
            .pointerInput(Unit) {
                detectTapGestures(
                    onPress = {
                        try {
                            onAction(true)
                            awaitRelease()
                            onAction(false)
                        } catch (_: GestureCancellationException) {
                            // It is fine, the user likely started a drag
                        }
                    })
            }
            .pointerInput(Unit) {
                detectDragGestures(onDragStart = {
                    dragStart.value = it
                }, onDragEnd = {
                    onDragCallback(Offset.Zero)
                    onAction(false)
                }, onDragCancel = {
                    onDragCallback(Offset.Zero)
                    onAction(false)
                }) { change, _ ->
                    val diff = change.position - (dragStart.value ?: Offset.Zero)
                    if (diff.x > 10 || diff.y > 10) onDragCallback(diff)
                }
            }
            .indication(interactionSource, ripple())) {
        Text(name, modifier = Modifier.align(Alignment.Center), color = textColor)
    }
}

@Composable
fun ButtonElement(
    name: String,
    modifier: Modifier = Modifier,
    textColor: Color = Color.Unspecified,
    onAction: suspend (press: Boolean) -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    Box(
        Modifier
            .aspectRatio(1f)
            .indication(interactionSource, ripple())
            .then(modifier)
            .pointerInput(Unit) {
                detectTapGestures(
                    onPress = {
                        try {
                            onAction(true)
                            awaitRelease()
                            onAction(false)
                        } finally {
                            onAction(false)
                        }
                    })
            }) {
        Text(name, modifier = Modifier.align(Alignment.Center), color = textColor)
    }
}

@Composable
fun ServerConnectCard(
    conn: ServerConnection?,
    onConnect: (String) -> Unit,
    onSync: () -> Unit
) {
    var saved by rememberSaveable { mutableStateOf("192.168.1.1") }
    val textFieldState = rememberTextFieldState(conn?.server?.hostString ?: saved)
    LaunchedEffect(conn) {
        textFieldState.edit {
            delete(0, length)
            append(conn?.server?.hostString ?: saved)
        }
    }
    Card {
        Row(
            Modifier.padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            TextField(
                textFieldState, label = { Text("Indirizzo del server") })
            Button({
                val input = textFieldState.text.toString()
                saved = input
                onConnect(input)
            }) { Text("Connetti") }
            Button(onSync) { Text("Trova") }
        }
    }
}

@Composable
fun TrackPadState.FaceButtons(
    conn: ServerConnection?,
    trackpadMode: Boolean,
    modifier: Modifier = Modifier
) {

    @Composable
    fun PrimaryBtn(name: String, btn: ControllerButton) = DraggableButton(
        name,
        Modifier
            .clip(RoundedCornerShape(100))
            .background(MaterialTheme.colorScheme.primary),
        MaterialTheme.colorScheme.onPrimary
    ) {
        conn?.mutateState { setButton(btn, it) }
    }

    @Composable
    fun SecondaryBtn(btn: ControllerButton) = DraggableButton(
        btn.name,
        Modifier
            .padding(10.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(MaterialTheme.colorScheme.secondary),
        MaterialTheme.colorScheme.onSecondary
    ) {
        conn?.mutateState { setButton(btn, it) }
    }

    @Composable
    fun SecondaryMouseBtn(left: Boolean) = DraggableButton(
        if (left) "LMB" else "RMB",
        Modifier
            .padding(10.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(MaterialTheme.colorScheme.secondary),
        MaterialTheme.colorScheme.onSecondary
    ) {
        conn?.mutateState { if (left) lmb = it else rmb = it }
    }

    LazyHorizontalGrid(
        rows = GridCells.Fixed(3),
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
        userScrollEnabled = false
    ) {
        item { SecondaryBtn(ControllerButton.LB) }
        item { PrimaryBtn("X", ControllerButton.WEST) }
        item { if (trackpadMode) SecondaryMouseBtn(true) else SecondaryBtn(ControllerButton.LS) }
        item { PrimaryBtn("Y", ControllerButton.NORTH) }
        item {
            Box(
                Modifier.aspectRatio(1f), contentAlignment = Alignment.Center
            ) { Text("R") }
        }
        item { PrimaryBtn("A", ControllerButton.SOUTH) }
        item { SecondaryBtn(ControllerButton.RB) }
        item { PrimaryBtn("B", ControllerButton.EAST) }
        item { if (trackpadMode) SecondaryMouseBtn(false) else SecondaryBtn(ControllerButton.RS) }
    }

}

@Composable
fun RightSide(
    conn: ServerConnection?,
    trackpadMode: MutableState<Boolean>,
    modifier: Modifier = Modifier
) {
    var lastOffset by remember { mutableStateOf(IntOffset(0, 0)) }
    val trackPadState = remember(conn) {
        TrackPadState {
            if (conn == null) return@TrackPadState
            if (trackpadMode.value)
                conn.mutateState {
                    if (it == null) {
                        lastOffset = IntOffset.Zero
                    } else {
                        val offset = IntOffset(it.x.toInt(), it.y.toInt())
                        mouseOffset = offset - lastOffset
                        lastOffset = offset
                    }
                }
            else
                conn.mutateState {
                    val (xFloat, yFloat) = (it ?: Offset.Zero) / 100f
                    setAxis(ControllerAxis.RX, xFloat)
                    setAxis(ControllerAxis.RY, yFloat)
                }
        }
    }
    TrackPad(trackPadState, modifier) {
        FaceButtons(conn, trackpadMode.value, Modifier.heightIn(max = 300.dp))
    }
}