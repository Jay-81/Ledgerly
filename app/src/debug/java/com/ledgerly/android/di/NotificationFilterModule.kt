package com.ledgerly.android.di

import com.ledgerly.android.core.notification.NotificationSourceFilter
import com.ledgerly.android.debug.DebugNotificationSourceFilter
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object NotificationFilterModule {

    @Provides
    @Singleton
    fun provideNotificationSourceFilter(): NotificationSourceFilter {
        return DebugNotificationSourceFilter()
    }
}
