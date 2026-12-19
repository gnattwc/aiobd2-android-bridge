package dev.aiobd2.bridge

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.ConnectException
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class TcpServerTest {

    private fun freePort(): Int = ServerSocket(0).use { it.localPort }

    private fun connectWithRetry(port: Int, attempts: Int = 20): Socket {
        var last: Exception? = null
        repeat(attempts) {
            try {
                return Socket(InetAddress.getByName("127.0.0.1"), port).apply { soTimeout = 2000 }
            } catch (e: ConnectException) {
                last = e
                Thread.sleep(50)
            }
        }
        throw AssertionError("could not connect to $port", last)
    }

    @Test
    fun flushesStaleLinkBytesBeforeServing() {
        val (linkFar, linkNear) = socketPair()
        linkFar.soTimeout = 2000
        val port = freePort()
        val server = TcpServer(FakeLink(linkNear), port, onState = {}, onLinkDead = {})

        // Stale bytes land on the link BEFORE any client connects.
        linkFar.getOutputStream().apply { write("STALE".toByteArray()); flush() }
        Thread.sleep(100) // let them arrive in linkNear's receive buffer
        server.start()

        val client = connectWithRetry(port)
        Thread.sleep(200) // give the accept path time to flush before we prompt
        client.getOutputStream().apply { write("ATRV\r".toByteArray()); flush() }
        assertEquals("ATRV\r", String(linkFar.readExactly(5)))
        linkFar.getOutputStream().apply { write("12.0V".toByteArray()); flush() }

        // First bytes the client sees must be the fresh reply, not "STALE".
        assertEquals("12.0V", String(client.readExactly(5)))

        client.close(); server.stop(); linkFar.close(); linkNear.close()
    }

    @Test
    fun clientGoneKeepsServingNextClient() {
        val (linkFar, linkNear) = socketPair()
        linkFar.soTimeout = 2000
        val port = freePort()
        val server = TcpServer(FakeLink(linkNear), port, onState = {}, onLinkDead = {})
        server.start()

        val c1 = connectWithRetry(port)
        c1.close()

        val c2 = connectWithRetry(port)
        Thread.sleep(200)
        c2.getOutputStream().apply { write("PING".toByteArray()); flush() }
        assertEquals("PING", String(linkFar.readExactly(4)))

        c2.close(); server.stop(); linkFar.close(); linkNear.close()
    }

    @Test
    fun linkDeathClosesListenerAndFiresCallback() {
        val (linkFar, linkNear) = socketPair()
        val link = FakeLink(linkNear)
        val port = freePort()
        val dead = CountDownLatch(1)
        val server = TcpServer(link, port, onState = {}, onLinkDead = { dead.countDown() })
        server.start()

        val client = connectWithRetry(port)
        Thread.sleep(200)
        link.close() // radio dies while a client is attached

        assertTrue("onLinkDead must fire", dead.await(5, TimeUnit.SECONDS))
        Thread.sleep(200) // let the listener finish closing

        // Further connects are REFUSED — this is what drives aiobd2's
        // recovery ladder to the runbook error.
        var refused = false
        try {
            Socket(InetAddress.getByName("127.0.0.1"), port).close()
        } catch (_: ConnectException) {
            refused = true
        }
        assertTrue("listener must refuse connects after link death", refused)

        client.close(); linkFar.close()
    }
}
