package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Android
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.graphics.drawable.toBitmap
import com.example.R
import com.example.data.model.AppSettings
import com.example.ui.theme.EmeraldPrimary
import com.example.vpn.SmartRouteAppItem
import com.example.vpn.SmartRouteDetector
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private enum class SmartRouteFilter(val labelFa: String) {
    DETECTED("ایرانی‌های شناسایی‌شده"),
    BYPASSED("دورزدن فعال"),
    ALL("همه برنامه‌ها")
}

@Composable
fun SmartRouteAppsDialog(
    apps: List<SmartRouteAppItem>,
    isLoading: Boolean,
    settings: AppSettings,
    onToggleApp: (SmartRouteAppItem, Boolean) -> Unit,
    onResetOverrides: () -> Unit,
    onDismiss: () -> Unit
) {
    var query by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf(SmartRouteFilter.DETECTED) }

    fun isBypassed(item: SmartRouteAppItem): Boolean {
        val added = item.packageName in settings.smartRouteAddedPackages
        val excluded = item.packageName in settings.smartRouteExcludedPackages
        return (item.isAutoDetectedIran && !excluded) || added
    }

    val bypassedCount = remember(apps, settings.smartRouteAddedPackages, settings.smartRouteExcludedPackages) {
        apps.count { isBypassed(it) }
    }
    val hasOverrides = settings.smartRouteAddedPackages.isNotEmpty() || settings.smartRouteExcludedPackages.isNotEmpty()

    val filtered = remember(apps, query, filter, settings.smartRouteAddedPackages, settings.smartRouteExcludedPackages) {
        val q = query.trim().lowercase()
        apps.filter { item ->
            val matchesFilter = when (filter) {
                SmartRouteFilter.DETECTED -> item.isAutoDetectedIran
                SmartRouteFilter.BYPASSED -> isBypassed(item)
                SmartRouteFilter.ALL -> true
            }
            val matchesQuery = q.isEmpty() ||
                item.label.lowercase().contains(q) ||
                item.packageName.lowercase().contains(q) ||
                (item.categoryLabel?.lowercase()?.contains(q) == true)
            matchesFilter && matchesQuery
        }.sortedWith(
            compareByDescending<SmartRouteAppItem> { isBypassed(it) }
                .thenByDescending { it.isAutoDetectedIran }
                .thenBy { it.label.lowercase() }
        )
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
                .padding(horizontal = 16.dp, vertical = 24.dp)
                .heightIn(min = 360.dp, max = 680.dp)
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Top
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.smart_route_manage_title),
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = if (isLoading) {
                                "در حال شناسایی برنامه‌های نصب‌شده…"
                            } else {
                                "$bypassedCount برنامه به‌صورت مستقیم (بدون VPN) باز می‌شوند"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (hasOverrides) {
                        TextButton(
                            onClick = onResetOverrides,
                            modifier = Modifier.testTag("smart_route_reset_button")
                        ) {
                            Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.size(4.dp))
                            Text("بازنشانی")
                        }
                    }
                }

                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text(stringResource(R.string.smart_route_search_hint)) },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                    trailingIcon = {
                        if (query.isNotEmpty()) {
                            IconButton(onClick = { query = "" }) {
                                Icon(Icons.Rounded.Clear, contentDescription = "پاک کردن جستجو")
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = MaterialTheme.colorScheme.background,
                        unfocusedContainerColor = MaterialTheme.colorScheme.background,
                        unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("smart_route_search_input")
                )

                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(SmartRouteFilter.entries) { f ->
                        FilterChip(
                            selected = filter == f,
                            onClick = { filter = f },
                            label = {
                                Text(
                                    text = f.labelFa,
                                    style = MaterialTheme.typography.labelMedium,
                                    maxLines = 1
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                            ),
                            modifier = Modifier.testTag("smart_route_filter_${f.name.lowercase()}")
                        )
                    }
                }

                if (isLoading) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator()
                    }
                } else if (filtered.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .padding(24.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = when (filter) {
                                SmartRouteFilter.DETECTED -> "برنامه ایرانی شناخته‌شده‌ای پیدا نشد.\nاز تب «همه برنامه‌ها» می‌توانید هر برنامه‌ای را دستی اضافه کنید."
                                SmartRouteFilter.BYPASSED -> "هیچ برنامه‌ای در لیست دورزدن فعال نیست."
                                SmartRouteFilter.ALL -> "برنامه‌ای مطابق جستجو پیدا نشد."
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        contentPadding = PaddingValues(vertical = 4.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(filtered, key = { it.packageName }) { item ->
                            val checked = isBypassed(item)
                            SmartRouteAppRow(
                                item = item,
                                checked = checked,
                                onToggle = { next -> onToggleApp(item, next) }
                            )
                        }
                    }
                }

                Button(
                    onClick = onDismiss,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("smart_route_done_button"),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Text("بستن")
                }
            }
        }
    }
}

@Composable
private fun SmartRouteAppRow(
    item: SmartRouteAppItem,
    checked: Boolean,
    onToggle: (Boolean) -> Unit
) {
    val context = LocalContext.current
    val iconBitmap by produceState<ImageBitmap?>(initialValue = null, key1 = item.packageName) {
        value = withContext(Dispatchers.IO) {
            SmartRouteDetector.loadAppIcon(context, item.packageName)?.let { drawable ->
                runCatching { drawable.toBitmap(96, 96).asImageBitmap() }.getOrNull()
            }
        }
    }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = if (checked) {
            EmeraldPrimary.copy(alpha = 0.08f)
        } else {
            MaterialTheme.colorScheme.background
        },
        border = BorderStroke(
            1.dp,
            if (checked) EmeraldPrimary.copy(alpha = 0.35f) else MaterialTheme.colorScheme.outlineVariant
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable { onToggle(!checked) }
            .testTag("smart_route_app_${item.packageName}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (iconBitmap != null) {
                Image(
                    bitmap = iconBitmap!!,
                    contentDescription = item.label,
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(10.dp))
                )
            } else {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Rounded.Android,
                        contentDescription = item.label,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = item.label,
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (item.categoryLabel != null) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = EmeraldPrimary.copy(alpha = 0.14f)
                        ) {
                            Text(
                                text = item.categoryLabel,
                                style = MaterialTheme.typography.labelSmall,
                                color = EmeraldPrimary,
                                fontSize = 10.sp,
                                maxLines = 1,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                }
                LtrMonoText(text = item.packageName, fontSize = 10.sp)
            }

            Switch(
                checked = checked,
                onCheckedChange = onToggle
            )
        }
    }
}
