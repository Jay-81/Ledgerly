package com.ledgerly.android.core.sms

import android.content.Intent
import android.provider.Telephony
import com.google.common.truth.Truth.assertThat
import io.mockk.every
import io.mockk.mockk
import org.junit.Test

class SmsPduExtractorTest {

    private fun mockSmsIntent(action: String? = Telephony.Sms.Intents.SMS_RECEIVED_ACTION): Intent {
        return mockk<Intent> {
            every { this@mockk.action } returns action
        }
    }

    @Test
    fun extract_concatenatesMultipartSmsInOrder() {
        val extractor = SmsPduExtractor(
            pduReader = {
                listOf(
                    SmsPduPart("AX-HDFCBK-S", "Your A/c XX1234 is credited ", 1_700_000_000_000L),
                    SmsPduPart("AX-HDFCBK-S", "with Rs. 1,250.00 on 19-12-26 ", 1_700_000_000_000L),
                    SmsPduPart("AX-HDFCBK-S", "via UPI. Ref: 432109876543.", 1_700_000_000_000L)
                )
            }
        )

        val extracted = extractor.extract(mockSmsIntent())

        assertThat(extracted).isNotNull()
        assertThat(extracted!!.originatingAddress).isEqualTo("AX-HDFCBK-S")
        assertThat(extracted.body).isEqualTo(
            "Your A/c XX1234 is credited with Rs. 1,250.00 on 19-12-26 via UPI. Ref: 432109876543."
        )
        assertThat(extracted.timestampMillis).isEqualTo(1_700_000_000_000L)
    }

    @Test
    fun extract_returnsNullForNullOrWrongActionOrBlankBody() {
        val extractor = SmsPduExtractor(
            pduReader = { listOf(SmsPduPart("AX-HDFCBK-S", "   ", 1000L)) }
        )

        assertThat(extractor.extract(null)).isNull()
        assertThat(extractor.extract(mockSmsIntent("android.intent.action.BOOT_COMPLETED"))).isNull()
        assertThat(extractor.extract(mockSmsIntent())).isNull()
    }

    @Test
    fun extract_fallsBackToClockWhenPduTimestampIsZero() {
        val extractor = SmsPduExtractor(
            pduReader = { listOf(SmsPduPart("VM-SBIINB-S", "Credited Rs. 500.00", 0L)) },
            clock = { 1_700_123_456_000L }
        )

        val extracted = extractor.extract(mockSmsIntent())

        assertThat(extracted).isNotNull()
        assertThat(extracted!!.timestampMillis).isEqualTo(1_700_123_456_000L)
    }
}
