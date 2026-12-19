package dev.aiobd2.bridge

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

class PumpTest {

    private fun runPumpAsync(pump: Pump): java.util.concurrent.Future<Boolean> =
        Executors.newSingleThreadExecutor().submit<Boolean> { pump.run() }

    @Test
    fun relaysBothDirections() {
        val (clientFar, clientNear) = socketPair()   // far = test's "aiobd2"
        val (linkFar, linkNear) = socketPair()       // far = test's "adapter"
        clientFar.soTimeout = 2000
        linkFar.soTimeout = 2000
        val result = runPumpAsync(Pump(clientNear, FakeLink(linkNear)))

        clientFar.getOutputStream().apply { write("ATRV\r".toByteArray()); flush() }
        assertEquals("ATRV\r", String(linkFar.readExactly(5)))

        linkFar.getOutputStream().apply { write("12.0V>".toByteArray()); flush() }
        assertEquals("12.0V>", String(clientFar.readExactly(6)))

        clientFar.close() // client goes away; pump must finish
        assertTrue(result.get(5, TimeUnit.SECONDS))
        linkFar.close(); linkNear.close()
    }

    @Test
    fun clientDeathReturnsTrueAndLinkSurvives() {
        val (clientFar, clientNear) = socketPair()
        val (linkFar, linkNear) = socketPair()
        linkFar.soTimeout = 2000
        val link = FakeLink(linkNear)
        val result = runPumpAsync(Pump(clientNear, link))

        clientFar.close()
        assertTrue("client-only death must return true", result.get(5, TimeUnit.SECONDS))

        // Port-holder invariant: the link is still usable after the client died.
        link.output.apply { write("X".toByteArray()); flush() }
        assertEquals("X", String(linkFar.readExactly(1)))
        linkFar.close(); linkNear.close()
    }

    @Test
    fun linkDeathReturnsFalseAndClosesClient() {
        val (clientFar, clientNear) = socketPair()
        val (linkFar, linkNear) = socketPair()
        clientFar.soTimeout = 2000
        val link = FakeLink(linkNear)
        val result = runPumpAsync(Pump(clientNear, link))

        link.close() // radio dies under the pump: link I/O now throws
        assertFalse("link death must return false", result.get(5, TimeUnit.SECONDS))

        // The pump closed the client socket: the far side reads EOF.
        assertEquals(-1, clientFar.getInputStream().read())
        clientFar.close(); linkFar.close()
    }
}
