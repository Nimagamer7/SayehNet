package com.example.ui

import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.SayehApp
import com.example.data.db.ProxyConfigEntity
import com.example.data.db.SubscriptionEntity
import com.example.data.model.AppSettings
import com.example.data.model.ConfigFilter
import com.example.data.model.PingMode
import com.example.data.model.RoutingMode
import com.example.data.model.SortOption
import com.example.data.model.VpnState
import com.example.data.network.LatencyTester
import com.example.data.parser.ConfigParser
import com.example.data.parser.V2RayJsonBuilder
import com.example.util.FormatUtils
import com.example.vpn.SayehVpnService
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.util.concurrent.atomic.AtomicInteger

data class MainUiState(
    val configs: List<ProxyConfigEntity> = emptyList(),
    val filteredConfigs: List<ProxyConfigEntity> = emptyList(),
    val selectedConfig: ProxyConfigEntity? = null,
    val subscriptions: List<SubscriptionEntity> = emptyList(),
    val settings: AppSettings = AppSettings(),
    val vpnState: VpnState = VpnState.Disconnected,
    val searchQuery: String = "",
    val activeFilter: ConfigFilter = ConfigFilter.ALL,
    val sortOption: SortOption = SortOption.PING,
    val testingNodeIds: Set<Long> = emptySet(),
    val isBatchTesting: Boolean = false,
    val refreshingSubIds: Set<Long> = emptySet(),
    val isRefreshingAllSubs: Boolean = false
)

class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as SayehApp
    private val repo = app.repository
    private val settingsRepo = app.settingsRepository
    private val fetcher = app.subscriptionFetcher

    private val _searchQuery = MutableStateFlow("")
    private val _activeFilter = MutableStateFlow(ConfigFilter.ALL)
    private val _sortOption = MutableStateFlow(SortOption.PING)
    private val _testingNodeIds = MutableStateFlow<Set<Long>>(emptySet())
    private val _isBatchTesting = MutableStateFlow(false)
    private val _refreshingSubIds = MutableStateFlow<Set<Long>>(emptySet())
    private val _isRefreshingAllSubs = MutableStateFlow(false)

    private val _snackbarEvents = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val snackbarEvents: SharedFlow<String> = _snackbarEvents.asSharedFlow()

    private val _isRunningDiagnostic = MutableStateFlow(false)
    val isRunningDiagnostic: StateFlow<Boolean> = _isRunningDiagnostic.asStateFlow()

    private val _diagnosticReport = MutableStateFlow<String?>(null)
    val diagnosticReport: StateFlow<String?> = _diagnosticReport.asStateFlow()

    val uiState: StateFlow<MainUiState> = combine(
        repo.configs,
        repo.selectedConfig,
        repo.subscriptions,
        settingsRepo.settings,
        SayehVpnService.state,
        combine(
            _searchQuery,
            _activeFilter,
            _sortOption,
            _testingNodeIds,
            _isBatchTesting
        ) { q, filter, sort, testingIds, batch ->
            FilterTuple(q, filter, sort, testingIds, batch)
        },
        combine(_refreshingSubIds, _isRefreshingAllSubs) { rIds, rAll -> rIds to rAll }
    ) { values ->
        @Suppress("UNCHECKED_CAST")
        val allConfigs = values[0] as List<ProxyConfigEntity>
        val selected = (values[1] as ProxyConfigEntity?) ?: allConfigs.firstOrNull()
        @Suppress("UNCHECKED_CAST")
        val subs = values[2] as List<SubscriptionEntity>
        val settings = values[3] as AppSettings
        val vpnState = values[4] as VpnState
        val filterTuple = values[5] as FilterTuple
        @Suppress("UNCHECKED_CAST")
        val subStatus = values[6] as Pair<Set<Long>, Boolean>

        val filtered = applyFilterAndSort(
            configs = allConfigs,
            query = filterTuple.query,
            filter = filterTuple.filter,
            sort = filterTuple.sort
        )

        MainUiState(
            configs = allConfigs,
            filteredConfigs = filtered,
            selectedConfig = selected,
            subscriptions = subs,
            settings = settings,
            vpnState = vpnState,
            searchQuery = filterTuple.query,
            activeFilter = filterTuple.filter,
            sortOption = filterTuple.sort,
            testingNodeIds = filterTuple.testingIds,
            isBatchTesting = filterTuple.batch,
            refreshingSubIds = subStatus.first,
            isRefreshingAllSubs = subStatus.second
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = MainUiState(settings = settingsRepo.settings.value)
    )

    private data class FilterTuple(
        val query: String,
        val filter: ConfigFilter,
        val sort: SortOption,
        val testingIds: Set<Long>,
        val batch: Boolean
    )

    private fun applyFilterAndSort(
        configs: List<ProxyConfigEntity>,
        query: String,
        filter: ConfigFilter,
        sort: SortOption
    ): List<ProxyConfigEntity> {
        val q = query.trim().lowercase()
        val filtered = configs.filter { cfg ->
            val matchesFilter = when (filter) {
                ConfigFilter.ALL -> true
                ConfigFilter.VLESS -> cfg.protocol.equals("VLESS", true)
                ConfigFilter.VMESS -> cfg.protocol.equals("VMESS", true)
                ConfigFilter.TROJAN -> cfg.protocol.equals("TROJAN", true)
                ConfigFilter.SHADOWSOCKS -> cfg.protocol.equals("SHADOWSOCKS", true)
                ConfigFilter.FAVORITES -> cfg.isFavorite
            }
            val matchesQuery = q.isEmpty() ||
                cfg.remark.lowercase().contains(q) ||
                cfg.address.lowercase().contains(q) ||
                cfg.protocol.lowercase().contains(q) ||
                cfg.network.lowercase().contains(q) ||
                cfg.security.lowercase().contains(q)
            matchesFilter && matchesQuery
        }
        return when (sort) {
            SortOption.PING -> filtered.sortedWith(
                compareBy<ProxyConfigEntity> {
                    when {
                        it.latencyMs != null && it.latencyMs >= 0 -> 0
                        it.latencyMs == null -> 1
                        else -> 2
                    }
                }.thenBy { it.latencyMs ?: Int.MAX_VALUE }
                    .thenBy { it.remark.lowercase() }
            )
            SortOption.NAME -> filtered.sortedBy { it.remark.lowercase() }
            SortOption.PROTOCOL -> filtered.sortedWith(compareBy({ it.protocol }, { it.remark.lowercase() }))
            SortOption.RECENT -> filtered.sortedByDescending { it.createdAt }
        }
    }

    fun setSearchQuery(q: String) { _searchQuery.value = q }
    fun setFilter(filter: ConfigFilter) { _activeFilter.value = filter }
    fun setSort(sort: SortOption) { _sortOption.value = sort }

    fun importRawText(rawText: String) {
        viewModelScope.launch {
            val parsed = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                ConfigParser.parseBulk(rawText)
            }
            saveParsedConfigs(parsed)
        }
    }

    private suspend fun saveParsedConfigs(parsed: List<ProxyConfigEntity>) {
        if (parsed.isEmpty()) {
            _snackbarEvents.emit("هیچ کانفیگ معتبری شناسایی نشد (vless/vmess/trojan/ss/JSON)")
            return
        }
        val existingCount = repo.getAllConfigsOnce().size
        val ids = repo.insertConfigs(parsed)
        if (existingCount == 0 && ids.isNotEmpty()) {
            repo.selectConfig(ids.first())
        }
        _snackbarEvents.emit("${parsed.size} کانفیگ با موفقیت افزوده شد")
    }

    fun importFromClipboard(context: Context) {
        val text = FormatUtils.readFromClipboard(context)
        if (text.isBlank()) {
            _snackbarEvents.tryEmit("کلیپ‌بورد خالی است")
            return
        }
        viewModelScope.launch {
            val parsed = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                ConfigParser.parseBulk(text)
            }
            if (parsed.isEmpty()) {
                val subUrl = Regex("""https://[^\s<>"'`]+""", RegexOption.IGNORE_CASE)
                    .find(text)?.value?.trimEnd(',', ';', ')', '،', '؛')
                if (subUrl != null && subUrl.toHttpUrlOrNull() != null) {
                    addSubscription("", subUrl)
                    return@launch
                }
            }
            saveParsedConfigs(parsed)
        }
    }

    fun saveManualConfig(config: ProxyConfigEntity) {
        viewModelScope.launch {
            val uri = ConfigParser.exportToUri(config)
            val entity = config.copy(rawUri = uri)
            if (entity.id == 0L) {
                val existingCount = repo.getAllConfigsOnce().size
                val newId = repo.insertConfig(entity)
                if (existingCount == 0) repo.selectConfig(newId)
                _snackbarEvents.emit("کانفیگ جدید ذخیره شد")
            } else {
                repo.updateConfig(entity)
                _snackbarEvents.emit("کانفیگ ویرایش شد")
            }
        }
    }

    fun selectConfig(id: Long) {
        viewModelScope.launch {
            repo.selectConfig(id)
        }
    }

    fun toggleFavorite(config: ProxyConfigEntity) {
        viewModelScope.launch {
            repo.setFavorite(config.id, !config.isFavorite)
        }
    }

    fun deleteConfig(config: ProxyConfigEntity) {
        viewModelScope.launch {
            val connected = SayehVpnService.state.value as? VpnState.Connected
            if (connected?.nodeId == config.id) {
                SayehVpnService.stop(getApplication())
            }
            repo.deleteConfig(config.id)
            _snackbarEvents.emit("سرور «${config.remark}» حذف شد")
        }
    }

    fun pruneFailedNodes() {
        viewModelScope.launch {
            val connected = SayehVpnService.state.value as? VpnState.Connected
            if (connected != null && repo.getConfigById(connected.nodeId)?.isFailedPing == true) {
                SayehVpnService.stop(getApplication())
            }
            repo.deleteFailed()
            _snackbarEvents.emit("سرورهای دارای تایم‌اوت حذف شدند")
        }
    }

    fun clearAllConfigs() {
        viewModelScope.launch {
            val vpn = SayehVpnService.state.value
            if (vpn is VpnState.Connected || vpn is VpnState.Connecting) {
                SayehVpnService.stop(getApplication())
            }
            repo.deleteAllConfigs()
            _snackbarEvents.emit("همه کانفیگ‌ها پاک‌سازی شدند")
        }
    }

    fun pingSingle(config: ProxyConfigEntity) {
        if (_testingNodeIds.value.contains(config.id)) return
        val settings = settingsRepo.settings.value
        val mode = settings.pingMode
        if (mode == PingMode.REAL_DELAY && !com.example.vpn.XrayCoreBridge.isXrayCoreBundled()) {
            _snackbarEvents.tryEmit("برای تست Real Delay هسته Xray نصب نیست؛ می‌توانید حالت TCP را انتخاب کنید")
            return
        }
        viewModelScope.launch {
            _testingNodeIds.update { it + config.id }
            try {
                val (ms, errorDetail) = when (mode) {
                    PingMode.REAL_DELAY -> {
                        val isActive = (SayehVpnService.state.value as? VpnState.Connected)?.nodeId == config.id
                        val res = LatencyTester.realDelayPing(
                            context = getApplication(),
                            config = config,
                            settings = settings,
                            isActiveConnectedNode = isActive
                        )
                        res.latencyMs to res.error
                    }
                    PingMode.TCP -> {
                        LatencyTester.tcpPing(config.address, config.port) to null
                    }
                }
                repo.updateLatency(config.id, ms)
                val msg = if (ms >= 0) {
                    if (mode == PingMode.REAL_DELAY) "پینگ واقعی ${config.remark}: ${ms} ms"
                    else "پینگ TCP ${config.remark}: ${ms} ms"
                } else {
                    val detail = errorDetail?.take(120)?.takeIf { it.isNotBlank() }
                    if (detail != null) "${config.remark}: خطا — $detail"
                    else "${config.remark}: تایم‌اوت (${mode.labelFa})"
                }
                _snackbarEvents.emit(msg)
            } finally {
                _testingNodeIds.update { it - config.id }
            }
        }
    }

    fun pingAll() {
        if (_isBatchTesting.value) return
        val settings = settingsRepo.settings.value
        val mode = settings.pingMode
        if (mode == PingMode.REAL_DELAY && !com.example.vpn.XrayCoreBridge.isXrayCoreBundled()) {
            _snackbarEvents.tryEmit("برای تست Real Delay هسته Xray نصب نیست؛ می‌توانید حالت TCP را انتخاب کنید")
            return
        }
        viewModelScope.launch {
            val all = repo.getAllConfigsOnce()
            if (all.isEmpty()) {
                _snackbarEvents.emit("سروری برای تست وجود ندارد")
                return@launch
            }
            _isBatchTesting.value = true
            _testingNodeIds.value = all.map { it.id }.toSet()
            val activeNodeId = (SayehVpnService.state.value as? VpnState.Connected)?.nodeId
            val semaphore = Semaphore(if (mode == PingMode.REAL_DELAY) 3 else 8)
            val reachable = AtomicInteger(0)
            val firstError = java.util.concurrent.atomic.AtomicReference<String?>(null)

            try {
                all.map { cfg ->
                    async {
                        semaphore.withPermit {
                            val ms = when (mode) {
                                PingMode.REAL_DELAY -> {
                                    val res = LatencyTester.realDelayPing(
                                        context = getApplication(),
                                        config = cfg,
                                        settings = settings,
                                        isActiveConnectedNode = (activeNodeId == cfg.id)
                                    )
                                    if (res.latencyMs < 0 && !res.error.isNullOrBlank()) {
                                        firstError.compareAndSet(null, res.error)
                                    }
                                    res.latencyMs
                                }
                                PingMode.TCP -> LatencyTester.tcpPing(cfg.address, cfg.port)
                            }
                            repo.updateLatency(cfg.id, ms)
                            if (ms >= 0) reachable.incrementAndGet()
                            _testingNodeIds.update { it - cfg.id }
                        }
                    }
                }.awaitAll()
            } finally {
                _isBatchTesting.value = false
                _testingNodeIds.value = emptySet()
            }
            if (settingsRepo.settings.value.autoSortByPing) {
                _sortOption.value = SortOption.PING
            }
            val modeName = if (mode == PingMode.REAL_DELAY) "Real Delay" else "TCP"
            val sampleErr = firstError.get()?.take(100)
            if (reachable.get() == 0 && !sampleErr.isNullOrBlank()) {
                _snackbarEvents.emit("تست $modeName ناموفق (0 از ${all.size}) — $sampleErr")
            } else {
                _snackbarEvents.emit("تست $modeName تمام شد: ${reachable.get()} از ${all.size} سرور در دسترس")
            }
        }
    }

    fun addSubscription(name: String, url: String) {
        viewModelScope.launch {
            val cleanUrl = url.trim()
            if (cleanUrl.isBlank()) {
                _snackbarEvents.emit("آدرس اشتراک را وارد کنید")
                return@launch
            }
            if (!cleanUrl.startsWith("https://", ignoreCase = true) || cleanUrl.toHttpUrlOrNull() == null) {
                _snackbarEvents.emit("آدرس اشتراک نامعتبر است؛ لینک باید با https:// شروع شود")
                return@launch
            }
            val existingDuplicate = repo.getAllSubscriptionsOnce()
                .any { it.url.trim().equals(cleanUrl, ignoreCase = true) }
            if (existingDuplicate) {
                _snackbarEvents.emit("این لینک اشتراک قبلاً اضافه شده است")
                return@launch
            }
            val displayName = name.trim().ifBlank { "اشتراک جدید" }
            val tempSub = SubscriptionEntity(name = displayName, url = cleanUrl, lastUpdatedAt = 0L)
            val subId = repo.insertSubscription(tempSub)
            refreshSubscriptionById(subId, initialTitleProvided = name.trim().isNotBlank())
        }
    }

    fun refreshSubscription(sub: SubscriptionEntity) {
        viewModelScope.launch {
            refreshSubscriptionById(sub.id, initialTitleProvided = true)
        }
    }

    private suspend fun refreshSubscriptionById(subId: Long, initialTitleProvided: Boolean) {
        if (_refreshingSubIds.value.contains(subId)) return
        val sub = repo.getSubscriptionById(subId) ?: return
        _refreshingSubIds.update { it + subId }

        try {
            val result = fetcher.fetch(sub.url)
            val currentSub = repo.getSubscriptionById(subId) ?: return
            result.fold(
                onSuccess = { fetched ->
                    repo.replaceSubscriptionNodes(subId, fetched.configs)
                    val finalName = if (!initialTitleProvided && !fetched.profileTitle.isNullOrBlank()) {
                        fetched.profileTitle
                    } else currentSub.name
                    repo.updateSubscription(
                        currentSub.copy(
                            name = finalName,
                            uploadBytes = fetched.uploadBytes,
                            downloadBytes = fetched.downloadBytes,
                            totalBytes = fetched.totalBytes,
                            expireTimestamp = fetched.expireTimestamp,
                            nodeCount = fetched.configs.size,
                            lastUpdatedAt = System.currentTimeMillis(),
                            lastError = null
                        )
                    )
                    val allNow = repo.getAllConfigsOnce()
                    if (allNow.isNotEmpty() && allNow.none { it.isSelected }) {
                        repo.selectConfig(allNow.first().id)
                    }
                    _snackbarEvents.emit("اشتراک «$finalName» بروزرسانی شد (${fetched.configs.size} سرور)")
                },
                onFailure = { error ->
                    repo.updateSubscription(
                        currentSub.copy(
                            lastError = error.localizedMessage ?: "خطا در دریافت اشتراک"
                        )
                    )
                    _snackbarEvents.emit("خطا در دریافت اشتراک: ${error.localizedMessage ?: "نامشخص"}")
                }
            )
        } finally {
            _refreshingSubIds.update { it - subId }
        }
    }

    fun refreshAllSubscriptions() {
        if (_isRefreshingAllSubs.value) return
        viewModelScope.launch {
            val all = repo.getAllSubscriptionsOnce()
            if (all.isEmpty()) {
                _snackbarEvents.emit("لیست اشتراکی وجود ندارد")
                return@launch
            }
            _isRefreshingAllSubs.value = true
            try {
                all.forEach { sub ->
                    refreshSubscriptionById(sub.id, initialTitleProvided = true)
                }
            } finally {
                _isRefreshingAllSubs.value = false
            }
        }
    }

    fun deleteSubscription(sub: SubscriptionEntity) {
        viewModelScope.launch {
            val connected = SayehVpnService.state.value as? VpnState.Connected
            if (connected != null && repo.getConfigById(connected.nodeId)?.subscriptionId == sub.id) {
                SayehVpnService.stop(getApplication())
            }
            repo.deleteSubscription(sub.id, deleteNodes = true)
            _snackbarEvents.emit("اشتراک «${sub.name}» و سرورهای آن حذف شد")
        }
    }

    fun startVpn(context: Context, config: ProxyConfigEntity) {
        val settings = settingsRepo.settings.value
        SayehVpnService.start(
            context = context,
            nodeId = config.id,
            nodeName = config.remark,
            host = "${config.address}:${config.port}",
            protocol = config.protocol,
            dns = settings.dnsServer,
            mtu = settings.mtu,
            routingKey = settings.routingMode.key
        )
    }

    fun stopVpn(context: Context) {
        SayehVpnService.stop(context)
    }

    fun buildJsonFor(config: ProxyConfigEntity): String {
        val hasGeo = com.example.vpn.XrayCoreBridge.hasGeoFiles(getApplication())
        return V2RayJsonBuilder.buildConfigJson(config, settingsRepo.settings.value, hasGeoFiles = hasGeo)
    }

    fun exportAllBase64(context: Context) {
        viewModelScope.launch {
            val all = repo.getAllConfigsOnce()
            if (all.isEmpty()) {
                _snackbarEvents.emit("کانفیگی برای خروجی گرفتن وجود ندارد")
                return@launch
            }
            val bundle = ConfigParser.exportAllAsBase64(all)
            FormatUtils.copyToClipboard(context, "SayehNet Configs", bundle)
            _snackbarEvents.emit("مجموعه ${all.size} کانفیگ (Base64) کپی شد")
        }
    }

    fun runConnectionDiagnostic(context: Context) {
        if (_isRunningDiagnostic.value) return
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            _isRunningDiagnostic.value = true
            try {
                val activeNodeId = (SayehVpnService.state.value as? VpnState.Connected)?.nodeId
                val cfg = activeNodeId?.let { repo.getConfigById(it) } ?: uiState.value.selectedConfig
                val settings = settingsRepo.settings.value
                val xrayAlive = com.example.vpn.XrayCoreBridge.isXrayAlive()
                val hevAlive = com.example.vpn.XrayCoreBridge.isHevAlive()
                val hevStats = com.example.vpn.XrayCoreBridge.getHevStats()
                val uid = android.os.Process.myUid()
                val uidRx = android.net.TrafficStats.getUidRxBytes(uid)
                val uidTx = android.net.TrafficStats.getUidTxBytes(uid)
                val socksOpen = com.example.vpn.XrayCoreBridge.waitForLocalPort("127.0.0.1", 10808, 400L)
                val httpOpen = com.example.vpn.XrayCoreBridge.waitForLocalPort("127.0.0.1", 10809, 400L)
                val (httpOk, httpDetail) = if (httpOpen) {
                    com.example.vpn.XrayCoreBridge.testLocalHttpProxy(10809, 7000)
                } else {
                    false to "Local HTTP port 10809 closed"
                }
                val hasGeo = com.example.vpn.XrayCoreBridge.hasGeoFiles(context)
                val xrayVer = com.example.vpn.XrayCoreBridge.getXrayCoreVersion() ?: "unknown"
                val logs = com.example.vpn.XrayCoreBridge.getRecentLogs()
                val hevLogs = com.example.vpn.XrayCoreBridge.getHevLogTail(context)

                val report = buildString {
                    appendLine("=== Sayeh Net Diagnostic ===")
                    appendLine("Xray: $xrayVer | alive=$xrayAlive")
                    appendLine("HevTunnel: alive=$hevAlive | stats=${hevStats?.let { "rx=${it.first} tx=${it.second}" } ?: "null"}")
                    appendLine("LocalPorts: socks10808=$socksOpen | http10809=$httpOpen")
                    appendLine("ProxyTest (generate_204): ${if (httpOk) "OK" else "FAIL"} — $httpDetail")
                    appendLine("UID TrafficStats: rx=$uidRx tx=$uidTx")
                    appendLine("Routing: ${settings.routingMode.key} | hasIranGeo=$hasGeo | MTU=${settings.mtu} | DNS=${settings.dnsServer} | Mux=${settings.muxEnabled}")
                    appendLine("SmartRoute: enabled=${settings.smartRouteEnabled} | activeBypassed=${SayehVpnService.lastSmartRouteCount}")
                    if (cfg != null) {
                        appendLine("Node: proto=${cfg.protocol} net=${cfg.network} sec=${cfg.security} flow=${cfg.flow.ifBlank { "-" }} port=${cfg.port} host=${cfg.host.ifBlank { "-" }} sni=${cfg.sni.ifBlank { "-" }}")
                    }
                    if (logs.isNotEmpty()) {
                        appendLine("--- Xray Status Logs ---")
                        logs.takeLast(8).forEach { appendLine(it) }
                    } else {
                        appendLine("--- Xray Status Logs: (empty) ---")
                    }
                    if (hevLogs.isNotEmpty()) {
                        appendLine("--- HevTunnel Logs ---")
                        hevLogs.forEach { appendLine(it) }
                    } else {
                        appendLine("--- HevTunnel Logs: (empty) ---")
                    }
                }.trim()
                _diagnosticReport.value = report
            } finally {
                _isRunningDiagnostic.value = false
            }
        }
    }

    fun dismissDiagnostic() {
        _diagnosticReport.value = null
    }

    fun showToastMessage(msg: String) {
        _snackbarEvents.tryEmit(msg)
    }

    private fun notifyReconnectIfActive() {
        val vpn = SayehVpnService.state.value
        if (vpn is VpnState.Connected || vpn is VpnState.Connecting) {
            _snackbarEvents.tryEmit("برای اعمال تغییرات، اتصال VPN را قطع و دوباره وصل کنید")
        }
    }

    // Settings updates
    fun setDarkMode(enabled: Boolean) = settingsRepo.update { it.copy(darkMode = enabled) }
    fun setRoutingMode(mode: RoutingMode) {
        val changed = settingsRepo.settings.value.routingMode != mode
        settingsRepo.update { it.copy(routingMode = mode) }
        if (changed) notifyReconnectIfActive()
    }
    fun setDnsServer(dns: String) {
        val valid = dns.trim().takeIf { FormatUtils.isValidIpv4Address(it) } ?: "1.1.1.1"
        val changed = settingsRepo.settings.value.dnsServer != valid
        settingsRepo.update { it.copy(dnsServer = valid) }
        if (changed) notifyReconnectIfActive()
    }
    fun setMuxEnabled(enabled: Boolean) {
        val changed = settingsRepo.settings.value.muxEnabled != enabled
        settingsRepo.update { it.copy(muxEnabled = enabled) }
        if (changed) notifyReconnectIfActive()
    }
    fun setPingMode(mode: PingMode) = settingsRepo.update { it.copy(pingMode = mode) }
    fun setAutoSortByPing(enabled: Boolean) = settingsRepo.update { it.copy(autoSortByPing = enabled) }

    fun setSmartRouteEnabled(enabled: Boolean) {
        val changed = settingsRepo.settings.value.smartRouteEnabled != enabled
        settingsRepo.update { it.copy(smartRouteEnabled = enabled) }
        if (changed) notifyReconnectIfActive()
    }
}
