package dev.aiobd2.bridge

import java.io.IOException
import java.io.InterruptedIOException
import java.net.Socket
import java.net.SocketTimeoutException
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread

/**
 * Relay bytes both ways until one side dies — the Kotlin port of pump() in
 * scripts/serial_bridge.py (aiobd2 repo).
 *
 * Returns true if only the client went away (keep serving) and false if the
 * device link failed (the listener must shut down). Closes the client socket
 * before returning; never closes the link — holding it open is the point.
 *
 * Responsiveness: BluetoothSocket streams have no read timeout, so the
 * link→client thread polls available() with a short sleep — the same trick
 * as the Python bridge's timeout=0.1 serial reads. The client→link loop
 * uses SO_TIMEOUT for the same effect. Known caveat: a link that dies *silently* while idle is only detected on the
 * next link I/O error, exactly like the Python original.
 */
class Pump(private val client: Socket, private val link: DeviceLink) {

    fun run(): Boolean {
        val stop = AtomicBoolean(false)
        val linkDead = AtomicBoolean(false)

        fun shutdownClient() {
            // Wakes a thread blocked in client I/O (recv-equivalent).
            try { client.shutdownInput() } catch (_: IOException) {}
            try { client.shutdownOutput() } catch (_: IOException) {}
        }

        val linkToClient = thread(name = "aiobd2-link-to-client") {
            val buf = ByteArray(4096)
            try {
                while (!stop.get()) {
                    val n = try {
                        if (link.input.available() == 0) {
                            Thread.sleep(POLL_MS)
                            continue
                        }
                        link.input.read(buf)
                    } catch (_: IOException) {
                        linkDead.set(true)
                        break
                    }
                    if (n < 0) {           // EOF: link closed on us
                        linkDead.set(true)
                        break
                    }
                    try {
                        client.getOutputStream().apply { write(buf, 0, n); flush() }
                    } catch (_: IOException) {
                        break               // client went away mid-send
                    }
                }
            } catch (_: InterruptedException) {
                // stop flag handles shutdown; nothing to do
            } finally {
                stop.set(true)
                shutdownClient()
            }
        }

        // client→link on the calling thread (mirrors sock_to_serial()).
        try {
            val buf = ByteArray(4096)
            try { client.soTimeout = POLL_MS.toInt() } catch (_: IOException) {}
            while (!stop.get()) {
                val n = try {
                    client.getInputStream().read(buf)
                } catch (_: SocketTimeoutException) {
                    continue
                } catch (_: InterruptedIOException) {
                    continue
                } catch (_: IOException) {
                    break                   // client socket died
                }
                if (n < 0) break            // client closed cleanly
                try {
                    link.output.apply { write(buf, 0, n); flush() }
                } catch (_: IOException) {
                    linkDead.set(true)
                    break
                }
            }
        } finally {
            stop.set(true)
            shutdownClient()
        }

        linkToClient.join()
        try { client.close() } catch (_: IOException) {}
        return !linkDead.get()
    }

    private companion object {
        const val POLL_MS = 100L
    }
}
