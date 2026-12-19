package dev.aiobd2.bridge

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.ListView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.launch

class MainActivity : AppCompatActivity() {

    private companion object {
        const val PREF_LAST_DEVICE = "last_device"
    }

    private lateinit var status: TextView
    private lateinit var deviceList: ListView
    private lateinit var emulatorHostPort: EditText
    private var bonded: List<BluetoothDevice> = emptyList()
    private var notice: String? = null // permission or adapter problem

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { refreshDeviceList() }

    /** Pairings and permissions change in Settings, so re-read them on return. */
    override fun onResume() {
        super.onResume()
        refreshDeviceList()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        status = findViewById(R.id.status)
        deviceList = findViewById(R.id.device_list)
        emulatorHostPort = findViewById(R.id.emulator_host_port)

        deviceList.setOnItemClickListener { _, _, pos, _ -> connectBt(bonded[pos]) }
        findViewById<Button>(R.id.connect_emulator).setOnClickListener { connectEmulator() }
        findViewById<Button>(R.id.disconnect).setOnClickListener {
            startService(
                Intent(this, BridgeService::class.java).setAction(BridgeService.ACTION_STOP)
            )
        }

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                BridgeState.status.collect { render(it) }
            }
        }

        permissionLauncher.launch(
            arrayOf(Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.POST_NOTIFICATIONS)
        )
    }

    private fun hasBtPermission(): Boolean = ContextCompat.checkSelfPermission(
        this, Manifest.permission.BLUETOOTH_CONNECT
    ) == PackageManager.PERMISSION_GRANTED

    @SuppressLint("MissingPermission") // checked by hasBtPermission() first
    private fun refreshDeviceList() {
        if (!hasBtPermission()) {
            showNotice("allow Nearby devices for this app in Settings")
            return
        }
        val adapter = getSystemService(BluetoothManager::class.java)?.adapter
        if (adapter == null) {
            showNotice("no Bluetooth adapter")
            return
        }
        showNotice(null)
        // Last-picked device sorts first (remembered in SharedPreferences).
        val last = prefs().getString(PREF_LAST_DEVICE, null)
        bonded = adapter.bondedDevices
            .sortedBy { it.name ?: it.address }
            .sortedByDescending { it.address == last }
        deviceList.adapter = ArrayAdapter(
            this, android.R.layout.simple_list_item_1,
            bonded.map {
                val marker = if (it.address == last) "★ " else ""
                "$marker${it.name ?: "(unnamed)"}  ${it.address}"
            }
        )
    }

    private fun showNotice(text: String?) {
        notice = text
        render(BridgeState.status.value)
    }

    private fun connectBt(device: BluetoothDevice) {
        if (!hasBtPermission()) return
        prefs().edit().putString(PREF_LAST_DEVICE, device.address).apply()
        ContextCompat.startForegroundService(
            this,
            Intent(this, BridgeService::class.java)
                .putExtra(BridgeService.EXTRA_BT_ADDRESS, device.address)
        )
    }

    private fun prefs() = getSharedPreferences("bridge", MODE_PRIVATE)

    private fun connectEmulator() {
        // Android only allows a connectedDevice foreground service with this
        // permission, even though the emulator link doesn't use Bluetooth.
        if (!hasBtPermission()) {
            Toast.makeText(this, "allow Nearby devices first", Toast.LENGTH_SHORT).show()
            return
        }
        val raw = emulatorHostPort.text.toString().trim()
        val host = raw.substringBeforeLast(':', "")
        val port = raw.substringAfterLast(':', "").toIntOrNull()
        if (host.isEmpty() || port == null || port !in 1..65535) {
            Toast.makeText(this, "expected host:port", Toast.LENGTH_SHORT).show()
            return
        }
        ContextCompat.startForegroundService(
            this,
            Intent(this, BridgeService::class.java)
                .putExtra(BridgeService.EXTRA_TCP_HOST, host)
                .putExtra(BridgeService.EXTRA_TCP_PORT, port)
        )
    }

    private fun render(s: BridgeStatus) {
        status.text = buildString {
            append(if (s.serviceRunning) "service: running" else "service: stopped")
            s.linkLabel?.let { append("\nlink: $it — ${if (s.linkUp) "UP" else "DOWN"}") }
            if (s.linkUp) {
                append("\ntcp: 127.0.0.1:${s.port} — ")
                append(if (s.clientAttached) "client attached" else "no client")
            }
            s.lastError?.let { append("\nerror: $it") }
            notice?.let { append("\nnote: $it") }
        }
    }
}
