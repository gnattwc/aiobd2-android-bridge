package dev.aiobd2.bridge

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothSocket
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.UUID

/**
 * The real radio side: Bluetooth Classic SPP to a bonded device (vLinker MS).
 * Pairing happens in Android Settings — the OS owns the bond (same rule as
 * the macOS bridge). Reference implementation for this shape:
 * kai-morich/SimpleBluetoothTerminal's SerialSocket.
 *
 * BLUETOOTH_CONNECT is gated by MainActivity before the service starts;
 * the SuppressLint below acknowledges that contract.
 */
@SuppressLint("MissingPermission")
class BtSppLink(
    private val adapter: BluetoothAdapter,
    private val device: BluetoothDevice,
) : DeviceLink {

    override val label: String = device.name ?: device.address

    @Volatile private var socket: BluetoothSocket? = null
    @Volatile private var closed = false
    override lateinit var input: InputStream
        private set
    override lateinit var output: OutputStream
        private set

    @Throws(IOException::class)
    override fun open() {
        // Discovery degrades RFCOMM connection setup; cancel it best-effort.
        // cancelDiscovery() requires BLUETOOTH_SCAN (API 31+); this app holds
        // only BLUETOOTH_CONNECT and never initiates discovery, so skip it
        // rather than declare a scan permission we don't otherwise need.
        try {
            adapter.cancelDiscovery()
        } catch (_: SecurityException) {
        }
        val s = device.createRfcommSocketToServiceRecord(SPP_UUID)
        socket = s // visible to close() before the blocking connect
        try {
            if (closed) throw IOException("cancelled")
            s.connect()
        } catch (e: IOException) {
            try { s.close() } catch (_: IOException) {}
            throw e
        }
        input = s.inputStream
        output = s.outputStream
    }

    override fun close() {
        closed = true
        try {
            socket?.close()
        } catch (_: IOException) {
        }
        socket = null
    }

    companion object {
        /** Standard SerialPortServiceClass UUID. */
        val SPP_UUID: UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")
    }
}
