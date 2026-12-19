package dev.aiobd2.bridge

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BridgeStateTest {
    @Test
    fun updateAndResetRoundTrip() {
        BridgeState.reset()
        BridgeState.update { it.copy(serviceRunning = true, linkUp = true, linkLabel = "x") }
        assertTrue(BridgeState.status.value.linkUp)
        assertEquals("x", BridgeState.status.value.linkLabel)
        assertEquals(35000, BridgeState.status.value.port)
        BridgeState.reset()
        assertFalse(BridgeState.status.value.serviceRunning)
    }

    @Test
    fun serviceStoppedKeepsTheErrorButResetDropsIt() {
        BridgeState.update {
            it.copy(serviceRunning = true, linkLabel = "x", lastError = "open failed")
        }
        BridgeState.serviceStopped()
        assertEquals(BridgeStatus(lastError = "open failed"), BridgeState.status.value)
        BridgeState.reset()
        assertNull(BridgeState.status.value.lastError)
    }
}
