package dev.aiobd2.bridge

import org.junit.Assert.assertEquals
import org.junit.Test
import java.net.InetAddress
import java.net.ServerSocket

class TcpDebugLinkTest {

    @Test
    fun opensConnectsAndMovesBytes() {
        val server = ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))
        val link = TcpDebugLink("127.0.0.1", server.localPort)
        link.open()
        val peer = server.accept()

        link.output.write("ATZ\r".toByteArray())
        link.output.flush()
        val buf = ByteArray(4)
        var read = 0
        while (read < 4) read += peer.getInputStream().read(buf, read, 4 - read)
        assertEquals("ATZ\r", String(buf))

        peer.getOutputStream().apply { write("OK>".toByteArray()); flush() }
        val buf2 = ByteArray(3)
        var read2 = 0
        while (read2 < 3) read2 += link.input.read(buf2, read2, 3 - read2)
        assertEquals("OK>", String(buf2))

        link.close()
        link.close() // idempotent
        peer.close(); server.close()
    }

    @Test(expected = java.io.IOException::class)
    fun openFailsWhenNothingListens() {
        // Grab a port, close it, connect to it: refused.
        val s = ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))
        val deadPort = s.localPort
        s.close()
        TcpDebugLink("127.0.0.1", deadPort).open()
    }

    @Test(expected = java.io.IOException::class)
    fun openAfterCloseIsCancelled() {
        ServerSocket(0, 1, InetAddress.getByName("127.0.0.1")).use { server ->
            val link = TcpDebugLink("127.0.0.1", server.localPort)
            link.close()
            link.open()
        }
    }
}
