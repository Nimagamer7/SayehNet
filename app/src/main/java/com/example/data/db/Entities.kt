package com.example.data.db

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "proxy_configs")
data class ProxyConfigEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val remark: String,
    val protocol: String,
    val address: String,
    val port: Int,
    val uuidOrPassword: String,
    val network: String = "tcp",
    val security: String = "none",
    val sni: String = "",
    val host: String = "",
    val path: String = "",
    val alpn: String = "",
    val fingerprint: String = "",
    val publicKey: String = "",
    val shortId: String = "",
    val spiderX: String = "",
    val flow: String = "",
    val headerType: String = "none",
    val alterId: Int = 0,
    val cipherMethod: String = "auto",
    val rawUri: String = "",
    val subscriptionId: Long? = null,
    val latencyMs: Int? = null,
    val isSelected: Boolean = false,
    val isFavorite: Boolean = false,
    val lastTestedAt: Long = 0L,
    val createdAt: Long = System.currentTimeMillis()
) {
    val isReality: Boolean get() = security.equals("reality", ignoreCase = true)
    val isTls: Boolean get() = security.equals("tls", ignoreCase = true)
    val hasValidPing: Boolean get() = latencyMs != null && latencyMs >= 0
    val isFailedPing: Boolean get() = latencyMs == -1
}

@Entity(tableName = "subscriptions")
data class SubscriptionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val name: String,
    val url: String,
    val uploadBytes: Long = 0L,
    val downloadBytes: Long = 0L,
    val totalBytes: Long = 0L,
    val expireTimestamp: Long = 0L,
    val nodeCount: Int = 0,
    val lastUpdatedAt: Long = System.currentTimeMillis(),
    val lastError: String? = null
)
