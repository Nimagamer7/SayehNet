package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.ProxyProtocol
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.ProtoSs
import com.example.ui.theme.ProtoTrojan
import com.example.ui.theme.ProtoVless
import com.example.ui.theme.ProtoVmess
import com.example.ui.theme.RoseError

fun protocolAccentColor(protocol: String): Color = when (ProxyProtocol.fromString(protocol)) {
    ProxyProtocol.VLESS -> ProtoVless
    ProxyProtocol.VMESS -> ProtoVmess
    ProxyProtocol.TROJAN -> ProtoTrojan
    ProxyProtocol.SHADOWSOCKS -> ProtoSs
}

@Composable
fun ProtocolBadge(
    protocol: String,
    modifier: Modifier = Modifier
) {
    val accent = protocolAccentColor(protocol)
    val label = when (ProxyProtocol.fromString(protocol)) {
        ProxyProtocol.SHADOWSOCKS -> "SS"
        else -> ProxyProtocol.fromString(protocol).displayName.uppercase()
    }
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(8.dp),
        color = accent.copy(alpha = 0.14f),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.35f))
    ) {
        Text(
            text = label,
            color = accent,
            fontFamily = JetBrainsMonoFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = 10.sp,
            letterSpacing = 0.5.sp,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
        )
    }
}

@Composable
fun TechChip(
    text: String,
    accent: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(6.dp),
        color = accent.copy(alpha = 0.10f)
    ) {
        Text(
            text = text.uppercase(),
            color = accent,
            fontFamily = JetBrainsMonoFamily,
            fontSize = 10.sp,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
            maxLines = 1
        )
    }
}

@Composable
fun PingBadge(
    latencyMs: Int?,
    isTesting: Boolean,
    modifier: Modifier = Modifier
) {
    val colorTarget = when {
        isTesting -> MaterialTheme.colorScheme.secondary
        latencyMs == null -> MaterialTheme.colorScheme.onSurfaceVariant
        latencyMs < 0 -> RoseError
        latencyMs < 180 -> EmeraldPrimary
        latencyMs < 450 -> AmberWarning
        else -> RoseError
    }
    val tint by animateColorAsState(colorTarget, label = "ping_color")

    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(10.dp),
        color = tint.copy(alpha = 0.12f)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            if (isTesting) {
                CircularProgressIndicator(
                    modifier = Modifier.size(10.dp),
                    strokeWidth = 1.5.dp,
                    color = tint
                )
            } else {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(tint)
                )
            }
            val text = when {
                isTesting -> "…"
                latencyMs == null -> "—"
                latencyMs < 0 -> "تایم‌اوت"
                else -> "${latencyMs} ms"
            }
            CompositionLocalProvider(
                LocalLayoutDirection provides if (latencyMs != null && latencyMs < 0) LayoutDirection.Rtl else LayoutDirection.Ltr
            ) {
                Text(
                    text = text,
                    color = tint,
                    fontFamily = if (latencyMs != null && latencyMs >= 0) JetBrainsMonoFamily else MaterialTheme.typography.labelSmall.fontFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 11.sp,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
fun LtrMonoText(
    text: String,
    color: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    fontSize: TextUnit = 12.sp,
    maxLines: Int = 1,
    modifier: Modifier = Modifier
) {
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Text(
            text = text,
            color = color,
            fontFamily = JetBrainsMonoFamily,
            fontSize = fontSize,
            maxLines = maxLines,
            overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Ltr),
            modifier = modifier
        )
    }
}
