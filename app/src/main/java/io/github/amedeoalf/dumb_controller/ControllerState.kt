package io.github.amedeoalf.dumb_controller

import androidx.compose.ui.unit.IntOffset
import java.io.DataOutputStream
import java.util.BitSet

enum class ControllerButton {
    SOUTH,
    WEST,
    EAST,
    NORTH,
    START,
    SELECT,
    LB,
    RB,
    LS,
    RS
}

enum class ControllerAxis {
    X,
    Y,
    RX,
    RY
}

@JvmInline
value class HatValue(val serialValue: Int) {
    constructor(x: Int, y: Int) : this(
        (if (y == -1) 0b11 else y)
                shl 2
                or (if (x == -1) 0b11 else x)
    )

    companion object {
        val MID = HatValue(0, 0)
        val MIDL = HatValue(-1, 0)
        val MIDR = HatValue(1, 0)
        val TOP = HatValue(0, -1)
        val TOPL = HatValue(-1, -1)
        val TOPR = HatValue(1, -1)
        val BOT = HatValue(0, 1)
        val BOTL = HatValue(-1, 1)
        val BOTR = HatValue(1, 1)
    }

    val name: String
        get() = when (this) {
            MID -> "MID"
            MIDL -> "MIDL"
            MIDR -> "MIDR"
            TOP -> "TOP"
            TOPL -> "TOPL"
            TOPR -> "TOPR"
            BOT -> "BOT"
            BOTL -> "BOTL"
            BOTR -> "BOTR"
            else -> "NONE"
        }
}

val BUTTON_COUNT = ControllerButton.entries.size
val AXIS_COUNT = ControllerAxis.entries.size

data class ControllerState(
    var buttons: BitSet = BitSet(BUTTON_COUNT),
    var axes: FloatArray = FloatArray(4),
    var lt: Byte = 0,
    var rt: Byte = 0,
    var hatValue: HatValue = HatValue.MID,
    var mouseOffset: IntOffset = IntOffset.Zero,
    var lmb: Boolean = false,
    var rmb: Boolean = false,
    var pressedKeys: Set<KeyboardButton> = setOf()
) {
    var incremental: UInt = 0u
        private set

    fun setButton(button: ControllerButton, pressed: Boolean) {
        buttons[button.ordinal] = pressed
    }

    fun pressKey(key: KeyboardButton) {
        pressedKeys += key
    }

    fun releaseKey(key: KeyboardButton) {
        pressedKeys -= key
    }

    fun setAxis(axis: ControllerAxis, value: Float) {
        axes[axis.ordinal] = value.coerceIn(-1f, 1f)
    }

    fun newSnapshot() {
        incremental += 1u
        mouseOffset = IntOffset.Zero
    }

    fun serialize(stream: DataOutputStream) {
        stream.writeInt(incremental.toInt())
        stream.writeInt(0) // hash

        buttons.set(17) // makes sure to pad correctly to a short
        stream.writeShort(buttons.toLongArray()[0].toInt())

        for (i in 0..<AXIS_COUNT) {
            stream.writeShort((axes[i] * 0x7FFF).toInt())
        }

        stream.writeByte(lt.toInt())
        stream.writeByte(rt.toInt())

        stream.writeByte(hatValue.serialValue)

        stream.writeShort(mouseOffset.x)
        stream.writeShort(mouseOffset.y)

        stream.writeByte(rmb.compareTo(false) shl 1 or lmb.compareTo(false))

        stream.write(
            BitSet(32 * 8 + 1).apply {
                set(32 * 8)
                pressedKeys.forEach {
                    set(it.code)
                }
            }.toByteArray().sliceArray(0..<32)
        )
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (javaClass != other?.javaClass) return false

        other as ControllerState

        if (incremental != other.incremental) return false
        if (buttons != other.buttons) return false
        if (!axes.contentEquals(other.axes)) return false

        return true
    }

    override fun hashCode(): Int {
        var result = incremental.hashCode()
        result = 31 * result + buttons.hashCode()
        result = 31 * result + axes.contentHashCode()
        return result
    }
}