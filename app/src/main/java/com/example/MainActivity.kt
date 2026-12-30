package com.example

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.net.VpnService
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.PowerSettingsNew
import androidx.compose.material.icons.outlined.RssFeed
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.RssFeed
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.data.db.ProxyConfigEntity
import com.example.data.model.AppTab
import com.example.data.model.VpnState
import com.example.data.parser.ConfigParser
import com.example.ui.MainViewModel
import com.example.ui.components.AddSubscriptionDialog
import com.example.ui.components.ConfigEditorDialog
import com.example.ui.components.ImportTextDialog
import com.example.ui.components.JsonPreviewDialog
import com.example.ui.components.SmartRouteAppsDialog
import com.example.ui.screens.ConfigsScreen
import com.example.ui.screens.ConnectionScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.SubscriptionsScreen
import com.example.ui.theme.SayehNetTheme
import com.example.util.FormatUtils

class MainActivity : ComponentActivity() {

    private var pendingDeepLinkUri by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        captureIncomingIntent(intent)

        setContent {
            val viewModel: MainViewModel = viewModel()
            val uiState by viewModel.uiState.collectAsStateWithLifecycle()

            LaunchedEffect(pendingDeepLinkUri) {
                pendingDeepLinkUri?.let { uri ->
                    viewModel.importRawText(uri)
                    pendingDeepLinkUri = null
                }
            }

            SayehNetTheme(darkTheme = uiState.settings.darkMode) {
                SayehNetRoot(viewModel = viewModel)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        captureIncomingIntent(intent)
    }

    private fun captureIncomingIntent(intent: Intent?) {
        val data = intent?.dataString ?: return
        if (data.startsWith("vless://", true) ||
            data.startsWith("vmess://", true) ||
            data.startsWith("trojan://", true) ||
            data.startsWith("ss://", true)
        ) {
            pendingDeepLinkUri = data
        }
    }
}

@Composable
private fun SayehNetRoot(viewModel: MainViewModel) {
    val context = LocalContext.current
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val isRunningDiagnostic by viewModel.isRunningDiagnostic.collectAsStateWithLifecycle()
    val diagnosticReport by viewModel.diagnosticReport.collectAsStateWithLifecycle()
    val smartRouteApps by viewModel.smartRouteApps.collectAsStateWithLifecycle()
    val isLoadingSmartRouteApps by viewModel.isLoadingSmartRouteApps.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    var currentTab by remember { mutableStateOf(AppTab.CONNECTION) }
    var showImportDialog by remember { mutableStateOf(false) }
    var showAddSubDialog by remember { mutableStateOf(false) }
    var editorTarget by remember { mutableStateOf<ProxyConfigEntity?>(null) }
    var showEditorDialog by remember { mutableStateOf(false) }
    var showSmartRouteDialog by remember { mutableStateOf(false) }
    var jsonPreviewTarget by remember { mutableStateOf<Pair<String, String>?>(null) }
    var pendingConnectConfigId by rememberSaveable { mutableStateOf<Long?>(null) }

    val smartRouteBypassedCount = remember(
        smartRouteApps,
        uiState.settings.smartRouteAddedPackages,
        uiState.settings.smartRouteExcludedPackages
    ) {
        smartRouteApps.count { item ->
            val added = item.packageName in uiState.settings.smartRouteAddedPackages
            val excluded = item.packageName in uiState.settings.smartRouteExcludedPackages
            (item.isAutoDetectedIran && !excluded) || added
        }
    }

    LaunchedEffect(currentTab) {
        if (currentTab == AppTab.SETTINGS && smartRouteApps.isEmpty()) {
            viewModel.loadSmartRouteApps(context)
        }
    }

    LaunchedEffect(Unit) {
        viewModel.snackbarEvents.collect { msg ->
            snackbarHostState.showSnackbar(msg)
        }
    }

    BackHandler(enabled = currentTab != AppTab.CONNECTION) {
        currentTab = AppTab.CONNECTION
    }

    // VPN permission launcher
    val vpnPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val targetId = pendingConnectConfigId
            val cfg = uiState.configs.firstOrNull { it.id == targetId } ?: uiState.selectedConfig
            cfg?.let { viewModel.startVpn(context, it) }
        } else {
            viewModel.showToastMessage("مجوز VPN توسط کاربر رد شد")
        }
        pendingConnectConfigId = null
    }

    // Notification runtime permission launcher (Android 13+)
    val notifPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { _ ->
        val targetId = pendingConnectConfigId
        val cfg = uiState.configs.firstOrNull { it.id == targetId } ?: uiState.selectedConfig
        cfg?.let {
            val prepareIntent = VpnService.prepare(context)
            if (prepareIntent != null) {
                vpnPermissionLauncher.launch(prepareIntent)
            } else {
                viewModel.startVpn(context, it)
                pendingConnectConfigId = null
            }
        }
    }

    // Zero-permission SAF file picker for .txt / .json V2Ray configs (capped at 10MB)
    val filePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            val result = runCatching {
                context.contentResolver.openInputStream(uri)?.use { stream ->
                    val maxBytes = 10 * 1024 * 1024
                    val buffer = java.io.ByteArrayOutputStream()
                    val chunk = ByteArray(8192)
                    var totalRead = 0
                    while (true) {
                        val read = stream.read(chunk)
                        if (read == -1) break
                        totalRead += read
                        if (totalRead > maxBytes) error("FILE_TOO_LARGE")
                        buffer.write(chunk, 0, read)
                    }
                    buffer.toString("UTF-8")
                }
            }
            val content = result.getOrNull()
            when {
                result.exceptionOrNull()?.message == "FILE_TOO_LARGE" -> {
                    viewModel.showToastMessage("حجم فایل انتخاب‌شده بیش از ۱۰ مگابایت است")
                }
                content != null -> viewModel.importRawText(content)
                else -> viewModel.showToastMessage("امکان خواندن فایل انتخاب‌شده وجود ندارد")
            }
        }
    }

    fun requestVpnToggle() {
        val vpn = uiState.vpnState
        if (vpn is VpnState.Disconnecting) return
        if (vpn is VpnState.Connected || vpn is VpnState.Connecting) {
            viewModel.stopVpn(context)
            return
        }
        val selected = uiState.selectedConfig
        if (selected == null) {
            viewModel.showToastMessage("ابتدا یک کانفیگ انتخاب یا اضافه کنید")
            return
        }
        pendingConnectConfigId = selected.id

        val needsNotif = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        if (needsNotif) {
            notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            return
        }

        val prepareIntent = VpnService.prepare(context)
        if (prepareIntent != null) {
            vpnPermissionLauncher.launch(prepareIntent)
        } else {
            viewModel.startVpn(context, selected)
            pendingConnectConfigId = null
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val isExpanded = maxWidth >= 600.dp

        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = MaterialTheme.colorScheme.background,
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            bottomBar = {
                if (!isExpanded) {
                    NavigationBar(
                        containerColor = MaterialTheme.colorScheme.surface,
                        tonalElevation = 0.dp
                    ) {
                        AppTab.entries.forEach { tab ->
                            val selected = currentTab == tab
                            NavigationBarItem(
                                selected = selected,
                                onClick = { currentTab = tab },
                                icon = {
                                    Icon(
                                        imageVector = tabIcon(tab, selected),
                                        contentDescription = tabLabel(tab)
                                    )
                                },
                                label = { Text(tabLabel(tab)) },
                                modifier = Modifier.testTag("nav_${tab.route}")
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (isExpanded) {
                    NavigationRail(
                        containerColor = MaterialTheme.colorScheme.surface
                    ) {
                        AppTab.entries.forEach { tab ->
                            val selected = currentTab == tab
                            NavigationRailItem(
                                selected = selected,
                                onClick = { currentTab = tab },
                                icon = {
                                    Icon(
                                        imageVector = tabIcon(tab, selected),
                                        contentDescription = tabLabel(tab)
                                    )
                                },
                                label = { Text(tabLabel(tab)) },
                                modifier = Modifier.testTag("rail_${tab.route}")
                            )
                        }
                    }
                }

                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.TopCenter
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .widthIn(max = 760.dp)
                    ) {
                        when (currentTab) {
                            AppTab.CONNECTION -> ConnectionScreen(
                                uiState = uiState,
                                onToggleConnection = ::requestVpnToggle,
                                onPingSelected = { viewModel.pingSingle(it) },
                                onSelectConfig = { viewModel.selectConfig(it.id) },
                                onPasteImport = { viewModel.importFromClipboard(context) },
                                onOpenTextImport = { showImportDialog = true },
                                onImportFile = {
                                    filePickerLauncher.launch(arrayOf("text/*", "application/json", "*/*"))
                                },
                                onOpenConfigsTab = { currentTab = AppTab.CONFIGS },
                                onViewJson = { cfg ->
                                    jsonPreviewTarget = cfg.remark to viewModel.buildJsonFor(cfg)
                                },
                                isRunningDiagnostic = isRunningDiagnostic,
                                onRunDiagnostic = { viewModel.runConnectionDiagnostic(context) }
                            )

                            AppTab.CONFIGS -> ConfigsScreen(
                                uiState = uiState,
                                onSearchChange = viewModel::setSearchQuery,
                                onFilterChange = viewModel::setFilter,
                                onSortChange = viewModel::setSort,
                                onPingAll = viewModel::pingAll,
                                onPruneFailed = viewModel::pruneFailedNodes,
                                onSelectConfig = {
                                    viewModel.selectConfig(it.id)
                                    viewModel.showToastMessage("سرور «${it.remark}» انتخاب شد")
                                },
                                onPingSingle = { viewModel.pingSingle(it) },
                                onToggleFavorite = { viewModel.toggleFavorite(it) },
                                onEditConfig = { cfg ->
                                    editorTarget = cfg
                                    showEditorDialog = true
                                },
                                onDeleteConfig = { viewModel.deleteConfig(it) },
                                onCopyUri = { cfg ->
                                    val uri = cfg.rawUri.ifBlank { ConfigParser.exportToUri(cfg) }
                                    FormatUtils.copyToClipboard(context, cfg.remark, uri)
                                    viewModel.showToastMessage("لینک کانفیگ کپی شد")
                                },
                                onShareConfig = { cfg ->
                                    val uri = cfg.rawUri.ifBlank { ConfigParser.exportToUri(cfg) }
                                    FormatUtils.shareText(context, cfg.remark, uri)
                                },
                                onViewJson = { cfg ->
                                    jsonPreviewTarget = cfg.remark to viewModel.buildJsonFor(cfg)
                                },
                                onPasteImport = { viewModel.importFromClipboard(context) },
                                onOpenTextImport = { showImportDialog = true },
                                onOpenManualAdd = {
                                    editorTarget = null
                                    showEditorDialog = true
                                },
                                onImportFile = {
                                    filePickerLauncher.launch(arrayOf("text/*", "application/json", "*/*"))
                                }
                            )

                            AppTab.SUBSCRIPTIONS -> SubscriptionsScreen(
                                uiState = uiState,
                                onAddSubscriptionClick = { showAddSubDialog = true },
                                onRefreshSubscription = { viewModel.refreshSubscription(it) },
                                onRefreshAll = viewModel::refreshAllSubscriptions,
                                onCopyUrl = { sub ->
                                    FormatUtils.copyToClipboard(context, sub.name, sub.url)
                                    viewModel.showToastMessage("لینک اشتراک کپی شد")
                                },
                                onDeleteSubscription = { viewModel.deleteSubscription(it) }
                            )

                            AppTab.SETTINGS -> SettingsScreen(
                                settings = uiState.settings,
                                totalConfigs = uiState.configs.size,
                                smartRouteBypassedCount = smartRouteBypassedCount,
                                onDarkModeChange = viewModel::setDarkMode,
                                onRoutingModeChange = viewModel::setRoutingMode,
                                onSmartRouteEnabledChange = viewModel::setSmartRouteEnabled,
                                onManageSmartRouteApps = {
                                    viewModel.loadSmartRouteApps(context)
                                    showSmartRouteDialog = true
                                },
                                onDnsChange = viewModel::setDnsServer,
                                onMuxChange = viewModel::setMuxEnabled,
                                onPingTimeoutChange = viewModel::setPingTimeoutMs,
                                onAutoSortChange = viewModel::setAutoSortByPing,
                                onExportAll = { viewModel.exportAllBase64(context) },
                                onClearAll = viewModel::clearAllConfigs
                            )
                        }
                    }
                }
            }
        }
    }

    if (showImportDialog) {
        ImportTextDialog(
            onDismiss = { showImportDialog = false },
            onImport = viewModel::importRawText
        )
    }

    if (showAddSubDialog) {
        AddSubscriptionDialog(
            onDismiss = { showAddSubDialog = false },
            onAdd = viewModel::addSubscription
        )
    }

    if (showEditorDialog) {
        ConfigEditorDialog(
            initial = editorTarget,
            onDismiss = { showEditorDialog = false },
            onSave = viewModel::saveManualConfig
        )
    }

    jsonPreviewTarget?.let { (title, json) ->
        JsonPreviewDialog(
            title = "${stringResource(R.string.json_preview_title)} — $title",
            json = json,
            onCopy = {
                FormatUtils.copyToClipboard(context, title, json)
                viewModel.showToastMessage("خروجی Xray JSON کپی شد")
            },
            onShare = { FormatUtils.shareText(context, title, json) },
            onDismiss = { jsonPreviewTarget = null }
        )
    }

    if (showSmartRouteDialog) {
        SmartRouteAppsDialog(
            apps = smartRouteApps,
            isLoading = isLoadingSmartRouteApps,
            settings = uiState.settings,
            onToggleApp = viewModel::toggleSmartRouteApp,
            onResetOverrides = viewModel::resetSmartRouteOverrides,
            onDismiss = { showSmartRouteDialog = false }
        )
    }

    diagnosticReport?.let { report ->
        JsonPreviewDialog(
            title = "گزارش عیب‌یابی اتصال",
            json = report,
            onCopy = {
                FormatUtils.copyToClipboard(context, "SayehNet Diagnostic", report)
                viewModel.showToastMessage("گزارش عیب‌یابی کپی شد")
            },
            onShare = { FormatUtils.shareText(context, "SayehNet Diagnostic", report) },
            onDismiss = viewModel::dismissDiagnostic
        )
    }
}

@Composable
private fun tabLabel(tab: AppTab): String = when (tab) {
    AppTab.CONNECTION -> stringResource(R.string.nav_connection)
    AppTab.CONFIGS -> stringResource(R.string.nav_configs)
    AppTab.SUBSCRIPTIONS -> stringResource(R.string.nav_subscriptions)
    AppTab.SETTINGS -> stringResource(R.string.nav_settings)
}

private fun tabIcon(tab: AppTab, selected: Boolean) = when (tab) {
    AppTab.CONNECTION -> if (selected) Icons.Rounded.PowerSettingsNew else Icons.Outlined.PowerSettingsNew
    AppTab.CONFIGS -> if (selected) Icons.Rounded.Dns else Icons.Outlined.Dns
    AppTab.SUBSCRIPTIONS -> if (selected) Icons.Rounded.RssFeed else Icons.Outlined.RssFeed
    AppTab.SETTINGS -> if (selected) Icons.Rounded.Settings else Icons.Outlined.Settings
}
