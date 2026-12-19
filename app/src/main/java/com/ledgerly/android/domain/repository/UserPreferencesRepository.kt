package com.ledgerly.android.domain.repository

import kotlinx.coroutines.flow.Flow

interface UserPreferencesRepository {
    val selectedLanguage: Flow<String>
    val isOnboardingCompleted: Flow<Boolean>
    suspend fun setLanguage(languageCode: String)
    suspend fun setOnboardingCompleted(completed: Boolean)
}
