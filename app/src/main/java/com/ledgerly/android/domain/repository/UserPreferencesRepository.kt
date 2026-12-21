package com.ledgerly.android.domain.repository

import com.ledgerly.android.domain.model.AppThemeMode
import kotlinx.coroutines.flow.Flow

interface UserPreferencesRepository {
    val selectedLanguage: Flow<String>
    val isOnboardingCompleted: Flow<Boolean>
    val isBankSmsCaptureEnabled: Flow<Boolean>
    val themeMode: Flow<AppThemeMode>
    suspend fun setLanguage(languageCode: String)
    suspend fun setOnboardingCompleted(completed: Boolean)
    suspend fun setBankSmsCaptureEnabled(enabled: Boolean)
    suspend fun setThemeMode(mode: AppThemeMode)
}
