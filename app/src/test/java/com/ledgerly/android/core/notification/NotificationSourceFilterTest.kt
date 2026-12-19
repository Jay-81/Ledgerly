package com.ledgerly.android.core.notification

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class NotificationSourceFilterTest {

    private val filter = DefaultNotificationSourceFilter()

    @Test
    fun isSupported_acceptsSupportedUpiAndBankPackages() {
        assertThat(filter.isSupported("com.google.android.apps.nbu.paisa.user")).isTrue()
        assertThat(filter.isSupported("com.phonepe.app")).isTrue()
        assertThat(filter.isSupported("net.one97.paytm")).isTrue()
        assertThat(filter.isSupported("  COM.PHONEPE.APP  ")).isTrue()
    }

    @Test
    fun isSupported_rejectsUnsupportedMessagingOrSocialPackages() {
        assertThat(filter.isSupported("com.whatsapp")).isFalse()
        assertThat(filter.isSupported("com.instagram.android")).isFalse()
        assertThat(filter.isSupported("com.android.chrome")).isFalse()
    }

    @Test
    fun isSupported_rejectsUnknownPackage() {
        assertThat(filter.isSupported("com.unknown.random.app")).isFalse()
    }

    @Test
    fun isSupported_handlesNullAndBlankSafely() {
        assertThat(filter.isSupported(null)).isFalse()
        assertThat(filter.isSupported("")).isFalse()
        assertThat(filter.isSupported("   ")).isFalse()
    }

    @Test
    fun customSourceList_allowsExtendingProviders() {
        val customFilter = DefaultNotificationSourceFilter(
            supportedSources = listOf(
                SupportedNotificationSource(
                    packageName = "com.custom.bank",
                    providerLabel = "Custom Bank",
                    category = SourceCategory.BANK_APP
                )
            )
        )
        assertThat(customFilter.isSupported("com.custom.bank")).isTrue()
        assertThat(customFilter.isSupported("com.phonepe.app")).isFalse()
    }
}
