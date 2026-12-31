package com.example.data.prefs

import android.content.Context
import com.example.data.model.AppSettings
import com.example.data.model.PingMode
import com.example.data.model.RoutingMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class AppSettingsRepository(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _settings = MutableStateFlow(load())
    val settings: StateFlow<AppSettings> = _settings.asStateFlow()

    private fun load(): AppSettings {
        return AppSettings(
            darkMode = prefs.getBoolean(KEY_DARK_MODE, true),
            routingMode = RoutingMode.GLOBAL,
            dnsServer = prefs.getString(KEY_DNS_SERVER, "1.1.1.1") ?: "1.1.1.1",
            mtu = DEFAULT_MTU,
            muxEnabled = prefs.getBoolean(KEY_MUX_ENABLED, false),
            pingMode = PingMode.fromKey(prefs.getString(KEY_PING_MODE, PingMode.REAL_DELAY.key)),
            pingTimeoutMs = DEFAULT_PING_TIMEOUT_MS,
            autoSortByPing = prefs.getBoolean(KEY_AUTO_SORT, true),
            smartRouteEnabled = prefs.getBoolean(KEY_SMART_ROUTE_ENABLED, true)
        )
    }

    fun update(transform: (AppSettings) -> AppSettings) {
        val next = transform(_settings.value).copy(
            mtu = DEFAULT_MTU,
            pingTimeoutMs = DEFAULT_PING_TIMEOUT_MS
        )
        prefs.edit()
            .putBoolean(KEY_DARK_MODE, next.darkMode)
            .putString(KEY_ROUTING_MODE, next.routingMode.key)
            .putString(KEY_DNS_SERVER, next.dnsServer)
            .putInt(KEY_MTU, DEFAULT_MTU)
            .putBoolean(KEY_MUX_ENABLED, next.muxEnabled)
            .putString(KEY_PING_MODE, next.pingMode.key)
            .putInt(KEY_PING_TIMEOUT, DEFAULT_PING_TIMEOUT_MS)
            .putBoolean(KEY_AUTO_SORT, next.autoSortByPing)
            .putBoolean(KEY_SMART_ROUTE_ENABLED, next.smartRouteEnabled)
            .apply()
        _settings.value = next
    }

    companion object {
        const val DEFAULT_MTU = 1500
        const val DEFAULT_PING_TIMEOUT_MS = 3000
        private const val PREFS_NAME = "sayehnet_settings"
        private const val KEY_DARK_MODE = "dark_mode"
        private const val KEY_ROUTING_MODE = "routing_mode"
        private const val KEY_DNS_SERVER = "dns_server"
        private const val KEY_MTU = "mtu"
        private const val KEY_MUX_ENABLED = "mux_enabled"
        private const val KEY_PING_MODE = "ping_mode"
        private const val KEY_PING_TIMEOUT = "ping_timeout"
        private const val KEY_AUTO_SORT = "auto_sort"
        private const val KEY_SMART_ROUTE_ENABLED = "smart_route_enabled"
    }
}
