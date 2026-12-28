package com.example.util

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.text.format.DateFormat
import java.util.Date
import java.util.Locale

object FormatUtils {

    fun formatBytes(bytes: Long): String {
        if (bytes < 1024L) return "$bytes B"
        val kb = bytes / 1024.0
        if (kb < 1024.0) return String.format(Locale.US, "%.1f KB", kb)
        val mb = kb / 1024.0
        if (mb < 1024.0) return String.format(Locale.US, "%.1f MB", mb)
        val gb = mb / 1024.0
        return String.format(Locale.US, "%.2f GB", gb)
    }

    fun formatSpeed(bps: Long): String = "${formatBytes(bps)}/s"

    fun formatDuration(elapsedMs: Long): String {
        val totalSec = (elapsedMs / 1000L).coerceAtLeast(0L)
        val h = totalSec / 3600L
        val m = (totalSec % 3600L) / 60L
        val s = totalSec % 60L
        return String.format(Locale.US, "%02d:%02d:%02d", h, m, s)
    }

    fun formatDate(timestampMs: Long): String {
        if (timestampMs <= 0L) return "—"
        return DateFormat.format("yyyy/MM/dd", Date(timestampMs)).toString()
    }

    fun formatTimeAgo(timestampMs: Long): String {
        if (timestampMs <= 0L) return "هرگز"
        val diffMin = ((System.currentTimeMillis() - timestampMs) / 60000L).coerceAtLeast(0L)
        return when {
            diffMin < 1 -> "همین الان"
            diffMin < 60 -> "$diffMin دقیقه پیش"
            diffMin < 1440 -> "${diffMin / 60} ساعت پیش"
            else -> formatDate(timestampMs)
        }
    }

    fun copyToClipboard(context: Context, label: String, text: String) {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        clipboard?.setPrimaryClip(ClipData.newPlainText(label, text))
    }

    fun readFromClipboard(context: Context): String {
        return runCatching {
            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            val clip = clipboard?.primaryClip
            if (clip == null || clip.itemCount == 0) return ""
            clip.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
        }.getOrDefault("")
    }

    fun shareText(context: Context, title: String, text: String) {
        runCatching {
            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, text)
            }
            val chooser = Intent.createChooser(sendIntent, title).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(chooser)
        }
    }

    fun isValidIpv4Address(input: String): Boolean {
        val trimmed = input.trim()
        if (trimmed.isEmpty()) return false
        val ipv4 = Regex("""^((25[0-5]|2[0-4]\d|1\d\d|[1-9]?\d)\.){3}(25[0-5]|2[0-4]\d|1\d\d|[1-9]?\d)$""")
        return ipv4.matches(trimmed)
    }

    fun isValidIpAddress(input: String): Boolean {
        val trimmed = input.trim()
        if (trimmed.isEmpty()) return false
        if (isValidIpv4Address(trimmed)) return true
        // Basic IPv6 literal check (must contain ':' and only hex digits/colons/dots)
        if (!trimmed.contains(':') || !Regex("""^[0-9a-fA-F:.]+$""").matches(trimmed)) return false
        return runCatching {
            java.net.InetAddress.getByName(trimmed) is java.net.Inet6Address
        }.getOrDefault(false)
    }
}
