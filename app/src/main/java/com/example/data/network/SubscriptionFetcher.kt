package com.example.data.network

import com.example.data.db.ProxyConfigEntity
import com.example.data.parser.ConfigParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

data class SubscriptionFetchResult(
    val configs: List<ProxyConfigEntity>,
    val uploadBytes: Long = 0L,
    val downloadBytes: Long = 0L,
    val totalBytes: Long = 0L,
    val expireTimestamp: Long = 0L,
    val profileTitle: String? = null
)

class SubscriptionFetcher {
    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    suspend fun fetch(url: String): Result<SubscriptionFetchResult> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanUrl = url.trim()
            require(cleanUrl.startsWith("https://", ignoreCase = true)) {
                "برای امنیت بیشتر، آدرس اشتراک باید با https:// شروع شود"
            }
            val parsedUrl = cleanUrl.toHttpUrlOrNull()
                ?: error("آدرس اشتراک معتبر نیست")

            val request = Request.Builder()
                .url(parsedUrl)
                .header("User-Agent", "SayehNet/1.0")
                .build()

            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    error("پاسخ نامعتبر سرور (HTTP ${response.code})")
                }
                val rawBytes = response.body?.byteStream()?.use { stream ->
                    val maxBytes = 10 * 1024 * 1024
                    val buffer = java.io.ByteArrayOutputStream()
                    val chunk = ByteArray(8192)
                    var totalRead = 0
                    while (true) {
                        val read = stream.read(chunk)
                        if (read == -1) break
                        totalRead += read
                        if (totalRead > maxBytes) {
                            error("حجم پاسخ اشتراک بیش از حد مجاز است")
                        }
                        buffer.write(chunk, 0, read)
                    }
                    buffer.toString("UTF-8").removePrefix("\uFEFF")
                }.orEmpty()
                val configs = ConfigParser.parseBulk(rawBytes)
                if (configs.isEmpty()) {
                    error("هیچ کانفیگ معتبری در پاسخ اشتراک یافت نشد")
                }

                val userInfo = parseUserInfo(response.header("subscription-userinfo"))
                val titleHeader = response.header("profile-title")?.let { raw ->
                    if (raw.startsWith("base64:", ignoreCase = true)) {
                        ConfigParser.decodeBase64Flexible(raw.substringAfter(":")) ?: raw
                    } else raw
                }

                SubscriptionFetchResult(
                    configs = configs,
                    uploadBytes = userInfo.upload,
                    downloadBytes = userInfo.download,
                    totalBytes = userInfo.total,
                    expireTimestamp = userInfo.expire,
                    profileTitle = titleHeader?.trim()?.takeIf { it.isNotEmpty() }
                )
            }
        }
    }

    private data class UserInfo(
        val upload: Long = 0L,
        val download: Long = 0L,
        val total: Long = 0L,
        val expire: Long = 0L
    )

    private fun parseUserInfo(header: String?): UserInfo {
        if (header.isNullOrBlank()) return UserInfo()
        var upload = 0L
        var download = 0L
        var total = 0L
        var expire = 0L
        header.split(";").forEach { part ->
            val key = part.substringBefore("=").trim().lowercase()
            val value = (part.substringAfter("=", "").trim().toLongOrNull() ?: 0L).coerceAtLeast(0L)
            when (key) {
                "upload" -> upload = value
                "download" -> download = value
                "total" -> total = value
                "expire" -> expire = if (value in 1..9999999999L) value * 1000L else value
            }
        }
        return UserInfo(upload, download, total, expire)
    }
}
