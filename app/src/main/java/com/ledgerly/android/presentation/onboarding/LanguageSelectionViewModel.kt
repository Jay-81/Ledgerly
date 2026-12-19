package com.ledgerly.android.presentation.onboarding

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ledgerly.android.core.localization.AppLanguage
import com.ledgerly.android.core.localization.LocaleHelper
import com.ledgerly.android.domain.repository.UserPreferencesRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class LanguageSelectionViewModel @Inject constructor(
    private val userPreferencesRepository: UserPreferencesRepository
) : ViewModel() {

    private val _selectedLanguage = MutableStateFlow(
        AppLanguage.fromCode(LocaleHelper.getCurrentLocaleCode())
    )
    val selectedLanguage: StateFlow<AppLanguage> = _selectedLanguage.asStateFlow()

    fun selectLanguage(language: AppLanguage) {
        _selectedLanguage.value = language
        LocaleHelper.setAppLocale(language.code)
        viewModelScope.launch {
            userPreferencesRepository.setLanguage(language.code)
        }
    }

    /**
     * Persists the selected language and reports whether this is initial onboarding
     * (so notification permission is only shown once during initial onboarding).
     */
    fun confirmLanguage(onComplete: (isInitialOnboarding: Boolean) -> Unit) {
        val currentLang = _selectedLanguage.value
        LocaleHelper.setAppLocale(currentLang.code)
        viewModelScope.launch {
            userPreferencesRepository.setLanguage(currentLang.code)
            val alreadyCompleted = userPreferencesRepository.isOnboardingCompleted.first()
            onComplete(!alreadyCompleted)
        }
    }
}
