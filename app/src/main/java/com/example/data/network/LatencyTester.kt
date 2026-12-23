package com.example.data.network

import android.os.SystemClock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.InetSocketAddress
import java.net.Socket

object LatencyTester {

    /**
     * Measures real TCP handshake latency to [host]:[port].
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
