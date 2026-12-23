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

    fun ensureGeoAssets(context: Context) {
        val assetNames = listOf("geoip.dat", "geosite.dat")
        val existingAssets = runCatching { context.assets.list("")?.toSet().orEmpty() }.getOrDefault(emptySet())
        for (name in assetNames) {
            if (!existingAssets.contains(name)) continue
            val outFile = File(context.filesDir, name)
            if (!outFile.exists() || outFile.length() == 0L) {
                runCatching {
                    context.assets.open(name).use { input ->
                        outFile.outputStream().use { output -> input.copyTo(output) }
                    }
                }.onFailure {
                    Log.w(TAG, "Failed copying asset $name: ${it.message}")
                }
            }
        }
    }

    fun hasGeoFiles(context: Context): Boolean {
        val geoip = File(context.filesDir, "geoip.dat")
        val geosite = File(context.filesDir, "geosite.dat")
        return geoip.exists() && geoip.length() > 1000L && geosite.exists() && geosite.length() > 1000L
    }

    @Synchronized
    fun startXray(
        context: Context,
        configJson: String,
        tunFd: Int,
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

            if (!coreInitialized) {
                try {
                    val initMethod = libClass.methods.firstOrNull { it.name == "initCoreEnv" && it.parameterCount == 2 }
                    initMethod?.invoke(null, context.filesDir.absolutePath, "")
                } catch (t: Throwable) {
                    Log.w(TAG, describeError("initCoreEnv", t))
                }
                coreInitialized = true
            }

            val callbackProxy = Proxy.newProxyInstance(
                callbackClass.classLoader,
                arrayOf(callbackClass)
            ) { proxy, method, args ->
                when (method.name) {
                    "startup", "shutdown" -> 0L
                    "onEmitStatus" -> {
                        if (args != null && args.size >= 2) {
                            val msg = args[1]?.toString().orEmpty()
                            if (msg.isNotBlank()) onStatus(msg)
                        }
                        0L
                    }
                    "prepare" -> 0L
                    "protect" -> true
                    "hashCode" -> System.identityHashCode(proxy)
                    "equals" -> proxy === args?.firstOrNull()
                    "toString" -> "SayehCoreCallbackHandler"
                    else -> null
                }
            }

            stopAll()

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

            val usedNativeTun = try {
                when {
                    isHevTunnelBundled() && startOneArg != null -> {
                        startOneArg.invoke(controller, configJson)
                        false
                    }
                    startTwoArg != null && tunFd >= 0 -> {
                        startTwoArg.invoke(controller, configJson, tunFd)
                        true
                    }
                    startOneArg != null -> {
                        startOneArg.invoke(controller, configJson)
                        false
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
            val yaml = """
                tunnel:
                  mtu: $mtu
                  ipv4: 10.88.0.2
                socks5:
                  port: $socksPort
                  address: '127.0.0.1'
                  udp: 'udp'
                misc:
                  task-stack-size: 81920
                  connect-timeout: 10000
                  tcp-read-write-timeout: 300000
                  udp-read-write-timeout: 60000
                  log-level: warn
            """.trimIndent()
            ymlFile.writeText(yaml)

            try {
                val startMethod = (tProxyClass.methods + tProxyClass.declaredMethods).firstOrNull {
                    it.name == "TProxyStartService" && it.parameterCount == 2
                } ?: error("TProxyStartService(String, int) not found")
                startMethod.isAccessible = true
                startMethod.invoke(null, ymlFile.absolutePath, tunFd)
                isTunnelRunning = true
            } catch (t: Throwable) {
                error(describeError("TProxyStartService", t))
            }
        }
    }

    @Synchronized
    fun stopAll() {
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
