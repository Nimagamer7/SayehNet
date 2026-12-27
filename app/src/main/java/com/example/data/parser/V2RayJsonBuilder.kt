package com.example.data.parser

import com.example.data.db.ProxyConfigEntity
import com.example.data.model.AppSettings
import com.example.data.model.ProxyProtocol
import com.example.data.model.RoutingMode
import org.json.JSONArray
import org.json.JSONObject

object V2RayJsonBuilder {

    fun buildConfigJson(
        config: ProxyConfigEntity,
        settings: AppSettings,
        hasGeoFiles: Boolean = false
    ): String {
        val root = JSONObject()

        root.put("remarks", config.remark)
        root.put("log", JSONObject().put("loglevel", "warning"))

        // DNS (UseIPv4 prevents resolution failures on IPv4-only TUN)
        val primaryDns = settings.dnsServer.trim().ifBlank { "1.1.1.1" }
        val fallbackDns = if (primaryDns == "8.8.8.8") "1.1.1.1" else "8.8.8.8"
        root.put("dns", JSONObject().apply {
            put("queryStrategy", "UseIPv4")
            put("servers", JSONArray().apply {
                put(primaryDns)
                put(fallbackDns)
            })
        })

        // Inbounds (local SOCKS5 + HTTP used by hev-socks5-tunnel)
        root.put("inbounds", JSONArray().apply {
            put(JSONObject().apply {
                put("tag", "socks")
                put("port", 10808)
                put("listen", "127.0.0.1")
                put("protocol", "socks")
                put("settings", JSONObject().apply {
                    put("auth", "noauth")
                    put("udp", true)
                })
                put("sniffing", JSONObject().apply {
                    put("enabled", true)
                    put("destOverride", JSONArray().put("http").put("tls").put("quic"))
                })
            })
            put(JSONObject().apply {
                put("tag", "http")
                put("port", 10809)
                put("listen", "127.0.0.1")
                put("protocol", "http")
                put("settings", JSONObject().put("userLevel", 8))
            })
        })

        // Outbounds
        val proxyOutbound = buildProxyOutbound(config, settings)
        root.put("outbounds", JSONArray().apply {
            put(proxyOutbound)
            put(JSONObject().apply {
                put("tag", "direct")
                put("protocol", "freedom")
                put("settings", JSONObject().put("domainStrategy", "UseIPv4"))
            })
            put(JSONObject().apply {
                put("tag", "block")
                put("protocol", "blackhole")
            })
        })

        // Routing: use geoip:ir / geosite:ir when Chocolate4U Iran geo assets are present, else safe fallback
        root.put("routing", JSONObject().apply {
            put("domainStrategy", if (hasGeoFiles && settings.routingMode == RoutingMode.BYPASS_IRAN) "IPIfNonMatch" else "AsIs")
            put("rules", JSONArray().apply {
                if (settings.routingMode != RoutingMode.GLOBAL) {
                    put(JSONObject().apply {
                        put("type", "field")
                        put("outboundTag", "direct")
                        put("ip", JSONArray().apply {
                            put("10.0.0.0/8")
                            put("172.16.0.0/12")
                            put("192.168.0.0/16")
                            put("127.0.0.0/8")
                            put("169.254.0.0/16")
                        })
                    })
                }
                if (settings.routingMode == RoutingMode.BYPASS_IRAN) {
                    put(JSONObject().apply {
                        put("type", "field")
                        put("outboundTag", "direct")
                        put("domain", JSONArray().apply {
                            put("domain:.ir")
                            if (hasGeoFiles) put("geosite:ir")
                        })
                    })
                    if (hasGeoFiles) {
                        put(JSONObject().apply {
                            put("type", "field")
                            put("outboundTag", "direct")
                            put("ip", JSONArray().apply {
                                put("geoip:ir")
                            })
                        })
                    }
                }
                put(JSONObject().apply {
                    put("type", "field")
                    put("outboundTag", "proxy")
                    put("port", "0-65535")
                })
            })
        })

        return root.toString(2)
    }

    private fun buildProxyOutbound(config: ProxyConfigEntity, settings: AppSettings): JSONObject {
        val proto = ProxyProtocol.fromString(config.protocol)
        val outbound = JSONObject()
        outbound.put("tag", "proxy")

        when (proto) {
            ProxyProtocol.VLESS -> {
                outbound.put("protocol", "vless")
                outbound.put("settings", JSONObject().apply {
                    put("address", config.address.trim())
                    put("port", config.port)
                    put("id", config.uuidOrPassword.trim())
                    put("encryption", config.cipherMethod.ifBlank { "none" })
                    if (config.flow.isNotBlank()) put("flow", config.flow.trim())
                })
            }
            ProxyProtocol.VMESS -> {
                outbound.put("protocol", "vmess")
                outbound.put("settings", JSONObject().apply {
                    put("address", config.address.trim())
                    put("port", config.port)
                    put("id", config.uuidOrPassword.trim())
                    put("security", config.cipherMethod.ifBlank { "auto" })
                })
            }
            ProxyProtocol.TROJAN -> {
                outbound.put("protocol", "trojan")
                outbound.put("settings", JSONObject().apply {
                    put("address", config.address.trim())
                    put("port", config.port)
                    put("password", config.uuidOrPassword.trim())
                })
            }
            ProxyProtocol.SHADOWSOCKS -> {
                outbound.put("protocol", "shadowsocks")
                outbound.put("settings", JSONObject().apply {
                    put("address", config.address.trim())
                    put("port", config.port)
                    put("method", config.cipherMethod.ifBlank { "aes-256-gcm" })
                    put("password", config.uuidOrPassword.trim())
                })
            }
        }

        outbound.put("streamSettings", buildStreamSettings(config))

        val net = config.network.ifBlank { "tcp" }.lowercase()
        val muxSupportedNet = net !in setOf("xhttp", "splithttp", "grpc")
        if (settings.muxEnabled && proto != ProxyProtocol.SHADOWSOCKS && config.flow.isBlank() && muxSupportedNet) {
            outbound.put("mux", JSONObject().apply {
                put("enabled", true)
                put("concurrency", 8)
            })
        }

        return outbound
    }

    private fun buildStreamSettings(config: ProxyConfigEntity): JSONObject {
        val stream = JSONObject()
        val net = config.network.ifBlank { "tcp" }.lowercase()
        val sec = config.security.ifBlank { "none" }.lowercase()

        stream.put("network", net)
        stream.put("security", sec)

        val effectiveSni = config.sni.trim()
            .ifBlank { config.host.trim() }
            .ifBlank { config.address.trim() }

        when (sec) {
            "tls" -> {
                stream.put("tlsSettings", JSONObject().apply {
                    if (effectiveSni.isNotBlank()) put("serverName", effectiveSni)
                    if (config.fingerprint.isNotBlank()) put("fingerprint", config.fingerprint.trim())
                    if (config.alpn.isNotBlank()) {
                        val alpnArr = JSONArray()
                        config.alpn.split(",").map { it.trim() }.filter { it.isNotEmpty() }.forEach {
                            alpnArr.put(it)
                        }
                        if (alpnArr.length() > 0) put("alpn", alpnArr)
                    }
                })
            }
            "reality" -> {
                stream.put("realitySettings", JSONObject().apply {
                    if (effectiveSni.isNotBlank()) put("serverName", effectiveSni)
                    put("fingerprint", config.fingerprint.ifBlank { "chrome" })
                    put("publicKey", config.publicKey.trim())
                    put("shortId", config.shortId.trim())
                    if (config.spiderX.isNotBlank()) put("spiderX", config.spiderX.trim())
                })
            }
        }

        when (net) {
            "ws" -> {
                stream.put("wsSettings", JSONObject().apply {
                    put("path", config.path.ifBlank { "/" })
                    val wsHost = config.host.trim().ifBlank { effectiveSni }
                    if (wsHost.isNotBlank()) {
                        put("host", wsHost)
                    }
                })
            }
            "grpc" -> {
                stream.put("grpcSettings", JSONObject().apply {
                    put("serviceName", config.path.trim())
                })
            }
            "httpupgrade" -> {
                stream.put("httpupgradeSettings", JSONObject().apply {
                    put("path", config.path.ifBlank { "/" })
                    val upgradeHost = config.host.trim().ifBlank { effectiveSni }
                    if (upgradeHost.isNotBlank()) put("host", upgradeHost)
                })
            }
            "xhttp", "splithttp" -> {
                stream.put("network", "xhttp")
                stream.put("xhttpSettings", JSONObject().apply {
                    put("path", config.path.ifBlank { "/" })
                    val xhttpHost = config.host.trim().ifBlank { effectiveSni }
                    if (xhttpHost.isNotBlank()) put("host", xhttpHost)
                    put("mode", "auto")
                })
            }
            "http", "h2" -> {
                stream.put("httpSettings", JSONObject().apply {
                    put("path", config.path.ifBlank { "/" })
                    if (config.host.isNotBlank()) {
                        put("host", JSONArray().put(config.host.trim()))
                    }
                })
            }
            "tcp" -> {
                if (config.headerType.equals("http", ignoreCase = true)) {
                    stream.put("tcpSettings", JSONObject().apply {
                        put("header", JSONObject().apply {
                            put("type", "http")
                            if (config.host.isNotBlank() || config.path.isNotBlank()) {
                                put("request", JSONObject().apply {
                                    put("path", JSONArray().put(config.path.ifBlank { "/" }))
                                    if (config.host.isNotBlank()) {
                                        put("headers", JSONObject().put("Host", JSONArray().put(config.host.trim())))
                                    }
                                })
                            }
                        })
                    })
                }
            }
        }

        return stream
    }
}
