package com.ledgerly.android.core.localization

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class AppLanguageTest {

    @Test
    fun fromCode_validSupportedCodes_returnsCorrectLanguage() {
        assertThat(AppLanguage.fromCode("ta")).isEqualTo(AppLanguage.TAMIL)
        assertThat(AppLanguage.fromCode("en")).isEqualTo(AppLanguage.ENGLISH)
        assertThat(AppLanguage.fromCode("hi")).isEqualTo(AppLanguage.HINDI)
        assertThat(AppLanguage.fromCode("te")).isEqualTo(AppLanguage.TELUGU)
        assertThat(AppLanguage.fromCode("kn")).isEqualTo(AppLanguage.KANNADA)
        assertThat(AppLanguage.fromCode("ml")).isEqualTo(AppLanguage.MALAYALAM)
    }

    @Test
    fun fromCode_caseInsensitive_returnsCorrectLanguage() {
        assertThat(AppLanguage.fromCode("TA")).isEqualTo(AppLanguage.TAMIL)
        assertThat(AppLanguage.fromCode("Hi")).isEqualTo(AppLanguage.HINDI)
    }

    @Test
    fun fromCode_nullOrUnknown_returnsDefaultEnglish() {
        assertThat(AppLanguage.fromCode(null)).isEqualTo(AppLanguage.ENGLISH)
        assertThat(AppLanguage.fromCode("")).isEqualTo(AppLanguage.ENGLISH)
        assertThat(AppLanguage.fromCode("unknown")).isEqualTo(AppLanguage.ENGLISH)
    }

    @Test
    fun allSupportedLanguages_haveValidMetadata() {
        AppLanguage.entries.forEach { lang ->
            assertThat(lang.code).isNotEmpty()
            assertThat(lang.nativeName).isNotEmpty()
            assertThat(lang.englishName).isNotEmpty()
        }
    }
}
