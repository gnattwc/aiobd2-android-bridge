package dev.aiobd2.bridge

import java.io.IOException
import java.net.InetAddress
import java.net.ServerSocket
import kotlin.concurrent.thread

/**
 * The accept loop — the Kotlin port of main()'s serve loop in
 * scripts/serial_bridge.py (aiobd2 repo). One client at a time (backlog 1);
 * stale link bytes are flushed before each client; when the link dies the
 * listener CLOSES, so aiobd2's reconnect gets connection-refused and its
 * recovery ladder surfaces the runbook error.
 *
 * Loopback only: the car link must never be reachable from the LAN.
 */
class TcpServer(
    private val link: DeviceLink,
    private val port: Int,
    private val onState: (clientAttached: Boolean) -> Unit,
    private val onLinkDead: () -> Unit,
) {
    @Volatile
    private var server: ServerSocket? = null

    @Volatile
    private var running = false

    @Throws(IOException::class)
    fun start() {
        // Bind IPv4 127.0.0.1 explicitly. InetAddress.getLoopbackAddress() can
        // return ::1 (IPv6) on Android, which aiobd2's default IPv4
        // socket://127.0.0.1:35000 cannot reach.
        // Still loopback-only — never 0.0.0.0.
        server = ServerSocket(port, 1, InetAddress.getByName("127.0.0.1"))
        running = true
        thread(name = "aiobd2-accept") { acceptLoop() }
    }

    /** Idempotent. Closing the ServerSocket unblocks a pending accept(). */
    fun stop() {
        running = false
        try { server?.close() } catch (_: IOException) {}
        server = null
    }

    private fun acceptLoop() {
        val srv = server ?: return
        while (running) {
            val client = try {
                srv.accept()
            } catch (_: IOException) {
                break // stop() closed the listener
            }
            try {
                flushLink()
            } catch (_: IOException) {
                try { client.close() } catch (_: IOException) {}
                stop()
                onLinkDead()
                return
            }
            onState(true)
            val clientOnlyDied = Pump(client, link).run()
            onState(false)
            if (!clientOnlyDied) {
                stop()
                onLinkDead()
                return
            }
        }
    }

    /**
     * Drop stale adapter bytes (a dead client's tail, or noise while
     * unattended) so they don't leak into a new client's first read —
     * the reset_input_buffer() mirror.
     */
    @Throws(IOException::class)
    private fun flushLink() {
        val skip = ByteArray(1024)
        while (link.input.available() > 0) {
            link.input.read(skip)
        }
    }
}
