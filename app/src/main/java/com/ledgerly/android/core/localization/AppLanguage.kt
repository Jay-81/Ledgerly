package com.ledgerly.android.core.localization

/**
 * Supported initial languages for Ledgerly merchants.
 */
enum class AppLanguage(
    val code: String,
    val nativeName: String,
    val englishName: String
) {
    TAMIL("ta", "தமிழ்", "Tamil"),
    ENGLISH("en", "English", "English"),
    HINDI("hi", "हिन्दी", "Hindi"),
    TELUGU("te", "తెలుగు", "Telugu"),
    KANNADA("kn", "ಕನ್ನಡ", "Kannada"),
    MALAYALAM("ml", "മലയാളം", "Malayalam");

    companion object {
        val DEFAULT = ENGLISH

        fun fromCode(code: String?): AppLanguage {
            if (code.isNullOrBlank()) return DEFAULT
            return entries.firstOrNull { it.code.equals(code, ignoreCase = true) } ?: DEFAULT
        }
    }
}
