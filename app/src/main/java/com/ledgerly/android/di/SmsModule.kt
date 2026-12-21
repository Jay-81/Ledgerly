package com.ledgerly.android.di

import com.ledgerly.android.core.parser.sms.BankSmsGrammarRegistry
import com.ledgerly.android.core.sms.BankSmsSenderAllowlist
import com.ledgerly.android.core.sms.DefaultBankSmsSenderAllowlist
import com.ledgerly.android.core.sms.SmsPduExtractor
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object SmsModule {

    @Provides
    @Singleton
    fun provideBankSmsSenderAllowlist(): BankSmsSenderAllowlist {
        return DefaultBankSmsSenderAllowlist()
    }

    @Provides
    @Singleton
    fun provideSmsPduExtractor(): SmsPduExtractor {
        return SmsPduExtractor()
    }

    @Provides
    @Singleton
    fun provideBankSmsGrammarRegistry(): BankSmsGrammarRegistry {
        return BankSmsGrammarRegistry()
    }
}
