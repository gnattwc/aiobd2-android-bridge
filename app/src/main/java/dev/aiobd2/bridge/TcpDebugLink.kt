package dev.aiobd2.bridge

import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.Socket

/**
 * Debug stand-in for the Bluetooth link: a TCP client to aiobd2's ELM327
 * emulator. Same streams, zero pump changes.
 */
class TcpDebugLink(private val host: String, private val port: Int) : DeviceLink {

    override val label = "tcp://$host:$port"

    @Volatile private var socket: Socket? = null
    @Volatile private var closed = false
    override lateinit var input: InputStream
        private set
    override lateinit var output: OutputStream
        private set

    @Throws(IOException::class)
    override fun open() {
        val s = Socket()
        socket = s // visible to close() before the blocking connect
        try {
            if (closed) throw IOException("cancelled")
            s.connect(InetSocketAddress(host, port), CONNECT_TIMEOUT_MS)
        } catch (e: IOException) {
            try { s.close() } catch (_: IOException) {}  // don't orphan the fd on failed connect
            throw e
        }
        input = s.getInputStream()
        output = s.getOutputStream()
    }

    override fun close() {
        closed = true
        try {
            socket?.close()
        } catch (_: IOException) {
        }
        socket = null
    }

    private companion object {
        const val CONNECT_TIMEOUT_MS = 5_000
    }
}
