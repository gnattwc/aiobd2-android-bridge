package dev.aiobd2.bridge

import java.io.IOException
import java.io.InputStream
import java.io.OutputStream

/**
 * The device side of the bridge: the Bluetooth SPP adapter, or a TCP socket
 * standing in for it during emulator testing. Mirrors pyserial's Serial in
 * scripts/serial_bridge.py (aiobd2 repo): opened once, held across any
 * number of TCP clients, never closed on client disconnect.
 */
interface DeviceLink {
    /** Human-readable name for status display. */
    val label: String

    /** Valid only after [open] returns. */
    val input: InputStream
    val output: OutputStream

    @Throws(IOException::class)
    fun open()

    /** Idempotent; never throws. From another thread, aborts a blocked [open]. */
    fun close()
}
