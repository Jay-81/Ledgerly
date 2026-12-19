package com.ledgerly.android.di

import com.ledgerly.android.core.notification.NotificationDeliveryDeduplicator
import com.ledgerly.android.core.notification.NotificationPayloadExtractor
import com.ledgerly.android.core.parser.DefaultNotificationNormalizationEngine
import com.ledgerly.android.core.parser.NotificationNormalizationEngine
import com.ledgerly.android.core.parser.dedup.DedupTokenProvider
import com.ledgerly.android.core.parser.dedup.HmacDedupTokenProvider
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class NotificationBindingsModule {

    @Binds
    @Singleton
    abstract fun bindDedupTokenProvider(
        impl: HmacDedupTokenProvider
    ): DedupTokenProvider
}

@Module
@InstallIn(SingletonComponent::class)
object NotificationModule {

    @Provides
    @Singleton
    fun provideNotificationNormalizationEngine(): NotificationNormalizationEngine {
        return DefaultNotificationNormalizationEngine()
    }

    @Provides
    @Singleton
    fun provideNotificationPayloadExtractor(): NotificationPayloadExtractor {
        return NotificationPayloadExtractor()
    }

    @Provides
    @Singleton
    fun provideNotificationDeliveryDeduplicator(): NotificationDeliveryDeduplicator {
        return NotificationDeliveryDeduplicator()
    }
}
