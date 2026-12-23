package com.example.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [ProxyConfigEntity::class, SubscriptionEntity::class],
    version = 1,
    exportSchema = false
)
abstract class SayehDatabase : RoomDatabase() {
    abstract fun proxyConfigDao(): ProxyConfigDao
    abstract fun subscriptionDao(): SubscriptionDao

    companion object {
        @Volatile
        private var INSTANCE: SayehDatabase? = null

        fun getInstance(context: Context): SayehDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    SayehDatabase::class.java,
                    "sayehnet.db"
                )
                    .fallbackToDestructiveMigration(true)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
