package com.example.data.network

import android.content.Context
import android.os.SystemClock
import com.example.data.db.ProxyConfigEntity
import com.example.data.model.AppSettings
import com.example.data.parser.V2RayJsonBuilder
import com.example.vpn.XrayCoreBridge
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.InetSocketAddress
import java.net.Socket

object LatencyTester {

    /**
     * Measures real end-to-end proxy delay (Real Delay via HTTP generate_204)
     * through Xray-core (`CoreController.measureDelay` for the active connected node,
     * or `Libv2ray.measureOutboundDelay` for any other node).
     * Returns latency in milliseconds, or -1 on timeout/failure/missing core.
     */
    suspend fun realDelayPing(
        context: Context,
        config: ProxyConfigEntity,
        settings: AppSettings,
        isActiveConnectedNode: Boolean = false,
        testUrl: String = XrayCoreBridge.DEFAULT_DELAY_TEST_URL
    ): Int = withContext(Dispatchers.IO) {
        if (config.address.isBlank() || config.port !in 1..65535) return@withContext -1
        if (!XrayCoreBridge.isXrayCoreBundled()) return@withContext -1

        if (isActiveConnectedNode) {
            val activeMs = XrayCoreBridge.measureActiveDelay(testUrl)
            if (activeMs != null) return@withContext activeMs
        }

        val delayJson = V2RayJsonBuilder.buildDelayTestJson(config, settings)
        XrayCoreBridge.measureOutboundDelay(context.applicationContext, delayJson, testUrl)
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
