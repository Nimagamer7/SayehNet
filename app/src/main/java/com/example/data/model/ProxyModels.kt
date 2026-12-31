package com.example.data.model

enum class ProxyProtocol(val displayName: String, val scheme: String) {
    VLESS("VLESS", "vless://"),
    VMESS("VMess", "vmess://"),
    TROJAN("Trojan", "trojan://"),
    SHADOWSOCKS("Shadowsocks", "ss://");

    companion object {
        fun fromString(value: String): ProxyProtocol = when (value.lowercase()) {
            "vless" -> VLESS
            "vmess" -> VMESS
            "trojan" -> TROJAN
            "ss", "shadowsocks" -> SHADOWSOCKS
            else -> VLESS
        }
    }
}

enum class RoutingMode(val labelFa: String, val key: String) {
    GLOBAL("همه ترافیک (Global)", "global"),
    BYPASS_LAN("بایپس شبکه محلی (LAN)", "bypass_lan"),
    BYPASS_IRAN("بایپس ایران و LAN", "bypass_iran");

    companion object {
        fun fromKey(key: String?): RoutingMode = entries.find { it.key == key } ?: GLOBAL
    }
}

enum class PingMode(val labelFa: String, val key: String) {
    REAL_DELAY("Real Delay", "real_delay"),
    TCP("TCP", "tcp");

    companion object {
        fun fromKey(key: String?): PingMode = entries.find { it.key == key } ?: REAL_DELAY
    }
}

enum class SortOption(val labelFa: String) {
    PING("کمترین پینگ"),
    NAME("نام"),
    PROTOCOL("پروتکل"),
    RECENT("جدیدترین")
}

enum class ConfigFilter(val labelFa: String) {
    ALL("همه"),
    VLESS("VLESS"),
    VMESS("VMess"),
    TROJAN("Trojan"),
    SHADOWSOCKS("SS"),
    FAVORITES("محبوب")
}

enum class AppTab(val route: String) {
    CONNECTION("connection"),
    CONFIGS("configs"),
    SUBSCRIPTIONS("subscriptions"),
    SETTINGS("settings")
}

sealed class VpnState {
    data object Disconnected : VpnState()
    data class Connecting(val nodeName: String) : VpnState()
    data class Connected(
        val nodeId: Long,
        val nodeName: String,
        val host: String,
        val protocol: String,
        val connectedSinceMs: Long,
        val rxBytes: Long = 0L,
        val txBytes: Long = 0L,
        val rxSpeedBps: Long = 0L,
        val txSpeedBps: Long = 0L
    ) : VpnState()
    data object Disconnecting : VpnState()
    data class Error(val message: String) : VpnState()
}

data class AppSettings(
    val darkMode: Boolean = true,
    val routingMode: RoutingMode = RoutingMode.GLOBAL,
    val dnsServer: String = "1.1.1.1",
    val mtu: Int = 1500,
    val muxEnabled: Boolean = false,
    val pingMode: PingMode = PingMode.REAL_DELAY,
    val pingTimeoutMs: Int = 3000,
    val autoSortByPing: Boolean = true,
    val smartRouteEnabled: Boolean = true
)
