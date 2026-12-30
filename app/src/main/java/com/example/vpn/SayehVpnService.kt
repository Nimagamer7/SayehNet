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
import com.example.SayehApp
import com.example.data.model.VpnState
import com.example.data.parser.V2RayJsonBuilder
import com.example.util.FormatUtils
import kotlinx.coroutines.CancellationException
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
    private var startJob: Job? = null

    private var stopJob: Job? = null
    @Volatile
    private var activeSessionId: Long = 0L

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent == null) {
            if (_state.value !is VpnState.Connected && _state.value !is VpnState.Connecting) {
                stopSelf()
            }
            return START_NOT_STICKY
        }
        when (intent.action) {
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
                val mtu = 1500
                startTunnelAsync(nodeId, nodeName, host, protocol, dns, mtu)
            }
        }
        return START_NOT_STICKY
    }

    private fun startTunnelAsync(
        nodeId: Long,
        nodeName: String,
        host: String,
        protocol: String,
        dns: String,
        mtu: Int
    ) {
        createNotificationChannel()
        _state.value = VpnState.Connecting(nodeName)

        try {
            startForeground(NOTIFICATION_ID, buildNotification(nodeName, "در حال راه‌اندازی هسته Xray…"))
        } catch (_: Exception) {
            _state.value = VpnState.Error("امکان نمایش اعلان سرویس VPN وجود ندارد")
            stopSelf()
            return
        }

        val sessionId = System.nanoTime()
        activeSessionId = sessionId
        stopJob?.cancel()
        stopJob = null
        telemetryJob?.cancel()
        telemetryJob = null
        startJob?.cancel()
        startJob = scope.launch {
            try {
                // Clean up any previous session before establishing a new tunnel
                XrayCoreBridge.stopAll()
                runCatching { tunInterface?.close() }
                tunInterface = null

                if (!XrayCoreBridge.isXrayCoreBundled()) {
                    if (activeSessionId == sessionId) {
                        _state.value = VpnState.Error("هسته Xray در این بیلد وجود ندارد؛ نسخه ساخته‌شده از گیت‌هاب را نصب کنید")
                        stopForeground(STOP_FOREGROUND_REMOVE)
                        stopSelf()
                    }
                    return@launch
                }

                val app = application as SayehApp
                val config = app.repository.getConfigById(nodeId)
                    ?: error("کانفیگ انتخاب‌شده پیدا نشد")
                val settings = app.settingsRepository.settings.value

                XrayCoreBridge.ensureGeoAssets(this@SayehVpnService)
                val hasGeo = XrayCoreBridge.hasGeoFiles(this@SayehVpnService)
                val configJson = V2RayJsonBuilder.buildConfigJson(
                    config = config,
                    settings = settings,
                    hasGeoFiles = hasGeo
                )

                val primaryDns = dns.trim().takeIf { FormatUtils.isValidIpv4Address(it) } ?: "1.1.1.1"
                val fallbackDns = if (primaryDns == "8.8.8.8") "1.1.1.1" else "8.8.8.8"

                // Build real Android TUN interface routing ALL IPv4 traffic through tun0
                val builder = Builder()
                    .setSession("SayehNet • $nodeName")
                    .setMtu(mtu)
                    .addAddress("10.88.0.2", 32)
                    .addRoute("0.0.0.0", 0)
                    .addDnsServer(primaryDns)
                    .addDnsServer(fallbackDns)
                    .allowBypass()

                // Prevent Xray-core's own outbound sockets from looping into tun0
                runCatching { builder.addDisallowedApplication(packageName) }

                // Smart Route: bypass detected Iranian apps (+ manual overrides) directly outside tun0
                var smartRouteCount = 0
                if (settings.smartRouteEnabled) {
                    val bypassedPackages = SmartRouteDetector.getBypassedPackageNames(this@SayehVpnService, settings)
                    for (pkg in bypassedPackages) {
                        runCatching {
                            builder.addDisallowedApplication(pkg)
                            smartRouteCount++
                        }
                    }
                }
                lastSmartRouteCount = smartRouteCount

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    builder.setMetered(false)
                }

                val pfd = builder.establish()
                    ?: error("مجوز ایجاد رابط TUN دریافت نشد")
                if (activeSessionId != sessionId) {
                    runCatching { pfd.close() }
                    return@launch
                }
                tunInterface = pfd

                // Start real Xray-core
                val usedNativeTun = XrayCoreBridge.startXray(
                    context = this@SayehVpnService,
                    configJson = configJson,
                    tunFd = pfd.fd,
                    protectSocket = { fd -> protect(fd) },
                    onStatus = { msg -> XrayCoreBridge.recordLog(msg) }
                ).getOrElse { err ->
                    throw err
                }
                val startedGen = XrayCoreBridge.currentGeneration()
                if (activeSessionId != sessionId) {
                    XrayCoreBridge.stopAll(expectedGeneration = startedGen)
                    if (tunInterface === pfd) tunInterface = null
                    runCatching { pfd.close() }
                    return@launch
                }

                // If Xray started as SOCKS5 inbound, wait for port 10808 then bridge TUN via hev-socks5-tunnel
                if (!usedNativeTun) {
                    if (!XrayCoreBridge.isHevTunnelBundled()) {
                        error("ماژول hev-socks5-tunnel برای اتصال TUN به Xray یافت نشد")
                    }
                    if (!XrayCoreBridge.waitForLocalPort("127.0.0.1", 10808, timeoutMs = 2500L)) {
                        error("[socks5] پورت محلی 10808 هسته Xray باز نشد")
                    }
                    if (activeSessionId != sessionId) {
                        XrayCoreBridge.stopAll(expectedGeneration = startedGen)
                        if (tunInterface === pfd) tunInterface = null
                        runCatching { pfd.close() }
                        return@launch
                    }
                    XrayCoreBridge.startHevTunnel(
                        context = this@SayehVpnService,
                        tunFd = pfd.fd,
                        mtu = mtu,
                        socksPort = 10808
                    ).getOrThrow()
                }

                if (activeSessionId != sessionId) {
                    XrayCoreBridge.stopAll(expectedGeneration = startedGen)
                    if (tunInterface === pfd) tunInterface = null
                    runCatching { pfd.close() }
                    return@launch
                }

                val connectedSince = System.currentTimeMillis()
                _state.value = VpnState.Connected(
                    nodeId = nodeId,
                    nodeName = nodeName,
                    host = host,
                    protocol = protocol,
                    connectedSinceMs = connectedSince
                )
                updateNotification(
                    nodeName = nodeName,
                    subtitle = "دانلود: ${FormatUtils.formatSpeed(0)}  •  آپلود: ${FormatUtils.formatSpeed(0)}",
                    expandedText = "دانلود: ${FormatUtils.formatSpeed(0)} (${FormatUtils.formatBytes(0)})\nآپلود: ${FormatUtils.formatSpeed(0)} (${FormatUtils.formatBytes(0)})\nپروتکل: $protocol • $host",
                    connectedSinceMs = connectedSince
                )
                startTelemetryLoop(sessionId, nodeId, nodeName, host, protocol, connectedSince)
            } catch (_: CancellationException) {
                // Normal cancellation (stopped or restarted)
            } catch (e: Exception) {
                if (activeSessionId != sessionId) return@launch
                android.util.Log.e("SayehVpnService", "Tunnel start failed", XrayCoreBridge.unwrapThrowable(e))
                XrayCoreBridge.stopAll()
                runCatching { tunInterface?.close() }
                tunInterface = null
                _state.value = VpnState.Error(XrayCoreBridge.describeError("VPN", e))
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
        }
    }

    private fun startTelemetryLoop(
        sessionId: Long,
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
        val startHev = XrayCoreBridge.getHevStats()
        val startHevRx = startHev?.first ?: 0L
        val startHevTx = startHev?.second ?: 0L
        var lastTotalRx = 0L
        var lastTotalTx = 0L
        var lastNotifiedRx = -1L
        var lastNotifiedTx = -1L
        var lastNotifiedRxSpeed = -1L
        var lastNotifiedTxSpeed = -1L

        telemetryJob = scope.launch {
            while (isActive && tunInterface != null && activeSessionId == sessionId) {
                delay(1000L)
                if (activeSessionId != sessionId || tunInterface == null) break
                val uidRx = (TrafficStats.getUidRxBytes(uid).coerceAtLeast(0L) - startRx).coerceAtLeast(0L)
                val uidTx = (TrafficStats.getUidTxBytes(uid).coerceAtLeast(0L) - startTx).coerceAtLeast(0L)
                val hev = XrayCoreBridge.getHevStats()
                val hevRx = ((hev?.first ?: 0L) - startHevRx).coerceAtLeast(0L)
                val hevTx = ((hev?.second ?: 0L) - startHevTx).coerceAtLeast(0L)

                // Use TrafficStats when active; fall back to hev-socks5-tunnel counters if TrafficStats reports 0
                val totalRx = if (uidRx > 0L || uidTx > 0L) uidRx else hevRx
                val totalTx = if (uidRx > 0L || uidTx > 0L) uidTx else hevTx
                val rxSpeed = (totalRx - lastTotalRx).coerceAtLeast(0L)
                val txSpeed = (totalTx - lastTotalTx).coerceAtLeast(0L)
                lastTotalRx = totalRx
                lastTotalTx = totalTx

                if (totalRx == lastNotifiedRx && totalTx == lastNotifiedTx &&
                    rxSpeed == lastNotifiedRxSpeed && txSpeed == lastNotifiedTxSpeed
                ) {
                    continue
                }
                lastNotifiedRx = totalRx
                lastNotifiedTx = totalTx
                lastNotifiedRxSpeed = rxSpeed
                lastNotifiedTxSpeed = txSpeed

                _state.value = VpnState.Connected(
                    nodeId = nodeId,
                    nodeName = nodeName,
                    host = host,
                    protocol = protocol,
                    connectedSinceMs = connectedSince,
                    rxBytes = totalRx,
                    txBytes = totalTx,
                    rxSpeedBps = rxSpeed,
                    txSpeedBps = txSpeed
                )

                val downSpeedStr = FormatUtils.formatSpeed(rxSpeed)
                val upSpeedStr = FormatUtils.formatSpeed(txSpeed)
                val downTotalStr = FormatUtils.formatBytes(totalRx)
                val upTotalStr = FormatUtils.formatBytes(totalTx)
                updateNotification(
                    nodeName = nodeName,
                    subtitle = "دانلود: $downSpeedStr  •  آپلود: $upSpeedStr",
                    expandedText = "دانلود: $downSpeedStr  (کل: $downTotalStr)\nآپلود: $upSpeedStr  (کل: $upTotalStr)\nپروتکل: $protocol • $host",
                    connectedSinceMs = connectedSince
                )
            }
        }
    }

    private fun stopTunnel() {
        val stopSessionId = System.nanoTime()
        activeSessionId = stopSessionId
        _state.value = VpnState.Disconnecting
        startJob?.cancel()
        startJob = null
        telemetryJob?.cancel()
        telemetryJob = null
        stopJob?.cancel()
        stopJob = scope.launch {
            try {
                XrayCoreBridge.stopAll()
                runCatching { tunInterface?.close() }
                tunInterface = null
            } finally {
                if (activeSessionId == stopSessionId) {
                    _state.value = VpnState.Disconnected
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    stopSelf()
                }
            }
        }
    }

    override fun onRevoke() {
        stopTunnel()
        super.onRevoke()
    }

    override fun onDestroy() {
        activeSessionId = 0L
        startJob?.cancel()
        telemetryJob?.cancel()
        stopJob?.cancel()
        val pfdToClose = tunInterface
        tunInterface = null
        if (_state.value !is VpnState.Error) {
            _state.value = VpnState.Disconnected
        }
        val cleanupGeneration = XrayCoreBridge.currentGeneration()
        scope.cancel()
        Thread({
            XrayCoreBridge.stopAll(expectedGeneration = cleanupGeneration)
            runCatching { pfdToClose?.close() }
        }, "sayeh-vpn-cleanup").apply {
            isDaemon = true
            start()
        }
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

    private fun updateNotification(
        nodeName: String,
        subtitle: String,
        expandedText: String? = null,
        connectedSinceMs: Long? = null
    ) {
        val manager = getSystemService(NotificationManager::class.java)
        manager?.notify(NOTIFICATION_ID, buildNotification(nodeName, subtitle, expandedText, connectedSinceMs))
    }

    private fun buildNotification(
        nodeName: String,
        subtitle: String,
        expandedText: String? = null,
        connectedSinceMs: Long? = null
    ): Notification {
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

        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_vpn_notification)
            .setContentTitle("${getString(R.string.vpn_notif_title)} — $nodeName")
            .setContentText(subtitle)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setContentIntent(openPending)
            .addAction(0, getString(R.string.vpn_notif_disconnect), stopPending)

        if (!expandedText.isNullOrBlank()) {
            builder.setStyle(NotificationCompat.BigTextStyle().bigText(expandedText))
        }
        if (connectedSinceMs != null) {
            builder.setShowWhen(true)
                .setWhen(connectedSinceMs)
                .setUsesChronometer(true)
        }

        return builder.build()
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

        @Volatile
        var lastSmartRouteCount: Int = 0
            private set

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
