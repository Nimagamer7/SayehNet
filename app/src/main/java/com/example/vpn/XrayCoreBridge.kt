package com.example.vpn

import android.content.Context
import android.util.Log
import java.io.File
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

    fun isXrayCoreBundled(): Boolean {
        return runCatching {
            Class.forName("libv2ray.Libv2ray")
            true
        }.getOrDefault(false)
    }

    fun isHevTunnelBundled(): Boolean {
        return runCatching {
            Class.forName("hev.htproxy.TProxyService")
            true
        }.getOrDefault(false)
    }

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
            val libClass = Class.forName("libv2ray.Libv2ray")
            val callbackClass = Class.forName("libv2ray.CoreCallbackHandler")

            if (!coreInitialized) {
                runCatching {
                    val initMethod = libClass.methods.firstOrNull { it.name == "initCoreEnv" && it.parameterCount == 2 }
                    initMethod?.invoke(null, context.filesDir.absolutePath, "")
                }.onFailure {
                    Log.w(TAG, "initCoreEnv skipped: ${it.message}")
                }
                coreInitialized = true
            }

            // Create callback handler via dynamic Proxy
            val callbackProxy = Proxy.newProxyInstance(
                callbackClass.classLoader,
                arrayOf(callbackClass)
            ) { _, method, args ->
                when (method.name) {
                    "startup", "shutdown", "onEmitStatus" -> {
                        if (method.name == "onEmitStatus" && args != null && args.size >= 2) {
                            val msg = args[1]?.toString().orEmpty()
                            if (msg.isNotBlank()) onStatus(msg)
                        }
                        0L
                    }
                    "prepare" -> 0L
                    "protect" -> true
                    "hashCode" -> System.identityHashCode(callbackClass)
                    "equals" -> false
                    "toString" -> "SayehCoreCallbackHandler"
                    else -> null
                }
            }

            stopAll()

            val newControllerMethod = libClass.methods.firstOrNull {
                it.name == "newCoreController" && it.parameterCount == 1
            } ?: error("متد newCoreController در libv2ray یافت نشد")

            val controller = newControllerMethod.invoke(null, callbackProxy)
                ?: error("ساخت کنترلر Xray ناموفق بود")
            coreController = controller

            // Try 1-arg startLoop(configJson) first (for modern AndroidLibXrayLite + hev-socks5-tunnel)
            val startOneArg = controller.javaClass.methods.firstOrNull {
                it.name == "startLoop" && it.parameterCount == 1
            }
            val startTwoArg = controller.javaClass.methods.firstOrNull {
                it.name == "startLoop" && it.parameterCount == 2
            }

            val usedNativeTun = when {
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
                else -> error("متد startLoop در libv2ray یافت نشد")
            }

            // Confirm core actually started
            val isRunningMethod = controller.javaClass.methods.firstOrNull {
                it.name == "getIsRunning" && it.parameterCount == 0
            }
            if (isRunningMethod != null) {
                val running = (isRunningMethod.invoke(controller) as? Boolean) ?: true
                if (!running) error("هسته Xray اجرا نشد (کانفیگ را بررسی کنید)")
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
            val tProxyClass = Class.forName("hev.htproxy.TProxyService")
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

            val startMethod = tProxyClass.methods.firstOrNull {
                it.name == "TProxyStartService" && it.parameterCount == 2
            } ?: tProxyClass.declaredMethods.firstOrNull {
                it.name == "TProxyStartService" && it.parameterCount == 2
            } ?: error("متد TProxyStartService یافت نشد")
            startMethod.isAccessible = true
            startMethod.invoke(null, ymlFile.absolutePath, tunFd)
            isTunnelRunning = true
        }
    }

    @Synchronized
    fun stopAll() {
        if (isTunnelRunning) {
            runCatching {
                val tProxyClass = Class.forName("hev.htproxy.TProxyService")
                val stopMethod = tProxyClass.methods.firstOrNull {
                    it.name == "TProxyStopService" && it.parameterCount == 0
                } ?: tProxyClass.declaredMethods.firstOrNull {
                    it.name == "TProxyStopService" && it.parameterCount == 0
                }
                stopMethod?.isAccessible = true
                stopMethod?.invoke(null)
            }.onFailure {
                Log.w(TAG, "TProxyStopService error: ${it.message}")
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
                Log.w(TAG, "stopLoop error: ${it.message}")
            }
        }
        coreController = null
    }
}
