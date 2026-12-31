package com.example.vpn

import android.content.Context
import android.util.Log
import java.io.File
import java.lang.reflect.InvocationTargetException
import java.lang.reflect.Proxy

/**
 * Runtime reflection bridge to the bundled Xray-core (`libv2ray.aar`) and
 * `hev-socks5-tunnel.aar` native engines bundled at build time by GitHub Actions.
 */
object XrayCoreBridge {
    private const val TAG = "XrayCoreBridge"

    private var coreController: Any? = null
    private var isTunnelRunning: Boolean = false
    private var coreInitialized: Boolean = false
    @Volatile
    private var sessionGeneration: Long = 0L
    private val recentLogs = ArrayDeque<String>()

    fun currentGeneration(): Long = sessionGeneration

    @Synchronized
    fun recordLog(msg: String) {
        val clean = msg.trim()
        if (clean.isEmpty()) return
        if (recentLogs.size >= 15) recentLogs.removeFirst()
        recentLogs.addLast(clean.take(240))
    }

    @Synchronized
    fun getRecentLogs(): List<String> = recentLogs.toList()

    @Synchronized
    private fun clearLogs() {
        recentLogs.clear()
    }

    fun unwrapThrowable(t: Throwable): Throwable {
        var current: Throwable = t
        var depth = 0
        while (depth < 8 && current is InvocationTargetException && current.targetException != null) {
            current = current.targetException
            depth++
        }
        return current
    }

    fun describeError(step: String, t: Throwable): String {
        val root = unwrapThrowable(t)
        val msg = root.message?.takeIf { it.isNotBlank() }
            ?: root.localizedMessage?.takeIf { it.isNotBlank() }
            ?: root.javaClass.simpleName
        return "[$step] $msg"
    }

    fun isXrayCoreBundled(): Boolean {
        return runCatching {
            Class.forName("libv2ray.Libv2ray")
            true
        }.getOrDefault(false)
    }

    fun getXrayCoreVersion(): String? {
        return runCatching {
            val libClass = Class.forName("libv2ray.Libv2ray")
            val method = libClass.methods.firstOrNull {
                it.name == "checkVersionX" && it.parameterCount == 0
            } ?: return null
            (method.invoke(null) as? String)?.trim()?.takeIf { it.isNotEmpty() }
        }.getOrNull()
    }

    private fun findHevTProxyClass(): Class<*>? {
        val candidates = listOf(
            "hev.htproxy.TProxyService",
            "hev.socks5.tunnel.TProxyService"
        )
        for (name in candidates) {
            val found = runCatching { Class.forName(name) }.getOrNull()
            if (found != null) return found
        }
        return null
    }

    fun isHevTunnelBundled(): Boolean = findHevTProxyClass() != null

    private const val GEO_MARKER_FILE = "geo_source.marker"
    private const val GEO_SOURCE_ID = "chocolate4u-iran-v1"

    fun ensureGeoAssets(context: Context) {
        val assetNames = listOf("geoip.dat", "geosite.dat")
        val existingAssets = runCatching { context.assets.list("")?.toSet().orEmpty() }.getOrDefault(emptySet())
        val markerFile = File(context.filesDir, GEO_MARKER_FILE)
        val markerMatches = runCatching { markerFile.exists() && markerFile.readText().trim() == GEO_SOURCE_ID }.getOrDefault(false)
        var allCopied = assetNames.all { existingAssets.contains(it) }

        for (name in assetNames) {
            if (!existingAssets.contains(name)) continue
            val outFile = File(context.filesDir, name)
            val tmpFile = File(context.filesDir, "$name.tmp")
            val needsCopy = !markerMatches || !outFile.exists() || outFile.length() < 10_000L
            if (needsCopy) {
                runCatching {
                    context.assets.open(name).use { input ->
                        tmpFile.outputStream().use { output -> input.copyTo(output) }
                    }
                    check(tmpFile.length() >= 10_000L) { "Copied asset $name too small" }
                    if (!tmpFile.renameTo(outFile)) {
                        tmpFile.copyTo(outFile, overwrite = true)
                        tmpFile.delete()
                    }
                }.onFailure {
                    allCopied = false
                    runCatching { tmpFile.delete() }
                    Log.w(TAG, "Failed copying asset $name: ${it.message}")
                }
            }
        }
        if (allCopied && !markerMatches) {
            runCatching { markerFile.writeText(GEO_SOURCE_ID) }
        }
    }

    fun hasGeoFiles(context: Context): Boolean {
        val geoip = File(context.filesDir, "geoip.dat")
        val geosite = File(context.filesDir, "geosite.dat")
        val markerFile = File(context.filesDir, GEO_MARKER_FILE)
        val markerOk = runCatching { markerFile.exists() && markerFile.readText().trim() == GEO_SOURCE_ID }.getOrDefault(false)
        return markerOk && geoip.exists() && geoip.length() > 10_000L && geosite.exists() && geosite.length() > 10_000L
    }

    @Synchronized
    fun startXray(
        context: Context,
        configJson: String,
        tunFd: Int,
        protectSocket: (Int) -> Boolean = { true },
        onStatus: (String) -> Unit
    ): Result<Boolean> {
        return runCatching {
            ensureGeoAssets(context)
            val libClass = try {
                Class.forName("libv2ray.Libv2ray")
            } catch (t: Throwable) {
                error(describeError("loadLibv2ray", t))
            }
            val callbackClass = try {
                Class.forName("libv2ray.CoreCallbackHandler")
            } catch (t: Throwable) {
                error(describeError("loadCallback", t))
            }

            ensureCoreEnv(context, libClass)

            val callbackProxy = Proxy.newProxyInstance(
                callbackClass.classLoader,
                arrayOf(callbackClass)
            ) { proxy, method, args ->
                when (method.name) {
                    "startup", "shutdown" -> 0L
                    "onEmitStatus" -> {
                        if (args != null && args.size >= 2) {
                            val msg = args[1]?.toString().orEmpty()
                            if (msg.isNotBlank()) {
                                recordLog(msg)
                                onStatus(msg)
                            }
                        }
                        0L
                    }
                    "prepare" -> 0L
                    "protect" -> {
                        val fd = (args?.firstOrNull() as? Number)?.toInt() ?: -1
                        if (fd >= 0) runCatching { protectSocket(fd) }.getOrDefault(false) else true
                    }
                    "hashCode" -> System.identityHashCode(proxy)
                    "equals" -> proxy === args?.firstOrNull()
                    "toString" -> "SayehCoreCallbackHandler"
                    else -> null
                }
            }

            stopAll()
            clearLogs()
            sessionGeneration += 1L

            val controller = try {
                val newControllerMethod = libClass.methods.firstOrNull {
                    it.name == "newCoreController" && it.parameterCount == 1
                } ?: error("newCoreController not found")
                newControllerMethod.invoke(null, callbackProxy)
                    ?: error("newCoreController returned null")
            } catch (t: Throwable) {
                error(describeError("newCoreController", t))
            }
            coreController = controller

            val startOneArg = controller.javaClass.methods.firstOrNull {
                it.name == "startLoop" && it.parameterCount == 1
            }
            val startTwoArg = controller.javaClass.methods.firstOrNull {
                it.name == "startLoop" && it.parameterCount == 2
            }

            // Always prefer hev-socks5-tunnel when bundled because our Xray configJson
            // provides socks/http inbounds (not a native Xray "tun" inbound).
            // AndroidLibXrayLite v26 only exposes startLoop(String, int), so previously
            // calling it with tunFd caused Xray to silently skip hev-socks5-tunnel!
            val hevAvailable = isHevTunnelBundled()
            val usedNativeTun = try {
                when {
                    hevAvailable -> {
                        when {
                            startOneArg != null -> startOneArg.invoke(controller, configJson)
                            startTwoArg != null -> startTwoArg.invoke(controller, configJson, 0)
                            else -> {
                                val sigs = controller.javaClass.methods
                                    .filter { it.name.contains("start", ignoreCase = true) }
                                    .joinToString { "${it.name}(${it.parameterCount})" }
                                error("startLoop not found. Available: $sigs")
                            }
                        }
                        false
                    }
                    startOneArg != null -> {
                        startOneArg.invoke(controller, configJson)
                        false
                    }
                    startTwoArg != null && tunFd >= 0 -> {
                        startTwoArg.invoke(controller, configJson, tunFd)
                        true
                    }
                    else -> {
                        val sigs = controller.javaClass.methods
                            .filter { it.name.contains("start", ignoreCase = true) }
                            .joinToString { "${it.name}(${it.parameterCount})" }
                        error("startLoop not found. Available: $sigs")
                    }
                }
            } catch (t: Throwable) {
                error(describeError("startLoop", t))
            }

            val isRunningMethod = controller.javaClass.methods.firstOrNull {
                it.name == "getIsRunning" && it.parameterCount == 0
            }
            if (isRunningMethod != null) {
                val running = runCatching { (isRunningMethod.invoke(controller) as? Boolean) ?: true }.getOrDefault(true)
                if (!running) error("[startLoop] هسته Xray متوقف ماند (کانفیگ نامعتبر است)")
            }

            usedNativeTun
        }
    }

    fun waitForLocalPort(host: String = "127.0.0.1", port: Int = 10808, timeoutMs: Long = 2500L): Boolean {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            val ok = runCatching {
                java.net.Socket().use { socket ->
                    socket.connect(java.net.InetSocketAddress(host, port), 200)
                }
                true
            }.getOrDefault(false)
            if (ok) return true
            runCatching { Thread.sleep(100L) }
        }
        return false
    }

    @Synchronized
    fun startHevTunnel(
        context: Context,
        tunFd: Int,
        mtu: Int,
        socksPort: Int = 10808
    ): Result<Unit> {
        return runCatching {
            val tProxyClass = findHevTProxyClass()
                ?: error("[hevTunnel] کلاس TProxyService پیدا نشد")

            val ymlFile = File(context.filesDir, "hev-tunnel.yml")
            val logFile = File(context.filesDir, "hev-tunnel.log")
            runCatching { logFile.writeText("") }
            val escapedLogPath = logFile.absolutePath.replace("'", "''")
            val yaml = """
                tunnel:
                  mtu: $mtu
                  ipv4: 10.88.0.2
                socks5:
                  port: $socksPort
                  address: 127.0.0.1
                  udp: 'udp'
                misc:
                  task-stack-size: 86016
                  connect-timeout: 10000
                  tcp-read-write-timeout: 300000
                  udp-read-write-timeout: 60000
                  log-file: '$escapedLogPath'
                  log-level: warn
            """.trimIndent()
            ymlFile.writeText(yaml)

            try {
                val startMethod = (tProxyClass.methods + tProxyClass.declaredMethods).firstOrNull {
                    it.name == "TProxyStartService" && it.parameterCount == 2
                } ?: error("TProxyStartService(String, int) not found")
                startMethod.isAccessible = true
                val result = startMethod.invoke(null, ymlFile.absolutePath, tunFd)
                if (result is Boolean && !result) {
                    error("TProxyStartService returned false")
                }
                if (result is Number && result.toInt() != 0) {
                    error("TProxyStartService returned code ${result.toInt()}")
                }
                isTunnelRunning = true

                // Verify the native tunnel thread stayed alive briefly
                val isRunningMethod = (tProxyClass.methods + tProxyClass.declaredMethods).firstOrNull {
                    it.name == "TProxyIsRunning" && it.parameterCount == 0
                }
                if (isRunningMethod != null) {
                    isRunningMethod.isAccessible = true
                    runCatching { Thread.sleep(150L) }
                    val alive = runCatching { isRunningMethod.invoke(null) as? Boolean }.getOrNull()
                    if (alive == false) {
                        isTunnelRunning = false
                        error("TProxyIsRunning returned false right after start")
                    }
                }
            } catch (t: Throwable) {
                error(describeError("TProxyStartService", t))
            }
        }
    }

    /**
     * Returns Pair(rxBytes/download, txBytes/upload) from hev-socks5-tunnel, or null if unavailable.
     * In hev_socks5_tunnel_stats: [0]=txPackets, [1]=txBytes (tunnel->kernel = download),
     * [2]=rxPackets, [3]=rxBytes (kernel->tunnel = upload).
     */
    fun getHevStats(): Pair<Long, Long>? {
        if (!isTunnelRunning) return null
        val tProxyClass = findHevTProxyClass() ?: return null
        return runCatching {
            val statsMethod = (tProxyClass.methods + tProxyClass.declaredMethods).firstOrNull {
                it.name == "TProxyGetStats" && it.parameterCount == 0
            } ?: return null
            statsMethod.isAccessible = true
            val arr = statsMethod.invoke(null) as? LongArray ?: return null
            if (arr.size >= 4) Pair(arr[1].coerceAtLeast(0L), arr[3].coerceAtLeast(0L)) else null
        }.getOrNull()
    }

    fun isXrayAlive(): Boolean {
        val controller = coreController ?: return false
        return runCatching {
            val m = controller.javaClass.methods.firstOrNull {
                it.name == "getIsRunning" && it.parameterCount == 0
            } ?: return true
            (m.invoke(controller) as? Boolean) ?: false
        }.getOrDefault(false)
    }

    fun isHevAlive(): Boolean {
        if (!isTunnelRunning) return false
        val tProxyClass = findHevTProxyClass() ?: return false
        return runCatching {
            val m = (tProxyClass.methods + tProxyClass.declaredMethods).firstOrNull {
                it.name == "TProxyIsRunning" && it.parameterCount == 0
            } ?: return true
            m.isAccessible = true
            (m.invoke(null) as? Boolean) ?: false
        }.getOrDefault(false)
    }

    fun getHevLogTail(context: Context, maxLines: Int = 10): List<String> {
        val logFile = File(context.filesDir, "hev-tunnel.log")
        if (!logFile.exists() || logFile.length() == 0L) return emptyList()
        return runCatching {
            val lines = logFile.readLines().map { it.trim() }.filter { it.isNotEmpty() }
            lines.takeLast(maxLines).map { it.take(240) }
        }.getOrDefault(emptyList())
    }

    /**
     * Tests real end-to-end internet connectivity directly through Xray's local HTTP proxy
     * (bypasses TUN since Sayeh Net is in disallowedApplications).
     */
    fun testLocalHttpProxy(proxyPort: Int = 10809, timeoutMs: Int = 7000): Pair<Boolean, String> {
        val startedAt = System.currentTimeMillis()
        var conn: java.net.HttpURLConnection? = null
        return try {
            val proxy = java.net.Proxy(
                java.net.Proxy.Type.HTTP,
                java.net.InetSocketAddress("127.0.0.1", proxyPort)
            )
            val url = java.net.URL("https://www.gstatic.com/generate_204")
            conn = (url.openConnection(proxy) as java.net.HttpURLConnection).apply {
                connectTimeout = timeoutMs
                readTimeout = timeoutMs
                instanceFollowRedirects = false
                requestMethod = "GET"
            }
            val code = conn.responseCode
            val elapsed = (System.currentTimeMillis() - startedAt).coerceAtLeast(1L)
            if (code in 200..399) {
                true to "HTTP $code (${elapsed} ms)"
            } else {
                false to "HTTP $code (${elapsed} ms)"
            }
        } catch (t: Throwable) {
            val root = unwrapThrowable(t)
            false to "${root.javaClass.simpleName}: ${root.message ?: "unknown"}"
        } finally {
            runCatching { conn?.disconnect() }
        }
    }

    const val DEFAULT_DELAY_TEST_URL = "https://www.gstatic.com/generate_204"

    data class DelayTestResult(
        val latencyMs: Int,
        val error: String? = null
    )

    @Synchronized
    private fun ensureCoreEnv(context: Context, libClass: Class<*>) {
        if (coreInitialized) return
        try {
            val initMethod = (libClass.methods + libClass.declaredMethods).firstOrNull {
                it.name.equals("initCoreEnv", ignoreCase = true) && it.parameterCount == 2
            }
            if (initMethod != null) {
                initMethod.isAccessible = true
                initMethod.invoke(null, context.filesDir.absolutePath, "")
            }
            coreInitialized = true
        } catch (t: Throwable) {
            Log.w(TAG, describeError("initCoreEnv", t))
        }
    }

    /**
     * Measures Real Delay (HTTP RTT through the currently running Xray instance).
     * Returns null only when controller/core/method is unavailable so callers can fall back.
     */
    fun measureActiveDelay(testUrl: String = DEFAULT_DELAY_TEST_URL): DelayTestResult? {
        val controller = coreController ?: return null
        if (!isXrayAlive()) return null
        val method = (controller.javaClass.methods + controller.javaClass.declaredMethods).firstOrNull {
            it.name.equals("measureDelay", ignoreCase = true) && it.parameterCount == 1
        } ?: return null
        return try {
            method.isAccessible = true
            val raw = (method.invoke(controller, testUrl) as? Number)?.toLong() ?: -1L
            if (raw > 0L) {
                DelayTestResult(raw.coerceAtMost(Int.MAX_VALUE.toLong()).toInt())
            } else {
                DelayTestResult(-1, "measureDelay returned $raw")
            }
        } catch (t: Throwable) {
            val msg = describeError("measureDelay", t)
            Log.w(TAG, msg)
            recordLog("RealDelay active: $msg")
            DelayTestResult(-1, msg)
        }
    }

    /**
     * Measures Real Delay for any standalone outbound config via `Libv2ray.measureOutboundDelay`.
     * Runs without holding the XrayCoreBridge monitor so multiple configs can be probed concurrently.
     */
    fun measureOutboundDelay(
        context: Context,
        configJson: String,
        testUrl: String = DEFAULT_DELAY_TEST_URL
    ): DelayTestResult {
        return try {
            val libClass = Class.forName("libv2ray.Libv2ray")
            ensureCoreEnv(context, libClass)
            val method = (libClass.methods + libClass.declaredMethods).firstOrNull {
                it.name.equals("measureOutboundDelay", ignoreCase = true) && it.parameterCount == 2
            }
            if (method == null) {
                val available = (libClass.methods + libClass.declaredMethods)
                    .filter {
                        it.name.contains("measure", ignoreCase = true) ||
                            it.name.contains("delay", ignoreCase = true)
                    }
                    .map { "${it.name}(${it.parameterCount})" }
                    .distinct()
                    .joinToString()
                val msg = "measureOutboundDelay not found (available: $available)"
                recordLog("RealDelay: $msg")
                return DelayTestResult(-1, msg)
            }
            method.isAccessible = true
            val raw = (method.invoke(null, configJson, testUrl) as? Number)?.toLong() ?: -1L
            if (raw > 0L) {
                DelayTestResult(raw.coerceAtMost(Int.MAX_VALUE.toLong()).toInt())
            } else {
                val msg = "measureOutboundDelay returned $raw"
                recordLog("RealDelay: $msg")
                DelayTestResult(-1, msg)
            }
        } catch (t: Throwable) {
            val msg = describeError("measureOutboundDelay", t)
            Log.w(TAG, msg)
            recordLog("RealDelay: $msg")
            DelayTestResult(-1, msg)
        }
    }

    @Synchronized
    fun stopAll(expectedGeneration: Long? = null) {
        if (expectedGeneration != null && expectedGeneration != sessionGeneration) {
            return
        }
        if (isTunnelRunning) {
            runCatching {
                val tProxyClass = findHevTProxyClass()
                if (tProxyClass != null) {
                    val stopMethod = (tProxyClass.methods + tProxyClass.declaredMethods).firstOrNull {
                        it.name == "TProxyStopService" && it.parameterCount == 0
                    }
                    stopMethod?.isAccessible = true
                    stopMethod?.invoke(null)
                }
            }.onFailure {
                Log.w(TAG, describeError("TProxyStopService", it))
            }
            isTunnelRunning = false
        }

        coreController?.let { controller ->
            runCatching {
                val stopMethod = controller.javaClass.methods.firstOrNull {
                    it.name == "stopLoop" && it.parameterCount == 0
                }
                stopMethod?.invoke(controller)
            }.onFailure {
                Log.w(TAG, describeError("stopLoop", it))
            }
        }
        coreController = null
    }
}
