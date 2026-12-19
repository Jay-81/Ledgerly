package com.ledgerly.android.core.database

import androidx.room.Database
import androidx.room.RoomDatabase
import com.ledgerly.android.core.database.dao.NotificationInboxDao
import com.ledgerly.android.core.database.dao.TransactionDao
import com.ledgerly.android.core.database.entity.NotificationInboxEntity
import com.ledgerly.android.core.database.entity.TransactionEntity

@Database(
    entities = [
        TransactionEntity::class,
        NotificationInboxEntity::class
    ],
    version = 3,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun transactionDao(): TransactionDao
    abstract fun notificationInboxDao(): NotificationInboxDao
}
