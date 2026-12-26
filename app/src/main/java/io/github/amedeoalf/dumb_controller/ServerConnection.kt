package io.github.amedeoalf.dumb_controller

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.SocketTimeoutException
import kotlin.time.Duration.Companion.milliseconds


class ServerConnection private constructor(val server: InetSocketAddress) {
    val sock = DatagramSocket()
    var controllerId = MutableSharedFlow<Int>(1, 0, BufferOverflow.DROP_OLDEST)
    var state = ControllerState()
        set(value) {
            field = value
            sendFlow.tryEmit(value)
        }

    private val sendFlow = MutableSharedFlow<ControllerState>(1, 0, BufferOverflow.DROP_OLDEST)
    private val toStop = mutableListOf<Job>()

    companion object {
        val INPUT_PACKET = 0
        val PLAYER_NUM_PACKET = 1
        val BROADCAST_PACKET = 2

        val BROADCAST_MAGIC =
            " dumb_controller".toByteArray().apply { set(0, BROADCAST_PACKET.toByte()) }

        suspend fun connectWithBroadcast(broadcastAddress: InetAddress, scope: CoroutineScope): ServerConnection? =
            withContext(Dispatchers.IO) {
                DatagramSocket().use { sock ->
                    sock.broadcast = true

                    sock.send(
                        DatagramPacket(
                            BROADCAST_MAGIC,
                            BROADCAST_MAGIC.size,
                            InetSocketAddress(broadcastAddress, 8081)
                        )
                    )

                    val pkt = DatagramPacket(ByteArray(BROADCAST_MAGIC.size), BROADCAST_MAGIC.size)
                    sock.soTimeout = 1500
                    try {
                        while (true) {
                            sock.receive(pkt)
                            if (pkt.data.contentEquals(BROADCAST_MAGIC)) {
                                println("got broadcast answer")
                                return@use connect(
                                    InetSocketAddress(
                                        pkt.address,
                                        pkt.port
                                    ), scope
                                )
                            } else {
                                println("someone answered with wrong magic ${pkt.data.toHexString()}")
                            }
                        }
                    } catch (_: SocketTimeoutException) {
                        println("broadcast connection timeout")
                    }
                    return@use null
                }
            }

        fun connect(server: InetSocketAddress, scope: CoroutineScope) =
            ServerConnection(server).apply {
                toStop += scope.launch(Dispatchers.IO) {
//                        delay(300.milliseconds)
                    println("sending id request")
                    val answer = runCatching { makeControllerIdRequest() }
                    println("got id: $answer")

                    val buffer = ByteArray(3)
                    val datagramPacket = DatagramPacket(buffer, 3)
                    while (true) {
                        println("starting infinite loop")
                        sock.receive(datagramPacket)
                        when (buffer[0].toInt()) {
                            INPUT_PACKET -> sendState(state)
                            PLAYER_NUM_PACKET -> controllerId.emit(buffer[2].toInt() shl 8 or buffer[1].toInt())
                        }
                    }
                }
                toStop += sendFlow.onEach {
                    sendState(it)
                }.launchIn(scope)
            }

    }

    fun mutateState(mutate: ControllerState.() -> Unit) {
        state = state.copy().apply {
            newSnapshot()
            mutate()
        }
    }

    suspend fun sendState(state: ControllerState) {
        ByteArrayOutputStream().use {
            it.write(INPUT_PACKET)
            state.serialize(DataOutputStream(it))
            sendBytes(it.toByteArray())
        }
    }

    // Just logs when something failed
    private suspend fun sendBytes(bytes: ByteArray) = withContext(Dispatchers.IO) {
        sock.send(
            DatagramPacket(bytes, bytes.size, server)
        )
    }

    suspend fun makeControllerIdRequest(): Int {
        sendBytes(byteArrayOf(PLAYER_NUM_PACKET.toByte()))
        return withTimeout(1000.milliseconds) {
            val buf = ByteArray(3)
            val pkt = DatagramPacket(buf, buf.size)
            try {
                sock.soTimeout = 1000
                while (buf[0].toInt() != PLAYER_NUM_PACKET) {
                    sock.receive(pkt)
                }
            } finally {
                sock.soTimeout = 0
            }
            buf[2].toInt() shl 8 or buf[1].toInt()
        }
    }

    fun close() {
        println("close")
        sock.close()
        val exception = CancellationException("Connection to server was just closed")
        toStop.forEach { it.cancel(exception) }
    }
}