package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.FileOpen
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.db.ProxyConfigEntity
import com.example.data.model.VpnState
import com.example.ui.MainUiState
import com.example.ui.components.LtrMonoText
import com.example.ui.components.PingBadge
import com.example.ui.components.ProtocolBadge
import com.example.ui.components.TechChip
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.CyanSecondary
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.RoseError
import com.example.util.FormatUtils
import kotlinx.coroutines.delay

@Composable
fun ConnectionScreen(
    uiState: MainUiState,
    onToggleConnection: () -> Unit,
    onPingSelected: (ProxyConfigEntity) -> Unit,
    onSelectConfig: (ProxyConfigEntity) -> Unit,
    onPasteImport: () -> Unit,
    onOpenTextImport: () -> Unit,
    onImportFile: () -> Unit,
    onScanQrCode: () -> Unit,
    onOpenConfigsTab: () -> Unit,
    onShowQrCode: (ProxyConfigEntity) -> Unit,
    modifier: Modifier = Modifier
) {
    val vpn = uiState.vpnState
    val isConnected = vpn is VpnState.Connected
    val isConnecting = vpn is VpnState.Connecting
    val isError = vpn is VpnState.Error

    val connectedSinceMs = (vpn as? VpnState.Connected)?.connectedSinceMs
    var elapsedMs by remember { mutableLongStateOf(0L) }
    LaunchedEffect(connectedSinceMs) {
        if (connectedSinceMs != null) {
            while (true) {
                elapsedMs = (System.currentTimeMillis() - connectedSinceMs).coerceAtLeast(0L)
                delay(1000L)
            }
        } else {
            elapsedMs = 0L
        }
    }

    val quickNodes = remember(uiState.configs) {
        uiState.configs
            .sortedWith(
                compareByDescending<ProxyConfigEntity> { it.isFavorite }
                    .thenBy { if (it.hasValidPing) 0 else 1 }
                    .thenBy { it.latencyMs ?: Int.MAX_VALUE }
            )
            .take(6)
    }

    Box(modifier = modifier.fillMaxSize()) {
        // Subtle atmospheric wave backdrop at top
        if (uiState.settings.darkMode) {
            Image(
                painter = painterResource(id = R.drawable.img_network_aura_1797992682482),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(340.dp)
                    .alpha(if (isConnected) 0.55f else 0.30f)
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(340.dp)
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                MaterialTheme.colorScheme.background.copy(alpha = 0.25f),
                                MaterialTheme.colorScheme.background.copy(alpha = 0.72f),
                                MaterialTheme.colorScheme.background
                            )
                        )
                    )
            )
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Top bar
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                            modifier = Modifier.size(40.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Rounded.VerifiedUser,
                                    contentDescription = stringResource(R.string.app_name),
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        }
                        Column {
                            Text(
                                text = stringResource(R.string.app_name),
                                style = MaterialTheme.typography.titleLarge,
                                color = MaterialTheme.colorScheme.onBackground
                            )
                            Text(
                                text = if (uiState.settings.smartRouteEnabled) {
                                    "${uiState.settings.routingMode.labelFa} • Smart Route"
                                } else {
                                    uiState.settings.routingMode.labelFa
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = if (isConnected) {
                            EmeraldPrimary.copy(alpha = 0.16f)
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerHigh
                        },
                        border = BorderStroke(
                            1.dp,
                            if (isConnected) EmeraldPrimary.copy(alpha = 0.45f)
                            else MaterialTheme.colorScheme.outlineVariant
                        ),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(20.dp))
                            .then(
                                if (!isConnected) Modifier.clickable(onClick = onOpenTextImport) else Modifier
                            )
                            .testTag("routing_status_chip")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = if (isConnected) Icons.Rounded.Public else Icons.Rounded.Add,
                                contentDescription = null,
                                tint = if (isConnected) EmeraldPrimary else MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = if (isConnected) stringResource(R.string.tun_badge) else "افزودن لینک",
                                style = MaterialTheme.typography.labelMedium,
                                color = if (isConnected) EmeraldPrimary else MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }

            // Hero Power Orb
            item {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp, bottom = 4.dp)
                ) {
                    PowerOrbButton(
                        vpnState = vpn,
                        hasSelectedConfig = uiState.selectedConfig != null,
                        onClick = onToggleConnection
                    )

                    Spacer(modifier = Modifier.height(14.dp))

                    val statusText = when (vpn) {
                        is VpnState.Disconnected -> stringResource(R.string.status_disconnected)
                        is VpnState.Connecting -> stringResource(R.string.status_connecting)
                        is VpnState.Connected -> stringResource(R.string.status_connected)
                        is VpnState.Disconnecting -> stringResource(R.string.status_disconnecting)
                        is VpnState.Error -> stringResource(R.string.status_error)
                    }
                    val statusColor = when (vpn) {
                        is VpnState.Connected -> EmeraldPrimary
                        is VpnState.Connecting -> AmberWarning
                        is VpnState.Error -> RoseError
                        else -> MaterialTheme.colorScheme.onSurface
                    }

                    Text(
                        text = statusText,
                        style = MaterialTheme.typography.headlineSmall,
                        color = statusColor,
                        fontWeight = FontWeight.Bold
                    )

                    Spacer(modifier = Modifier.height(4.dp))

                    if (isConnected) {
                        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                            Text(
                                text = FormatUtils.formatDuration(elapsedMs),
                                fontFamily = JetBrainsMonoFamily,
                                fontSize = 20.sp,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                letterSpacing = 1.5.sp
                            )
                        }
                    } else if (isError && vpn is VpnState.Error) {
                        Text(
                            text = vpn.message,
                            style = MaterialTheme.typography.bodySmall,
                            color = RoseError,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(horizontal = 12.dp)
                        )
                    } else {
                        Text(
                            text = if (uiState.selectedConfig != null) {
                                stringResource(R.string.tap_to_connect)
                            } else {
                                "ابتدا یک کانفیگ V2Ray اضافه کنید"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // Live telemetry strip when connected
            item {
                AnimatedVisibility(visible = isConnected) {
                    val connected = vpn as? VpnState.Connected
                    if (connected != null) {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                TelemetryCard(
                                    label = stringResource(R.string.download_label),
                                    speed = FormatUtils.formatSpeed(connected.rxSpeedBps),
                                    total = FormatUtils.formatBytes(connected.rxBytes),
                                    accent = EmeraldPrimary,
                                    icon = Icons.Rounded.ArrowDownward,
                                    modifier = Modifier.weight(1f)
                                )
                                TelemetryCard(
                                    label = stringResource(R.string.upload_label),
                                    speed = FormatUtils.formatSpeed(connected.txSpeedBps),
                                    total = FormatUtils.formatBytes(connected.txBytes),
                                    accent = CyanSecondary,
                                    icon = Icons.Rounded.ArrowUpward,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }
            }

            // Selected Server Card or Empty State
            item {
                val selected = uiState.selectedConfig
                if (selected != null) {
                    SelectedConfigCard(
                        config = selected,
                        isTesting = uiState.testingNodeIds.contains(selected.id),
                        onPing = { onPingSelected(selected) },
                        onSwitch = onOpenConfigsTab,
                        onShowQrCode = { onShowQrCode(selected) }
                    )
                } else {
                    EmptyConnectionCard(
                        onPaste = onPasteImport,
                        onOpenTextImport = onOpenTextImport,
                        onImportFile = onImportFile,
                        onScanQrCode = onScanQrCode
                    )
                }
            }

            // Quick Actions row when configs exist
            if (uiState.configs.isNotEmpty()) {
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilledTonalButton(
                            onClick = onPasteImport,
                            modifier = Modifier
                                .weight(1.15f)
                                .height(48.dp)
                                .testTag("quick_paste_button"),
                            shape = RoundedCornerShape(14.dp),
                            contentPadding = PaddingValues(horizontal = 6.dp)
                        ) {
                            Icon(Icons.Rounded.ContentPaste, contentDescription = null, modifier = Modifier.size(17.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("چسباندن", maxLines = 1, style = MaterialTheme.typography.labelMedium)
                        }
                        FilledTonalButton(
                            onClick = onScanQrCode,
                            modifier = Modifier
                                .weight(0.85f)
                                .height(48.dp)
                                .testTag("quick_qr_import_button"),
                            shape = RoundedCornerShape(14.dp),
                            contentPadding = PaddingValues(horizontal = 6.dp)
                        ) {
                            Icon(Icons.Rounded.QrCodeScanner, contentDescription = null, modifier = Modifier.size(17.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(stringResource(R.string.qr_short), maxLines = 1, style = MaterialTheme.typography.labelMedium)
                        }
                        FilledTonalButton(
                            onClick = onImportFile,
                            modifier = Modifier
                                .weight(0.95f)
                                .height(48.dp)
                                .testTag("quick_file_import_button"),
                            shape = RoundedCornerShape(14.dp),
                            contentPadding = PaddingValues(horizontal = 6.dp)
                        ) {
                            Icon(Icons.Rounded.FileOpen, contentDescription = null, modifier = Modifier.size(17.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("فایل", maxLines = 1, style = MaterialTheme.typography.labelMedium)
                        }
                        FilledTonalButton(
                            onClick = onOpenTextImport,
                            modifier = Modifier
                                .weight(0.95f)
                                .height(48.dp)
                                .testTag("quick_manual_add_button"),
                            shape = RoundedCornerShape(14.dp),
                            contentPadding = PaddingValues(horizontal = 6.dp)
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(17.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("جدید", maxLines = 1, style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
            }

            // Quick Servers Horizontal Carousel
            if (quickNodes.size > 1) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = stringResource(R.string.quick_servers),
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onBackground
                            )
                            TextButton(
                                onClick = onOpenConfigsTab,
                                modifier = Modifier.testTag("see_all_servers_button")
                            ) {
                                Text(stringResource(R.string.see_all))
                            }
                        }

                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            items(quickNodes, key = { it.id }) { node ->
                                val isSelected = node.id == uiState.selectedConfig?.id
                                Surface(
                                    shape = RoundedCornerShape(16.dp),
                                    color = if (isSelected) {
                                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                                    } else {
                                        MaterialTheme.colorScheme.surfaceContainer
                                    },
                                    border = BorderStroke(
                                        1.dp,
                                        if (isSelected) MaterialTheme.colorScheme.primary.copy(alpha = 0.7f)
                                        else MaterialTheme.colorScheme.outlineVariant
                                    ),
                                    modifier = Modifier
                                        .width(196.dp)
                                        .clickable { onSelectConfig(node) }
                                        .testTag("quick_node_${node.id}")
                                ) {
                                    Column(
                                        modifier = Modifier.padding(12.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            ProtocolBadge(node.protocol)
                                            PingBadge(
                                                latencyMs = node.latencyMs,
                                                isTesting = uiState.testingNodeIds.contains(node.id)
                                            )
                                        }
                                        Text(
                                            text = node.remark,
                                            style = MaterialTheme.typography.titleSmall,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        LtrMonoText(
                                            text = "${node.address}:${node.port}",
                                            fontSize = 11.sp
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Honest engine notice card
            item {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Info,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier
                                .padding(top = 2.dp)
                                .size(18.dp)
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = stringResource(R.string.engine_notice_title),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = stringResource(R.string.engine_notice_body),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PowerOrbButton(
    vpnState: VpnState,
    hasSelectedConfig: Boolean,
    onClick: () -> Unit
) {
    val isConnected = vpnState is VpnState.Connected
    val isConnecting = vpnState is VpnState.Connecting
    val isDisconnecting = vpnState is VpnState.Disconnecting
    val isError = vpnState is VpnState.Error
    val orbSurfaceTop = if (isConnected) EmeraldPrimary.copy(alpha = 0.22f) else MaterialTheme.colorScheme.surfaceContainerHigh
    val orbSurfaceBottom = if (isConnected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerLowest

    val targetColor = when {
        isConnected -> EmeraldPrimary
        isConnecting || isDisconnecting -> AmberWarning
        isError -> RoseError
        hasSelectedConfig -> CyanSecondary
        else -> MaterialTheme.colorScheme.outline
    }
    val accentColor by animateColorAsState(
        targetValue = targetColor,
        animationSpec = spring(),
        label = "orb_color"
    )

    val infiniteTransition = rememberInfiniteTransition(label = "orb_pulse")
    val pulseScale by infiniteTransition.animateFloat(
        initialValue = 0.88f,
        targetValue = 1.12f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = if (isConnecting) 900 else 2200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse_scale"
    )
    val rotationAngle by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1400, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "spin"
    )

    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(196.dp)
            .clip(CircleShape)
            .clickable(onClick = onClick)
            .testTag("power_connect_button")
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val center = Offset(size.width / 2f, size.height / 2f)
            val baseRadius = size.minDimension / 2f

            // Ambient outer glow
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        accentColor.copy(alpha = if (isConnected) 0.28f else 0.14f),
                        Color.Transparent
                    ),
                    center = center,
                    radius = baseRadius * (if (isConnected || isConnecting) pulseScale else 0.96f)
                ),
                radius = baseRadius
            )

            // Outer ring
            drawCircle(
                color = accentColor.copy(alpha = if (isConnected) 0.55f else 0.25f),
                radius = baseRadius * 0.80f * (if (isConnected) (0.98f + (pulseScale - 0.88f) * 0.2f) else 1f),
                style = Stroke(width = 2.dp.toPx())
            )

            // Rotating arc while connecting
            if (isConnecting) {
                val arcRadius = baseRadius * 0.80f
                drawArc(
                    color = accentColor,
                    startAngle = rotationAngle,
                    sweepAngle = 95f,
                    useCenter = false,
                    topLeft = Offset(center.x - arcRadius, center.y - arcRadius),
                    size = Size(arcRadius * 2f, arcRadius * 2f),
                    style = Stroke(width = 4.dp.toPx(), cap = StrokeCap.Round)
                )
            }

            // Inner surface circle (theme-aware for both Dark and Light mode)
            drawCircle(
                brush = Brush.verticalGradient(
                    colors = listOf(orbSurfaceTop, orbSurfaceBottom)
                ),
                radius = baseRadius * 0.66f
            )
            drawCircle(
                color = accentColor.copy(alpha = if (isConnected) 0.85f else 0.40f),
                radius = baseRadius * 0.66f,
                style = Stroke(width = if (isConnected) 2.5.dp.toPx() else 1.5.dp.toPx())
            )
        }

        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(
                imageVector = Icons.Rounded.PowerSettingsNew,
                contentDescription = if (isConnected) stringResource(R.string.tap_to_disconnect) else stringResource(R.string.tap_to_connect),
                tint = if (isConnected) EmeraldPrimary else accentColor,
                modifier = Modifier.size(54.dp)
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = when {
                    isConnected -> "قطع"
                    isConnecting -> "صبر…"
                    isDisconnecting -> "قطع…"
                    else -> "اتصال"
                },
                style = MaterialTheme.typography.titleSmall,
                color = if (isConnected) EmeraldPrimary else MaterialTheme.colorScheme.onSurface,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

@Composable
private fun TelemetryCard(
    label: String,
    speed: String,
    total: String,
    accent: Color,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(accent.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = label, tint = accent, modifier = Modifier.size(18.dp))
            }
            Column {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                LtrMonoText(text = speed, color = MaterialTheme.colorScheme.onSurface, fontSize = 13.sp)
                LtrMonoText(text = total, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 10.sp)
            }
        }
    }
}

@Composable
private fun SelectedConfigCard(
    config: ProxyConfigEntity,
    isTesting: Boolean,
    onPing: () -> Unit,
    onSwitch: () -> Unit,
    onShowQrCode: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("selected_config_card"),
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    ProtocolBadge(config.protocol)
                    if (config.isReality) TechChip("REALITY", CyanSecondary)
                    else if (config.isTls) TechChip("TLS", EmeraldPrimary)
                    TechChip(config.network)
                }
                PingBadge(latencyMs = config.latencyMs, isTesting = isTesting)
            }

            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = config.remark,
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                LtrMonoText(
                    text = "${config.address}:${config.port}",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 13.sp
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onPing,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("selected_ping_button"),
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 8.dp)
                ) {
                    Icon(Icons.Rounded.Speed, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(stringResource(R.string.ping_test), maxLines = 1, style = MaterialTheme.typography.labelMedium)
                }
                OutlinedButton(
                    onClick = onShowQrCode,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("selected_qr_button"),
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 8.dp)
                ) {
                    Icon(Icons.Rounded.QrCode2, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(stringResource(R.string.qr_code_button), maxLines = 1, style = MaterialTheme.typography.labelMedium)
                }
                OutlinedButton(
                    onClick = onSwitch,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("switch_server_button"),
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 8.dp)
                ) {
                    Icon(Icons.Rounded.SwapHoriz, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(stringResource(R.string.switch_server), maxLines = 1, style = MaterialTheme.typography.labelMedium)
                }
            }
        }
    }
}

@Composable
private fun EmptyConnectionCard(
    onPaste: () -> Unit,
    onOpenTextImport: () -> Unit,
    onImportFile: () -> Unit,
    onScanQrCode: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Image(
                painter = painterResource(id = R.drawable.img_empty_radar_1797992683459),
                contentDescription = stringResource(R.string.no_server_selected),
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(116.dp)
                    .clip(RoundedCornerShape(22.dp))
            )
            Text(
                text = stringResource(R.string.no_server_selected),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = stringResource(R.string.no_server_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(4.dp))
            Button(
                onClick = onPaste,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("empty_paste_config_button"),
                shape = RoundedCornerShape(14.dp)
            ) {
                Icon(Icons.Rounded.ContentPaste, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text(stringResource(R.string.paste_config))
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = onOpenTextImport,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("ورود دستی")
                }
                OutlinedButton(
                    onClick = onImportFile,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(Icons.Rounded.FileOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("انتخاب فایل")
                }
            }
            OutlinedButton(
                onClick = onScanQrCode,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("empty_qr_import_button"),
                shape = RoundedCornerShape(14.dp)
            ) {
                Icon(Icons.Rounded.QrCodeScanner, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text(stringResource(R.string.import_qr))
            }
        }
    }
}
