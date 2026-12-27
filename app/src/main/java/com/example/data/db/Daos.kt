package com.example.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface ProxyConfigDao {
    @Query("SELECT * FROM proxy_configs ORDER BY isSelected DESC, createdAt DESC")
    fun observeAll(): Flow<List<ProxyConfigEntity>>

    @Query("SELECT * FROM proxy_configs ORDER BY createdAt DESC")
    suspend fun getAllOnce(): List<ProxyConfigEntity>

    @Query("SELECT * FROM proxy_configs WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): ProxyConfigEntity?

    @Query("SELECT * FROM proxy_configs WHERE isSelected = 1 LIMIT 1")
    fun observeSelected(): Flow<ProxyConfigEntity?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(config: ProxyConfigEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(configs: List<ProxyConfigEntity>): List<Long>

    @Update
    suspend fun update(config: ProxyConfigEntity)

    @Query("UPDATE proxy_configs SET isSelected = 0")
    suspend fun clearSelection()

    @Query("UPDATE proxy_configs SET isSelected = 1 WHERE id = :id")
    suspend fun markSelected(id: Long)

    @Transaction
    suspend fun selectOnly(id: Long) {
        clearSelection()
        markSelected(id)
    }

    @Query("UPDATE proxy_configs SET isFavorite = :favorite WHERE id = :id")
    suspend fun setFavorite(id: Long, favorite: Boolean)

    @Query("UPDATE proxy_configs SET latencyMs = :latencyMs, lastTestedAt = :testedAt WHERE id = :id")
    suspend fun updateLatency(id: Long, latencyMs: Int, testedAt: Long)

    @Query("DELETE FROM proxy_configs WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("SELECT * FROM proxy_configs WHERE subscriptionId = :subscriptionId")
    suspend fun getBySubscriptionOnce(subscriptionId: Long): List<ProxyConfigEntity>

    @Query("DELETE FROM proxy_configs WHERE subscriptionId = :subscriptionId")
    suspend fun deleteBySubscription(subscriptionId: Long)

    @Transaction
    suspend fun replaceForSubscription(subscriptionId: Long, newNodes: List<ProxyConfigEntity>) {
        val oldNodes = getBySubscriptionOnce(subscriptionId)
        val oldFavKeys = oldNodes.filter { it.isFavorite }.map { "${it.protocol}|${it.address}|${it.port}|${it.uuidOrPassword}" }.toSet()
        val oldSelectedKey = oldNodes.firstOrNull { it.isSelected }?.let { "${it.protocol}|${it.address}|${it.port}|${it.uuidOrPassword}" }

        deleteBySubscription(subscriptionId)
        var restoredSelected = false
        val tagged = newNodes.map { node ->
            val key = "${node.protocol}|${node.address}|${node.port}|${node.uuidOrPassword}"
            val shouldSelect = !restoredSelected && oldSelectedKey != null && key == oldSelectedKey
            if (shouldSelect) restoredSelected = true
            node.copy(
                subscriptionId = subscriptionId,
                isFavorite = oldFavKeys.contains(key),
                isSelected = shouldSelect
            )
        }
        insertAll(tagged)
    }

    @Query("DELETE FROM proxy_configs WHERE latencyMs = -1")
    suspend fun deleteFailed()

    @Query("DELETE FROM proxy_configs")
    suspend fun deleteAll()
}

@Dao
interface SubscriptionDao {
    @Query("SELECT * FROM subscriptions ORDER BY lastUpdatedAt DESC")
    fun observeAll(): Flow<List<SubscriptionEntity>>

    @Query("SELECT * FROM subscriptions WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): SubscriptionEntity?

    @Query("SELECT * FROM subscriptions")
    suspend fun getAllOnce(): List<SubscriptionEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(subscription: SubscriptionEntity): Long

    @Update
    suspend fun update(subscription: SubscriptionEntity)

    @Query("DELETE FROM subscriptions WHERE id = :id")
    suspend fun deleteById(id: Long)
}
