package com.ledgerly.android.core.localization

import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat

/**
 * Helper to execute runtime per-app language switching using Android's
 * supported AppCompatDelegate mechanism.
 */
object LocaleHelper {

    fun setAppLocale(languageCode: String) {
        val appLocale = LocaleListCompat.forLanguageTags(languageCode)
        AppCompatDelegate.setApplicationLocales(appLocale)
    }

    fun getCurrentLocaleCode(): String {
        val locales = AppCompatDelegate.getApplicationLocales()
        if (!locales.isEmpty) {
            val code = locales[0]?.language
            if (!code.isNullOrBlank()) return code
        }
        return AppLanguage.DEFAULT.code
    }
}
