package com.example

import android.app.Application
import com.example.data.db.ConfigRepository
import com.example.data.db.SayehDatabase
import com.example.data.network.SubscriptionFetcher
import com.example.data.prefs.AppSettingsRepository

class SayehApp : Application() {
    lateinit var database: SayehDatabase
        private set
    lateinit var repository: ConfigRepository
        private set
    lateinit var settingsRepository: AppSettingsRepository
        private set
    lateinit var subscriptionFetcher: SubscriptionFetcher
        private set

    override fun onCreate() {
        super.onCreate()
        database = SayehDatabase.getInstance(this)
        repository = ConfigRepository(
            configDao = database.proxyConfigDao(),
            subscriptionDao = database.subscriptionDao()
        )
        settingsRepository = AppSettingsRepository(this)
        subscriptionFetcher = SubscriptionFetcher()
    }
}
