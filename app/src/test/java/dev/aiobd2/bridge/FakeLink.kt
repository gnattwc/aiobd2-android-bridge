package dev.aiobd2.bridge

import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.Socket

/**
 * DeviceLink backed by one end of a socketPair(). Tests drive the far end;
 * calling close() simulates the radio dying under the pump (reads/writes on
 * a closed socket throw IOException, like a dropped BluetoothSocket).
 */
class FakeLink(private val socket: Socket) : DeviceLink {
    override val label = "fake"
    override val input: InputStream get() = socket.getInputStream()
    override val output: OutputStream get() = socket.getOutputStream()
    override fun open() {}
    override fun close() {
        try {
            socket.close()
        } catch (_: IOException) {
        }
    }
}
