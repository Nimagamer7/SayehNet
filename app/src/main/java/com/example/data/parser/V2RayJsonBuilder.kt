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
        root.put("dns", JSONObject().apply {
            put("queryStrategy", "UseIPv4")
            put("servers", JSONArray().apply {
                put(settings.dnsServer.ifBlank { "1.1.1.1" })
                put("8.8.8.8")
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
                put("settings", JSONObject().put("domainStrategy", "UseIP"))
            })
            put(JSONObject().apply {
                put("tag", "block")
                put("protocol", "blackhole")
            })
        })

        // Routing (safe fallback CIDRs when geoip.dat/geosite.dat are not present)
        root.put("routing", JSONObject().apply {
            put("domainStrategy", "AsIs")
            put("rules", JSONArray().apply {
                if (settings.routingMode != RoutingMode.GLOBAL) {
                    put(JSONObject().apply {
                        put("type", "field")
                        put("outboundTag", "direct")
                        put("ip", JSONArray().apply {
                            if (hasGeoFiles) {
                                put("geoip:private")
                            } else {
                                put("10.0.0.0/8")
                                put("172.16.0.0/12")
                                put("192.168.0.0/16")
                                put("127.0.0.0/8")
                                put("169.254.0.0/16")
                            }
                        })
                    })
                }
                if (settings.routingMode == RoutingMode.BYPASS_IRAN) {
                    put(JSONObject().apply {
                        put("type", "field")
                        put("outboundTag", "direct")
                        put("domain", JSONArray().apply {
                            if (hasGeoFiles) put("geosite:category-ir")
                            put("domain:.ir")
                        })
                    })
                    if (hasGeoFiles) {
                        put(JSONObject().apply {
                            put("type", "field")
                            put("outboundTag", "direct")
                            put("ip", JSONArray().put("geoip:ir"))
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
                outbound.put("settings", JSONObject().put("vnext", JSONArray().put(
                    JSONObject().apply {
                        put("address", config.address)
                        put("port", config.port)
                        put("users", JSONArray().put(JSONObject().apply {
                            put("id", config.uuidOrPassword)
                            put("encryption", config.cipherMethod.ifBlank { "none" })
                            if (config.flow.isNotBlank()) put("flow", config.flow)
                        }))
                    }
                )))
            }
            ProxyProtocol.VMESS -> {
                outbound.put("protocol", "vmess")
                outbound.put("settings", JSONObject().put("vnext", JSONArray().put(
                    JSONObject().apply {
                        put("address", config.address)
                        put("port", config.port)
                        put("users", JSONArray().put(JSONObject().apply {
                            put("id", config.uuidOrPassword)
                            put("alterId", config.alterId)
                            put("security", config.cipherMethod.ifBlank { "auto" })
                        }))
                    }
                )))
            }
            ProxyProtocol.TROJAN -> {
                outbound.put("protocol", "trojan")
                outbound.put("settings", JSONObject().put("servers", JSONArray().put(
                    JSONObject().apply {
                        put("address", config.address)
                        put("port", config.port)
                        put("password", config.uuidOrPassword)
                    }
                )))
            }
            ProxyProtocol.SHADOWSOCKS -> {
                outbound.put("protocol", "shadowsocks")
                outbound.put("settings", JSONObject().put("servers", JSONArray().put(
                    JSONObject().apply {
                        put("address", config.address)
                        put("port", config.port)
                        put("method", config.cipherMethod.ifBlank { "aes-256-gcm" })
                        put("password", config.uuidOrPassword)
                    }
                )))
            }
        }

        outbound.put("streamSettings", buildStreamSettings(config))

        if (settings.muxEnabled && proto != ProxyProtocol.SHADOWSOCKS && config.flow.isBlank()) {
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

        when (sec) {
            "tls" -> {
                stream.put("tlsSettings", JSONObject().apply {
                    if (config.sni.isNotBlank()) put("serverName", config.sni)
                    if (config.fingerprint.isNotBlank()) put("fingerprint", config.fingerprint)
                    if (config.alpn.isNotBlank()) {
                        val alpnArr = JSONArray()
                        config.alpn.split(",").map { it.trim() }.filter { it.isNotEmpty() }.forEach {
                            alpnArr.put(it)
                        }
                        put("alpn", alpnArr)
                    }
                })
            }
            "reality" -> {
                stream.put("realitySettings", JSONObject().apply {
                    if (config.sni.isNotBlank()) put("serverName", config.sni)
                    put("fingerprint", config.fingerprint.ifBlank { "chrome" })
                    put("publicKey", config.publicKey)
                    put("shortId", config.shortId)
                    if (config.spiderX.isNotBlank()) put("spiderX", config.spiderX)
                })
            }
        }

        when (net) {
            "ws" -> {
                stream.put("wsSettings", JSONObject().apply {
                    put("path", config.path.ifBlank { "/" })
                    if (config.host.isNotBlank()) {
                        put("headers", JSONObject().put("Host", config.host))
                    }
                })
            }
            "grpc" -> {
                stream.put("grpcSettings", JSONObject().apply {
                    put("serviceName", config.path)
                })
            }
            "http", "h2" -> {
                stream.put("httpSettings", JSONObject().apply {
                    put("path", config.path.ifBlank { "/" })
                    if (config.host.isNotBlank()) {
                        put("host", JSONArray().put(config.host))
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
                                        put("headers", JSONObject().put("Host", JSONArray().put(config.host)))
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
