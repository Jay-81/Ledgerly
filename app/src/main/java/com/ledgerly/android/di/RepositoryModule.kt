package com.ledgerly.android.di

import com.ledgerly.android.data.backup.BackupRepositoryImpl
import com.ledgerly.android.data.repository.NotificationInboxRepositoryImpl
import com.ledgerly.android.data.repository.TransactionRepositoryImpl
import com.ledgerly.android.data.repository.UserPreferencesRepositoryImpl
import com.ledgerly.android.domain.repository.BackupRepository
import com.ledgerly.android.domain.repository.NotificationInboxRepository
import com.ledgerly.android.domain.repository.TransactionRepository
import com.ledgerly.android.domain.repository.UserPreferencesRepository
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class RepositoryModule {

    @Binds
    @Singleton
    abstract fun bindTransactionRepository(
        impl: TransactionRepositoryImpl
    ): TransactionRepository

    @Binds
    @Singleton
    abstract fun bindUserPreferencesRepository(
        impl: UserPreferencesRepositoryImpl
    ): UserPreferencesRepository

    @Binds
    @Singleton
    abstract fun bindNotificationInboxRepository(
        impl: NotificationInboxRepositoryImpl
    ): NotificationInboxRepository

    @Binds
    @Singleton
    abstract fun bindBackupRepository(
        impl: BackupRepositoryImpl
    ): BackupRepository
}
