package com.example.data.network

import android.content.Context
import android.os.SystemClock
import com.example.data.db.ProxyConfigEntity
import com.example.data.model.AppSettings
import com.example.data.parser.V2RayJsonBuilder
import com.example.util.FormatUtils
import com.example.vpn.XrayCoreBridge
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket

object LatencyTester {

    /**
     * Measures real end-to-end proxy delay (Real Delay via HTTP generate_204)
     * through Xray-core (`CoreController.measureDelay` for the active connected node,
     * or `Libv2ray.measureOutboundDelay` for any other node).
     */
    suspend fun realDelayPing(
        context: Context,
        config: ProxyConfigEntity,
        settings: AppSettings,
        isActiveConnectedNode: Boolean = false,
        testUrl: String = XrayCoreBridge.DEFAULT_DELAY_TEST_URL
    ): XrayCoreBridge.DelayTestResult = withContext(Dispatchers.IO) {
        val rawAddr = config.address.trim()
        if (rawAddr.isBlank() || config.port !in 1..65535) {
            return@withContext XrayCoreBridge.DelayTestResult(-1, "آدرس یا پورت سرور نامعتبر است")
        }
        if (!XrayCoreBridge.isXrayCoreBundled()) {
            return@withContext XrayCoreBridge.DelayTestResult(-1, "هسته Xray نصب نیست")
        }

        if (isActiveConnectedNode) {
            val activeResult = XrayCoreBridge.measureActiveDelay(testUrl)
            if (activeResult != null) return@withContext activeResult
        }

        // Pre-resolve domains using Android's native system DNS (bypasses blocked UDP 1.1.1.1:53).
        val resolvedIp = if (!FormatUtils.isValidIpAddress(rawAddr)) {
            resolveBestIp(rawAddr)
        } else null

        val delayJson = V2RayJsonBuilder.buildDelayTestJson(config, settings, resolvedAddress = resolvedIp)
        XrayCoreBridge.measureOutboundDelay(context.applicationContext, delayJson, testUrl)
    }

    private fun resolveBestIp(host: String): String? {
        return runCatching {
            val all = InetAddress.getAllByName(host)
            val v4 = all.firstOrNull { it is Inet4Address }?.hostAddress
            v4 ?: all.firstOrNull()?.hostAddress
        }.getOrNull()
    }

    /**
     * Measures TCP handshake latency directly to [host]:[port].
     * Returns latency in milliseconds, or -1 on timeout/failure.
     */
    suspend fun tcpPing(host: String, port: Int, timeoutMs: Int = 3000): Int = withContext(Dispatchers.IO) {
        if (host.isBlank() || port !in 1..65535) return@withContext -1
        var socket: Socket? = null
        try {
            socket = Socket()
            socket.tcpNoDelay = true
            val start = SystemClock.elapsedRealtime()
            socket.connect(InetSocketAddress(host, port), timeoutMs.coerceIn(500, 10000))
            val elapsed = (SystemClock.elapsedRealtime() - start).toInt()
            elapsed.coerceAtLeast(1)
        } catch (_: Exception) {
            -1
        } finally {
            runCatching { socket?.close() }
        }
    }
}
