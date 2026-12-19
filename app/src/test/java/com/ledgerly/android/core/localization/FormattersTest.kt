package com.ledgerly.android.core.localization

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class FormattersTest {

    @Test
    fun formatPaiseToInr_zeroPaise_returnsFormattedZero() {
        val result = Formatters.formatPaiseToInr(0L)
        assertThat(result).isEqualTo("₹ 0")
    }

    @Test
    fun formatPaiseToInr_wholeRupees_returnsWithoutDecimals() {
        // 150000 paise = 1,500 rupees
        val result = Formatters.formatPaiseToInr(150000L)
        assertThat(result).isEqualTo("₹ 1,500")
    }

    @Test
    fun formatPaiseToInr_withPaise_returnsWithDecimals() {
        // 150050 paise = 1,500.50 rupees
        val result = Formatters.formatPaiseToInr(150050L)
        assertThat(result).isEqualTo("₹ 1,500.50")
    }

    @Test
    fun formatPaiseToInr_negativePaise_returnsNegativeSign() {
        // -50000 paise = -500 rupees
        val result = Formatters.formatPaiseToInr(-50000L)
        assertThat(result).isEqualTo("-₹ 500")
    }

    @Test
    fun formatPaiseToInr_largeAmount_formatsIndianGrouping() {
        // 10000000 paise = 1,00,000 rupees (1 Lakh)
        val result = Formatters.formatPaiseToInr(10000000L)
        assertThat(result).isEqualTo("₹ 1,00,000")
    }

    @Test
    fun formatTimestamp_validTimestamp_returnsNonEmptyString() {
        val now = System.currentTimeMillis()
        val result = Formatters.formatTimestamp(now)
        assertThat(result).isNotEmpty()
    }
}
