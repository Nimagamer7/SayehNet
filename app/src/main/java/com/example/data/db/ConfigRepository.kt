package com.example.data.db

import kotlinx.coroutines.flow.Flow

class ConfigRepository(
    private val configDao: ProxyConfigDao,
    private val subscriptionDao: SubscriptionDao
) {
    val configs: Flow<List<ProxyConfigEntity>> = configDao.observeAll()
    val selectedConfig: Flow<ProxyConfigEntity?> = configDao.observeSelected()
    val subscriptions: Flow<List<SubscriptionEntity>> = subscriptionDao.observeAll()

    suspend fun getAllConfigsOnce(): List<ProxyConfigEntity> = configDao.getAllOnce()
    suspend fun getConfigById(id: Long): ProxyConfigEntity? = configDao.getById(id)

    suspend fun insertConfig(config: ProxyConfigEntity): Long = configDao.insert(config)
    suspend fun insertConfigs(configs: List<ProxyConfigEntity>): List<Long> = configDao.insertAll(configs)
    suspend fun updateConfig(config: ProxyConfigEntity) = configDao.update(config)
    suspend fun selectConfig(id: Long) = configDao.selectOnly(id)
    suspend fun setFavorite(id: Long, favorite: Boolean) = configDao.setFavorite(id, favorite)
    suspend fun updateLatency(id: Long, latencyMs: Int) = configDao.updateLatency(id, latencyMs, System.currentTimeMillis())
    suspend fun deleteConfig(id: Long) = configDao.deleteById(id)
    suspend fun deleteFailed() = configDao.deleteFailed()
    suspend fun deleteAllConfigs() = configDao.deleteAll()

    suspend fun insertSubscription(sub: SubscriptionEntity): Long = subscriptionDao.insert(sub)
    suspend fun updateSubscription(sub: SubscriptionEntity) = subscriptionDao.update(sub)
    suspend fun getSubscriptionById(id: Long): SubscriptionEntity? = subscriptionDao.getById(id)
    suspend fun getAllSubscriptionsOnce(): List<SubscriptionEntity> = subscriptionDao.getAllOnce()

    suspend fun replaceSubscriptionNodes(subscriptionId: Long, nodes: List<ProxyConfigEntity>) {
        configDao.deleteBySubscription(subscriptionId)
        val tagged = nodes.map { it.copy(subscriptionId = subscriptionId) }
        configDao.insertAll(tagged)
    }

    suspend fun deleteSubscription(id: Long, deleteNodes: Boolean = true) {
        if (deleteNodes) {
            configDao.deleteBySubscription(id)
        }
        subscriptionDao.deleteById(id)
    }
}
