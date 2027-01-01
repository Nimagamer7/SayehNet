package com.example.ui.components

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.R
import com.example.data.db.ProxyConfigEntity
import com.example.data.model.ProxyProtocol
import com.example.ui.theme.JetBrainsMonoFamily
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

@Composable
fun ImportTextDialog(
    onDismiss: () -> Unit,
    onImport: (String) -> Unit
) {
    var input by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.import_dialog_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = stringResource(R.string.import_dialog_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    OutlinedTextField(
                        value = input,
                        onValueChange = { input = it },
                        placeholder = {
                            Text(
                                "vless://...\nvmess://...\ntrojan://...\nss://...",
                                fontFamily = JetBrainsMonoFamily,
                                fontSize = 12.sp
                            )
                        },
                        minLines = 5,
                        maxLines = 8,
                        textStyle = MaterialTheme.typography.bodySmall.copy(
                            fontFamily = JetBrainsMonoFamily,
                            textDirection = TextDirection.Ltr
                        ),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("import_raw_text_field")
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onImport(input)
                    onDismiss()
                },
                enabled = input.isNotBlank(),
                modifier = Modifier.testTag("confirm_import_button")
            ) {
                Text(stringResource(R.string.import_action))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.cancel))
            }
        }
    )
}

@Composable
fun AddSubscriptionDialog(
    onDismiss: () -> Unit,
    onAdd: (name: String, url: String) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var url by remember { mutableStateOf("") }
    val trimmedUrl = url.trim()
    val isUrlValid = trimmedUrl.startsWith("https://", ignoreCase = true) && trimmedUrl.toHttpUrlOrNull() != null
    val showUrlError = trimmedUrl.isNotEmpty() && !isUrlValid

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.add_subscription)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(R.string.sub_name_label)) },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("sub_name_input")
                )
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    OutlinedTextField(
                        value = url,
                        onValueChange = { url = it },
                        label = { Text(stringResource(R.string.sub_url_label)) },
                        placeholder = { Text("https://example.com/sub", fontFamily = JetBrainsMonoFamily) },
                        singleLine = true,
                        isError = showUrlError,
                        supportingText = if (showUrlError) {
                            {
                                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                                    Text("لینک اشتراک باید معتبر باشد و با https:// شروع شود")
                                }
                            }
                        } else null,
                        textStyle = MaterialTheme.typography.bodyMedium.copy(
                            fontFamily = JetBrainsMonoFamily,
                            textDirection = TextDirection.Ltr
                        ),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("sub_url_input")
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onAdd(name, trimmedUrl)
                    onDismiss()
                },
                enabled = isUrlValid,
                modifier = Modifier.testTag("confirm_add_sub_button")
            ) {
                Text(stringResource(R.string.save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.cancel))
            }
        }
    )
}

@Composable
fun ConfigEditorDialog(
    initial: ProxyConfigEntity?,
    onDismiss: () -> Unit,
    onSave: (ProxyConfigEntity) -> Unit
) {
    var remark by remember { mutableStateOf(initial?.remark ?: "") }
    var protocol by remember { mutableStateOf(ProxyProtocol.fromString(initial?.protocol ?: "VLESS")) }
    var address by remember { mutableStateOf(initial?.address ?: "") }
    var port by remember { mutableStateOf((initial?.port ?: 443).toString()) }
    var uuidOrPassword by remember { mutableStateOf(initial?.uuidOrPassword ?: "") }
    var network by remember { mutableStateOf(initial?.network ?: "ws") }
    var security by remember { mutableStateOf(initial?.security ?: "tls") }
    var sni by remember { mutableStateOf(initial?.sni ?: "") }
    var host by remember { mutableStateOf(initial?.host ?: "") }
    var path by remember { mutableStateOf(initial?.path ?: "") }
    var flow by remember { mutableStateOf(initial?.flow ?: "") }
    var pbk by remember { mutableStateOf(initial?.publicKey ?: "") }
    var sid by remember { mutableStateOf(initial?.shortId ?: "") }
    var fp by remember { mutableStateOf(initial?.fingerprint ?: "chrome") }
    var method by remember {
        mutableStateOf(
            initial?.cipherMethod?.takeIf { it.isNotBlank() && it != "none" && it != "auto" }
                ?: "aes-256-gcm"
        )
    }

    val portInt = port.toIntOrNull()
    val portInvalid = port.isNotEmpty() && (portInt == null || portInt !in 1..65535)
    val isValid = address.isNotBlank() &&
        portInt != null && portInt in 1..65535 &&
        uuidOrPassword.isNotBlank() &&
        (protocol != ProxyProtocol.SHADOWSOCKS || method.isNotBlank())

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surfaceContainer,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 24.dp)
                .heightIn(max = 680.dp)
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = if (initial == null) stringResource(R.string.add_config_title) else stringResource(R.string.edit_config_title),
                    style = MaterialTheme.typography.titleLarge
                )

                Column(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(stringResource(R.string.field_protocol), style = MaterialTheme.typography.labelMedium)
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        ProxyProtocol.entries.forEach { p ->
                            FilterChip(
                                selected = protocol == p,
                                onClick = { protocol = p },
                                label = { Text(p.displayName) }
                            )
                        }
                    }

                    OutlinedTextField(
                        value = remark,
                        onValueChange = { remark = it },
                        label = { Text(stringResource(R.string.field_remark)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedTextField(
                                    value = address,
                                    onValueChange = { address = it },
                                    label = { Text(stringResource(R.string.field_address)) },
                                    singleLine = true,
                                    textStyle = MaterialTheme.typography.bodyMedium.copy(
                                        fontFamily = JetBrainsMonoFamily,
                                        textDirection = TextDirection.Ltr
                                    ),
                                    modifier = Modifier.weight(2f)
                                )
                                OutlinedTextField(
                                    value = port,
                                    onValueChange = { port = it.filter { ch -> ch.isDigit() }.take(5) },
                                    label = { Text(stringResource(R.string.field_port)) },
                                    isError = portInvalid,
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    textStyle = MaterialTheme.typography.bodyMedium.copy(
                                        fontFamily = JetBrainsMonoFamily,
                                        textDirection = TextDirection.Ltr
                                    ),
                                    modifier = Modifier.weight(1f)
                                )
                            }

                            OutlinedTextField(
                                value = uuidOrPassword,
                                onValueChange = { uuidOrPassword = it },
                                label = { Text(stringResource(R.string.field_uuid)) },
                                singleLine = true,
                                textStyle = MaterialTheme.typography.bodySmall.copy(
                                    fontFamily = JetBrainsMonoFamily,
                                    textDirection = TextDirection.Ltr
                                ),
                                modifier = Modifier.fillMaxWidth()
                            )

                            if (protocol == ProxyProtocol.SHADOWSOCKS) {
                                OutlinedTextField(
                                    value = method,
                                    onValueChange = { method = it },
                                    label = { Text(stringResource(R.string.field_method)) },
                                    singleLine = true,
                                    textStyle = MaterialTheme.typography.bodySmall.copy(
                                        fontFamily = JetBrainsMonoFamily,
                                        textDirection = TextDirection.Ltr
                                    ),
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }
                    }

                    if (protocol != ProxyProtocol.SHADOWSOCKS) {
                        Text(stringResource(R.string.field_network), style = MaterialTheme.typography.labelMedium)
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            listOf("tcp", "ws", "grpc", "xhttp", "httpupgrade", "h2").forEach { net ->
                                FilterChip(
                                    selected = network.equals(net, ignoreCase = true),
                                    onClick = { network = net },
                                    label = { Text(net.uppercase()) }
                                )
                            }
                        }

                        Text(stringResource(R.string.field_security), style = MaterialTheme.typography.labelMedium)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf("none", "tls", "reality").forEach { sec ->
                                FilterChip(
                                    selected = security.equals(sec, ignoreCase = true),
                                    onClick = {
                                        security = sec
                                        if (sec == "reality" && fp.isBlank()) fp = "chrome"
                                    },
                                    label = { Text(sec.uppercase()) }
                                )
                            }
                        }

                        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                if (security != "none") {
                                    OutlinedTextField(
                                        value = sni,
                                        onValueChange = { sni = it },
                                        label = { Text(stringResource(R.string.field_sni)) },
                                        singleLine = true,
                                        textStyle = MaterialTheme.typography.bodySmall.copy(
                                            fontFamily = JetBrainsMonoFamily,
                                            textDirection = TextDirection.Ltr
                                        ),
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                    OutlinedTextField(
                                        value = fp,
                                        onValueChange = { fp = it },
                                        label = { Text(stringResource(R.string.field_fp)) },
                                        singleLine = true,
                                        textStyle = MaterialTheme.typography.bodySmall.copy(
                                            fontFamily = JetBrainsMonoFamily,
                                            textDirection = TextDirection.Ltr
                                        ),
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }

                                if (security == "reality") {
                                    OutlinedTextField(
                                        value = pbk,
                                        onValueChange = { pbk = it },
                                        label = { Text(stringResource(R.string.field_pbk)) },
                                        singleLine = true,
                                        textStyle = MaterialTheme.typography.bodySmall.copy(
                                            fontFamily = JetBrainsMonoFamily,
                                            textDirection = TextDirection.Ltr
                                        ),
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                    OutlinedTextField(
                                        value = sid,
                                        onValueChange = { sid = it },
                                        label = { Text(stringResource(R.string.field_sid)) },
                                        singleLine = true,
                                        textStyle = MaterialTheme.typography.bodySmall.copy(
                                            fontFamily = JetBrainsMonoFamily,
                                            textDirection = TextDirection.Ltr
                                        ),
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }

                                if (protocol == ProxyProtocol.VLESS) {
                                    OutlinedTextField(
                                        value = flow,
                                        onValueChange = { flow = it },
                                        label = { Text(stringResource(R.string.field_flow)) },
                                        placeholder = { Text("xtls-rprx-vision") },
                                        singleLine = true,
                                        textStyle = MaterialTheme.typography.bodySmall.copy(
                                            fontFamily = JetBrainsMonoFamily,
                                            textDirection = TextDirection.Ltr
                                        ),
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }

                                OutlinedTextField(
                                    value = host,
                                    onValueChange = { host = it },
                                    label = { Text(stringResource(R.string.field_host)) },
                                    singleLine = true,
                                    textStyle = MaterialTheme.typography.bodySmall.copy(
                                        fontFamily = JetBrainsMonoFamily,
                                        textDirection = TextDirection.Ltr
                                    ),
                                    modifier = Modifier.fillMaxWidth()
                                )
                                OutlinedTextField(
                                    value = path,
                                    onValueChange = { path = it },
                                    label = { Text(stringResource(R.string.field_path)) },
                                    singleLine = true,
                                    textStyle = MaterialTheme.typography.bodySmall.copy(
                                        fontFamily = JetBrainsMonoFamily,
                                        textDirection = TextDirection.Ltr
                                    ),
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = onDismiss,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(stringResource(R.string.cancel))
                    }
                    Button(
                        onClick = {
                            val finalPort = portInt ?: 443
                            val isSs = protocol == ProxyProtocol.SHADOWSOCKS
                            val resolvedCipher = when (protocol) {
                                ProxyProtocol.SHADOWSOCKS -> method.trim().ifBlank { "aes-256-gcm" }
                                ProxyProtocol.VMESS -> initial?.cipherMethod
                                    ?.takeIf { initial.protocol.equals("VMESS", true) && it.isNotBlank() }
                                    ?: "auto"
                                ProxyProtocol.VLESS -> initial?.cipherMethod
                                    ?.takeIf { initial.protocol.equals("VLESS", true) && it.isNotBlank() }
                                    ?: "none"
                                ProxyProtocol.TROJAN -> ""
                            }
                            val entity = (initial ?: ProxyConfigEntity(
                                remark = remark.ifBlank { "${address.trim()}:$finalPort" },
                                protocol = protocol.name,
                                address = address.trim(),
                                port = finalPort,
                                uuidOrPassword = uuidOrPassword.trim()
                            )).copy(
                                remark = remark.trim().ifBlank { "${address.trim()}:$finalPort" },
                                protocol = protocol.name,
                                address = address.trim(),
                                port = finalPort,
                                uuidOrPassword = uuidOrPassword.trim(),
                                network = if (isSs) "tcp" else network,
                                security = if (isSs) "none" else security,
                                sni = if (isSs) "" else sni.trim(),
                                host = if (isSs) "" else host.trim(),
                                path = if (isSs) "" else path.trim(),
                                fingerprint = if (isSs) "" else fp.trim(),
                                publicKey = if (isSs) "" else pbk.trim(),
                                shortId = if (isSs) "" else sid.trim(),
                                flow = if (protocol == ProxyProtocol.VLESS) flow.trim() else "",
                                alterId = if (protocol == ProxyProtocol.VMESS) (initial?.alterId ?: 0) else 0,
                                cipherMethod = resolvedCipher
                            )
                            onSave(entity)
                            onDismiss()
                        },
                        enabled = isValid,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("save_config_dialog_button")
                    ) {
                        Text(stringResource(R.string.save))
                    }
                }
            }
        }
    }
}

@Composable
fun JsonPreviewDialog(
    title: String,
    json: String,
    onCopy: () -> Unit,
    onShare: () -> Unit,
    onDismiss: () -> Unit
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surfaceContainer,
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
                .heightIn(max = 640.dp)
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium
                )
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.background,
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                ) {
                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                        Text(
                            text = json,
                            fontFamily = JetBrainsMonoFamily,
                            fontSize = 11.sp,
                            lineHeight = 16.sp,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier
                                .verticalScroll(rememberScrollState())
                                .horizontalScroll(rememberScrollState())
                                .padding(12.dp)
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(onClick = onCopy, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(R.string.copy_json))
                    }
                    OutlinedButton(onClick = onShare, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(R.string.share_config))
                    }
                }
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("بستن")
                }
            }
        }
    }
}

private sealed interface QrState {
    data object Loading : QrState
    data class Ready(val bitmap: Bitmap) : QrState
    data object Error : QrState
}

@Composable
fun QrCodeDialog(
    title: String,
    uri: String,
    onCopy: () -> Unit,
    onShare: () -> Unit,
    onDismiss: () -> Unit
) {
    val qrState by produceState<QrState>(initialValue = QrState.Loading, key1 = uri) {
        value = withContext(Dispatchers.Default) {
            runCatching {
                val size = 768
                val hints = mapOf(
                    EncodeHintType.CHARACTER_SET to "UTF-8",
                    EncodeHintType.MARGIN to 2
                )
                val matrix = QRCodeWriter().encode(uri, BarcodeFormat.QR_CODE, size, size, hints)
                val pixels = IntArray(size * size)
                val black = android.graphics.Color.BLACK
                val white = android.graphics.Color.WHITE
                for (y in 0 until size) {
                    val offset = y * size
                    for (x in 0 until size) {
                        pixels[offset + x] = if (matrix.get(x, y)) black else white
                    }
                }
                val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
                bmp.setPixels(pixels, 0, size, 0, 0, size, size)
                QrState.Ready(bmp)
            }.getOrDefault(QrState.Error)
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surfaceContainer,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 20.dp)
                .testTag("qr_code_dialog")
        ) {
            Column(
                modifier = Modifier.padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = stringResource(R.string.qr_code_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = title,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                // Scannable QR codes require pure black-on-white contrast even in dark mode.
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = Color.White,
                    modifier = Modifier.size(236.dp)
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.padding(12.dp)
                    ) {
                        when (val state = qrState) {
                            QrState.Loading -> CircularProgressIndicator(modifier = Modifier.size(32.dp))
                            is QrState.Ready -> Image(
                                bitmap = state.bitmap.asImageBitmap(),
                                contentDescription = stringResource(R.string.qr_code_cd, title),
                                contentScale = ContentScale.Fit,
                                modifier = Modifier.size(212.dp)
                            )
                            QrState.Error -> Text(
                                text = stringResource(R.string.qr_code_error),
                                style = MaterialTheme.typography.bodySmall,
                                color = Color.Black,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = onCopy,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("qr_copy_button")
                    ) {
                        Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(R.string.copy_uri), maxLines = 1)
                    }
                    OutlinedButton(
                        onClick = onShare,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("qr_share_button")
                    ) {
                        Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(R.string.share_config), maxLines = 1)
                    }
                }

                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("qr_close_button")
                ) {
                    Text("بستن")
                }
            }
        }
    }
}
