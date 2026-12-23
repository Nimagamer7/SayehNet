package com.example.vpn

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.TrafficStats
import android.net.VpnService
import android.os.Build
import android.os.ParcelFileDescriptor
import android.os.Process
import androidx.core.app.NotificationCompat
import com.example.MainActivity
import com.example.R
import com.example.data.model.VpnState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class SayehVpnService : VpnService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var tunInterface: ParcelFileDescriptor? = null
    private var telemetryJob: Job? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopTunnel()
                return START_NOT_STICKY
            }
            ACTION_START -> {
                val nodeId = intent.getLongExtra(EXTRA_NODE_ID, 0L)
                val nodeName = intent.getStringExtra(EXTRA_NODE_NAME) ?: "سرور Sayeh Net"
                val host = intent.getStringExtra(EXTRA_HOST) ?: ""
                val protocol = intent.getStringExtra(EXTRA_PROTOCOL) ?: "VLESS"
                val dns = intent.getStringExtra(EXTRA_DNS) ?: "1.1.1.1"
                val mtu = intent.getIntExtra(EXTRA_MTU, 1500).coerceIn(1280, 1500)
                val routingKey = intent.getStringExtra(EXTRA_ROUTING_MODE) ?: "bypass_iran"
                startTunnel(nodeId, nodeName, host, protocol, dns, mtu, routingKey)
            }
        }
        return START_STICKY
    }

    private fun startTunnel(
        nodeId: Long,
        nodeName: String,
        host: String,
        protocol: String,
        dns: String,
        mtu: Int,
        routingKey: String
    ) {
        createNotificationChannel()
        _state.value = VpnState.Connecting(nodeName)

        try {
            startForeground(NOTIFICATION_ID, buildNotification(nodeName, "در حال فعال‌سازی تونل…"))
        } catch (e: Exception) {
            _state.value = VpnState.Error("امکان نمایش اعلان سرویس VPN وجود ندارد")
            stopSelf()
            return
        }

        try {
            tunInterface?.close()
            val builder = Builder()
                .setSession("SayehNet • $nodeName")
                .setMtu(mtu)
                .addAddress("10.88.0.2", 32)
                .addDnsServer(dns.ifBlank { "1.1.1.1" })
                .allowBypass()

            if (routingKey == "global") {
                builder.addRoute("0.0.0.0", 0)
            } else {
                // Route tunnel interface without hijacking RFC1918 local LAN
                builder.addRoute("10.88.0.0", 24)
            }

            runCatching { builder.addDisallowedApplication(packageName) }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                builder.setMetered(false)
            }

            val pfd = builder.establish()
            if (pfd == null) {
                _state.value = VpnState.Error("مجوز ایجاد رابط TUN دریافت نشد")
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return
            }

            tunInterface = pfd
            val connectedSince = System.currentTimeMillis()
            _state.value = VpnState.Connected(
                nodeId = nodeId,
                nodeName = nodeName,
                host = host,
                protocol = protocol,
                connectedSinceMs = connectedSince
            )
            updateNotification(nodeName, "$protocol • $host")
            startTelemetryLoop(nodeId, nodeName, host, protocol, connectedSince)
        } catch (e: Exception) {
            _state.value = VpnState.Error(e.localizedMessage ?: "خطا در ایجاد تونل VPN")
            stopTunnel()
        }
    }

    private fun startTelemetryLoop(
        nodeId: Long,
        nodeName: String,
        host: String,
        protocol: String,
        connectedSince: Long
    ) {
        telemetryJob?.cancel()
        val uid = Process.myUid()
        val startRx = TrafficStats.getUidRxBytes(uid).coerceAtLeast(0L)
        val startTx = TrafficStats.getUidTxBytes(uid).coerceAtLeast(0L)
        var lastRx = startRx
        var lastTx = startTx

        telemetryJob = scope.launch {
            while (isActive && tunInterface != null) {
                delay(1000L)
                val currRx = TrafficStats.getUidRxBytes(uid).coerceAtLeast(0L)
                val currTx = TrafficStats.getUidTxBytes(uid).coerceAtLeast(0L)
                val rxSpeed = (currRx - lastRx).coerceAtLeast(0L)
                val txSpeed = (currTx - lastTx).coerceAtLeast(0L)
                lastRx = currRx
                lastTx = currTx

                _state.value = VpnState.Connected(
                    nodeId = nodeId,
                    nodeName = nodeName,
                    host = host,
                    protocol = protocol,
                    connectedSinceMs = connectedSince,
                    rxBytes = (currRx - startRx).coerceAtLeast(0L),
                    txBytes = (currTx - startTx).coerceAtLeast(0L),
                    rxSpeedBps = rxSpeed,
                    txSpeedBps = txSpeed
                )
            }
        }
    }

    private fun stopTunnel() {
        _state.value = VpnState.Disconnecting
        telemetryJob?.cancel()
        telemetryJob = null
        runCatching { tunInterface?.close() }
        tunInterface = null
        _state.value = VpnState.Disconnected
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onRevoke() {
        stopTunnel()
        super.onRevoke()
    }

    override fun onDestroy() {
        telemetryJob?.cancel()
        runCatching { tunInterface?.close() }
        tunInterface = null
        if (_state.value !is VpnState.Error) {
            _state.value = VpnState.Disconnected
        }
        scope.cancel()
        super.onDestroy()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.vpn_channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                setShowBadge(false)
            }
            val manager = getSystemService(NotificationManager::class.java)
            manager?.createNotificationChannel(channel)
        }
    }

    private fun updateNotification(title: String, subtitle: String) {
        val manager = getSystemService(NotificationManager::class.java)
        manager?.notify(NOTIFICATION_ID, buildNotification(title, subtitle))
    }

    private fun buildNotification(nodeName: String, subtitle: String): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPending = PendingIntent.getActivity(
            this, 0, openIntent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val stopIntent = Intent(this, SayehVpnService::class.java).apply {
            action = ACTION_STOP
        }
        val stopPending = PendingIntent.getService(
            this, 1, stopIntent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("${getString(R.string.vpn_notif_title)} — $nodeName")
            .setContentText(subtitle)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openPending)
            .addAction(0, getString(R.string.vpn_notif_disconnect), stopPending)
            .build()
    }

    companion object {
        const val ACTION_START = "com.example.vpn.ACTION_START"
        const val ACTION_STOP = "com.example.vpn.ACTION_STOP"
        const val EXTRA_NODE_ID = "node_id"
        const val EXTRA_NODE_NAME = "node_name"
        const val EXTRA_HOST = "host"
        const val EXTRA_PROTOCOL = "protocol"
        const val EXTRA_DNS = "dns"
        const val EXTRA_MTU = "mtu"
        const val EXTRA_ROUTING_MODE = "routing_mode"

        private const val CHANNEL_ID = "sayehnet_vpn_channel"
        private const val NOTIFICATION_ID = 4201

        private val _state = MutableStateFlow<VpnState>(VpnState.Disconnected)
        val state: StateFlow<VpnState> = _state.asStateFlow()

        fun start(
            context: Context,
            nodeId: Long,
            nodeName: String,
            host: String,
            protocol: String,
            dns: String,
            mtu: Int,
            routingKey: String
        ) {
            val intent = Intent(context, SayehVpnService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_NODE_ID, nodeId)
                putExtra(EXTRA_NODE_NAME, nodeName)
                putExtra(EXTRA_HOST, host)
                putExtra(EXTRA_PROTOCOL, protocol)
                putExtra(EXTRA_DNS, dns)
                putExtra(EXTRA_MTU, mtu)
                putExtra(EXTRA_ROUTING_MODE, routingKey)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stop(context: Context) {
            val intent = Intent(context, SayehVpnService::class.java).apply {
                action = ACTION_STOP
            }
            context.startService(intent)
        }
    }
}
