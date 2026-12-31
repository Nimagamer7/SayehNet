package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AltRoute
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.NetworkCheck
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.BuildConfig
import com.example.R
import com.example.data.model.AppSettings
import com.example.data.model.PingMode
import com.example.data.model.RoutingMode
import com.example.ui.components.LtrMonoText
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.RoseError
import com.example.util.FormatUtils
import com.example.vpn.XrayCoreBridge

@Composable
fun SettingsScreen(
    settings: AppSettings,
    totalConfigs: Int,
    onDarkModeChange: (Boolean) -> Unit,
    onRoutingModeChange: (RoutingMode) -> Unit,
    onSmartRouteEnabledChange: (Boolean) -> Unit,
    onDnsChange: (String) -> Unit,
    onMuxChange: (Boolean) -> Unit,
    onPingModeChange: (PingMode) -> Unit,
    onPingTimeoutChange: (Int) -> Unit,
    onAutoSortChange: (Boolean) -> Unit,
    onExportAll: () -> Unit,
    onClearAll: () -> Unit,
    modifier: Modifier = Modifier
) {
    var showDnsDialog by remember { mutableStateOf(false) }
    var showClearConfirm by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Column {
                Text(
                    text = stringResource(R.string.nav_settings),
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Text(
                    text = stringResource(R.string.app_tagline),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // Appearance
        item {
            SettingsGroup(title = stringResource(R.string.settings_appearance)) {
                SwitchRow(
                    icon = Icons.Rounded.DarkMode,
                    title = stringResource(R.string.dark_mode),
                    subtitle = stringResource(R.string.dark_mode_desc),
                    checked = settings.darkMode,
                    onCheckedChange = onDarkModeChange,
                    testTag = "dark_mode_switch"
                )
            }
        }

        // Routing & Network
        item {
            SettingsGroup(title = stringResource(R.string.settings_routing)) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(Icons.Rounded.AltRoute, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Text(
                            text = stringResource(R.string.routing_mode),
                            style = MaterialTheme.typography.titleSmall
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        RoutingMode.entries.forEach { mode ->
                            val shortLabel = when (mode) {
                                RoutingMode.GLOBAL -> "همه"
                                RoutingMode.BYPASS_LAN -> "بایپس LAN"
                                RoutingMode.BYPASS_IRAN -> "بایپس ایران"
                            }
                            FilterChip(
                                selected = settings.routingMode == mode,
                                onClick = { onRoutingModeChange(mode) },
                                label = {
                                    Text(
                                        text = shortLabel,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("routing_chip_${mode.key}")
                            )
                        }
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                SwitchRow(
                    icon = Icons.Rounded.AltRoute,
                    title = stringResource(R.string.smart_route_title),
                    subtitle = stringResource(R.string.smart_route_desc),
                    checked = settings.smartRouteEnabled,
                    onCheckedChange = onSmartRouteEnabledChange,
                    testTag = "smart_route_switch"
                )

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                ActionRow(
                    icon = Icons.Rounded.Dns,
                    title = stringResource(R.string.dns_server),
                    subtitle = settings.dnsServer,
                    onClick = { showDnsDialog = true },
                    testTag = "dns_setting_row"
                )

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 14.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Rounded.Tune, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.mtu_label),
                            style = MaterialTheme.typography.titleSmall
                        )
                        Text(
                            text = "1500 (پیش‌فرض ثابت)",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                SwitchRow(
                    icon = Icons.Rounded.Hub,
                    title = stringResource(R.string.mux_label),
                    subtitle = stringResource(R.string.mux_desc),
                    checked = settings.muxEnabled,
                    onCheckedChange = onMuxChange,
                    testTag = "mux_switch"
                )
            }
        }

        // Ping Engine
        item {
            SettingsGroup(title = stringResource(R.string.settings_testing)) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(Icons.Rounded.Timer, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Text(
                            text = "روش تست پینگ",
                            style = MaterialTheme.typography.titleSmall
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        PingMode.entries.forEach { mode ->
                            FilterChip(
                                selected = settings.pingMode == mode,
                                onClick = { onPingModeChange(mode) },
                                label = {
                                    Text(
                                        text = mode.labelFa,
                                        fontFamily = JetBrainsMonoFamily,
                                        maxLines = 1
                                    )
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("ping_mode_${mode.key}")
                            )
                        }
                    }
                    Text(
                        text = if (settings.pingMode == PingMode.REAL_DELAY) {
                            "بررسی واقعی اتصال از طریق generate_204 با تایم‌اوت خودکار هسته Xray"
                        } else {
                            "تست سریع اتصال TCP به آدرس و پورت سرور"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (settings.pingMode == PingMode.TCP) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            listOf(2000 to "2s", 3000 to "3s", 5000 to "5s").forEach { (ms, label) ->
                                FilterChip(
                                    selected = settings.pingTimeoutMs == ms,
                                    onClick = { onPingTimeoutChange(ms) },
                                    label = { Text(label, fontFamily = JetBrainsMonoFamily) },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                SwitchRow(
                    icon = Icons.Rounded.Speed,
                    title = stringResource(R.string.auto_sort_label),
                    subtitle = "پس از پایان تست دسته‌ای، سریع‌ترین سرورها بالا قرار می‌گیرند",
                    checked = settings.autoSortByPing,
                    onCheckedChange = onAutoSortChange,
                    testTag = "auto_sort_switch"
                )
            }
        }

        // Backup & Danger Zone
        item {
            SettingsGroup(title = stringResource(R.string.settings_tools)) {
                ActionRow(
                    icon = Icons.Rounded.Download,
                    title = stringResource(R.string.export_all_title),
                    subtitle = stringResource(R.string.export_all_desc),
                    onClick = onExportAll,
                    testTag = "export_all_row"
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                ActionRow(
                    icon = Icons.Rounded.DeleteForever,
                    title = stringResource(R.string.clear_all_title),
                    subtitle = "${stringResource(R.string.clear_all_desc)} ($totalConfigs سرور)",
                    accent = RoseError,
                    onClick = { if (totalConfigs > 0) showClearConfirm = true },
                    testTag = "clear_all_row"
                )
            }
        }

        // About & Engine Info
        item {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Icon(
                        imageVector = Icons.Rounded.NetworkCheck,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(22.dp)
                    )
                    val xrayVersion = remember { XrayCoreBridge.getXrayCoreVersion() }
                    val hevBundled = remember { XrayCoreBridge.isHevTunnelBundled() }
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = "Sayeh Net • نسخه ${BuildConfig.VERSION_NAME}",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        LtrMonoText(
                            text = if (xrayVersion != null) {
                                "$xrayVersion • hev-socks5-tunnel: ${if (hevBundled) "OK" else "N/A"}"
                            } else {
                                "Cores: bundled from latest GitHub releases on build"
                            },
                            fontSize = 11.sp,
                            maxLines = 2
                        )
                        Text(
                            text = "پشتیبانی کامل از لینک‌ها و فایل‌های VLESS، VMess، Trojan، Shadowsocks و JSON استاندارد Xray (شامل XHTTP و HTTPUpgrade). تست پینگ در دو حالت Real Delay واقعی (هسته Xray) و TCP در دسترس است.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }

    if (showDnsDialog) {
        var dnsText by remember(settings.dnsServer) { mutableStateOf(settings.dnsServer) }
        val isDnsValid = FormatUtils.isValidIpv4Address(dnsText)
        AlertDialog(
            onDismissRequest = { showDnsDialog = false },
            title = { Text(stringResource(R.string.dns_server)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                        OutlinedTextField(
                            value = dnsText,
                            onValueChange = { dnsText = it },
                            singleLine = true,
                            isError = dnsText.isNotBlank() && !isDnsValid,
                            textStyle = MaterialTheme.typography.bodyMedium.copy(
                                fontFamily = JetBrainsMonoFamily,
                                textDirection = TextDirection.Ltr
                            ),
                            supportingText = if (dnsText.isNotBlank() && !isDnsValid) {
                                {
                                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                                        Text("یک آدرس IPv4 معتبر وارد کنید (مثال: 1.1.1.1)")
                                    }
                                }
                            } else null,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf("1.1.1.1", "8.8.8.8", "9.9.9.9").forEach { preset ->
                            FilterChip(
                                selected = dnsText.trim() == preset,
                                onClick = { dnsText = preset },
                                label = {
                                    Text(
                                        text = preset,
                                        fontFamily = JetBrainsMonoFamily,
                                        fontSize = 11.sp,
                                        maxLines = 1
                                    )
                                },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    enabled = isDnsValid,
                    onClick = {
                        onDnsChange(dnsText.trim())
                        showDnsDialog = false
                    }
                ) {
                    Text(stringResource(R.string.save))
                }
            },
            dismissButton = {
                TextButton(onClick = { showDnsDialog = false }) {
                    Text(stringResource(R.string.cancel))
                }
            }
        )
    }

    if (showClearConfirm) {
        AlertDialog(
            onDismissRequest = { showClearConfirm = false },
            icon = { Icon(Icons.Rounded.Info, contentDescription = null, tint = RoseError) },
            title = { Text(stringResource(R.string.confirm_clear_title)) },
            text = { Text(stringResource(R.string.confirm_clear_desc)) },
            confirmButton = {
                Button(
                    onClick = {
                        onClearAll()
                        showClearConfirm = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = RoseError)
                ) {
                    Text(stringResource(R.string.confirm_delete))
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearConfirm = false }) {
                    Text(stringResource(R.string.cancel))
                }
            }
        )
    }
}

@Composable
private fun SettingsGroup(
    title: String,
    content: @Composable () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(horizontal = 4.dp)
        )
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surfaceContainer,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column { content() }
        }
    }
}

@Composable
private fun SwitchRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(horizontal = 14.dp, vertical = 12.dp)
            .testTag(testTag),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.titleSmall)
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun ActionRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    accent: Color = MaterialTheme.colorScheme.primary,
    onClick: () -> Unit,
    testTag: String
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 14.dp)
            .testTag(testTag),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, tint = accent)
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = if (accent == RoseError) RoseError else MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
