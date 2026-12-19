package dev.aiobd2.bridge

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.bluetooth.BluetoothManager
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import java.io.IOException
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread

/**
 * Foreground service that owns the DeviceLink and the loopback listener.
 * Link death does NOT stop the service — the
 * listener closes (connects refused) and the UI shows "reconnect via app".
 *
 * Concurrency: connect runs on a background "aiobd2-open" thread. A
 * generation counter guards against a Stop (or a newer connect) landing
 * while an open is in flight — a superseded open cleans up and bails
 * instead of resurrecting an orphaned listener. `lock` guards every field
 * below it.
 */
class BridgeService : Service() {

    private val lock = Any()
    private val generation = AtomicInteger(0)
    private var latestStartId = 0
    private var pending: DeviceLink? = null // being opened
    private var link: DeviceLink? = null    // open and served
    private var server: TcpServer? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        val channel = NotificationChannel(
            CHANNEL_ID, "Bridge status", NotificationManager.IMPORTANCE_LOW
        )
        getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            teardown()
            BridgeState.reset()
            stopSelf(startId)
            return START_NOT_STICKY
        }
        val newLink: DeviceLink
        val myGen: Int
        synchronized(lock) {
            latestStartId = startId
            if (link != null || pending != null) return START_NOT_STICKY // already connected/connecting

            // Started with startForegroundService(), so this must run before any
            // early exit or Android kills the app.
            ServiceCompat.startForeground(
                this, NOTIFICATION_ID, buildNotification("Connecting…"),
                ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE
            )
            val built = buildLink(intent)
            if (built == null) {
                BridgeState.update { it.copy(lastError = "no device selected") }
                stopSelf(startId)
                return START_NOT_STICKY
            }
            newLink = built
            pending = built
            myGen = generation.incrementAndGet()
            BridgeState.update {
                BridgeStatus(serviceRunning = true, linkLabel = built.label, port = DEFAULT_PORT)
            }
        }

        thread(name = "aiobd2-open") {
            try {
                newLink.open()
            } catch (e: IOException) {
                newLink.close()
                failConnect(myGen, "open failed: ${e.message}")
                return@thread
            }
            val srv = TcpServer(
                newLink, DEFAULT_PORT,
                onState = { attached ->
                    ifCurrent(myGen) {
                        BridgeState.update { it.copy(clientAttached = attached) }
                        notifyStatus()
                    }
                },
                onLinkDead = {
                    // Also fires when teardown closes the link under a client;
                    // by then this connection is no longer current.
                    ifCurrent(myGen) {
                        link?.close()
                        link = null
                        server = null
                        BridgeState.update {
                            it.copy(
                                linkUp = false, clientAttached = false,
                                lastError = "link lost — reconnect via app"
                            )
                        }
                        notifyStatus()
                    }
                },
            )
            // Start and commit under the lock, so neither teardown nor a server
            // callback can run in between.
            synchronized(lock) {
                if (generation.get() != myGen) { // superseded while opening
                    newLink.close()
                    return@thread
                }
                try {
                    srv.start()
                } catch (e: IOException) {
                    newLink.close()
                    failConnect(myGen, "listen failed: ${e.message}")
                    return@thread
                }
                link = newLink
                server = srv
                pending = null
                BridgeState.update { it.copy(linkUp = true, lastError = null) }
                notifyStatus()
            }
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        teardown()
        BridgeState.serviceStopped()
        super.onDestroy()
    }

    private fun buildLink(intent: Intent?): DeviceLink? {
        val host = intent?.getStringExtra(EXTRA_TCP_HOST)
        val tcpPort = intent?.getIntExtra(EXTRA_TCP_PORT, -1) ?: -1
        if (host != null && tcpPort > 0) return TcpDebugLink(host, tcpPort)
        val address = intent?.getStringExtra(EXTRA_BT_ADDRESS)
        if (address != null) return createBtLink(address)
        return null
    }

    private fun createBtLink(address: String): DeviceLink? {
        val adapter = getSystemService(BluetoothManager::class.java)?.adapter ?: return null
        return BtSppLink(adapter, adapter.getRemoteDevice(address))
    }

    /** Run [block] only if [gen] is still the live connection attempt. */
    private inline fun ifCurrent(gen: Int, block: () -> Unit) = synchronized(lock) {
        if (generation.get() == gen) block()
    }

    private fun failConnect(gen: Int, message: String) = ifCurrent(gen) {
        pending = null
        BridgeState.update { it.copy(lastError = message) }
        // With an id, Android ignores this if a newer start is already queued.
        stopSelf(latestStartId)
    }

    private fun teardown() {
        synchronized(lock) {
            generation.incrementAndGet()
            pending?.close() // aborts a connect in progress
            pending = null
            server?.stop()
            server = null
            link?.close()
            link = null
        }
    }

    private fun notifyStatus() {
        val s = BridgeState.status.value
        val text = when {
            !s.linkUp -> "Disconnected — reconnect via app"
            s.clientAttached -> "${s.linkLabel} ↔ client on :${s.port}"
            else -> "${s.linkLabel} — listening on :${s.port}"
        }
        getSystemService(NotificationManager::class.java)
            .notify(NOTIFICATION_ID, buildNotification(text))
    }

    private fun buildNotification(text: String) =
        NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_data_bluetooth)
            .setContentTitle(getString(R.string.app_name))
            .setContentText(text)
            .setOngoing(true)
            .build()

    companion object {
        const val DEFAULT_PORT = 35000
        const val ACTION_STOP = "dev.aiobd2.bridge.STOP"
        const val EXTRA_BT_ADDRESS = "bt_address"
        const val EXTRA_TCP_HOST = "tcp_host"
        const val EXTRA_TCP_PORT = "tcp_port"
        private const val CHANNEL_ID = "bridge"
        private const val NOTIFICATION_ID = 1
    }
}
