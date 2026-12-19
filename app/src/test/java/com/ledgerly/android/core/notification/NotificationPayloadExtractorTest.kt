package com.ledgerly.android.core.notification

import android.app.Notification
import android.os.Bundle
import android.service.notification.StatusBarNotification
import com.google.common.truth.Truth.assertThat
import io.mockk.every
import io.mockk.mockk
import org.junit.Test

class NotificationPayloadExtractorTest {

    private val fixedClock = { 1732500000000L }
    private val extractor = NotificationPayloadExtractor(clock = fixedClock)

    @Test
    fun extractFromRawStrings_normalNotification_extractsAllFields() {
        val payload = extractor.extractFromRawStrings(
            packageName = "com.phonepe.app",
            postTime = 1732400000000L,
            channelId = "payments_channel",
            title = "Payment received",
            text = "Short text",
            bigText = "Received ₹500 from Ramesh via PhonePe",
            subText = "UPI"
        )

        assertThat(payload).isNotNull()
        assertThat(payload!!.title).isEqualTo("Payment received")
        assertThat(payload.text).isEqualTo("Received ₹500 from Ramesh via PhonePe")
        assertThat(payload.subText).isEqualTo("UPI")
        assertThat(payload.postTimestamp).isEqualTo(1732400000000L)
        assertThat(payload.sourcePackage).isEqualTo("com.phonepe.app")
        assertThat(payload.channelId).isEqualTo("payments_channel")
    }

    @Test
    fun extractFromRawStrings_missingTitle_extractsWithEmptyTitle() {
        val payload = extractor.extractFromRawStrings(
            packageName = "com.phonepe.app",
            postTime = 1732400000000L,
            channelId = null,
            title = null,
            text = "Received ₹250 from Suresh"
        )

        assertThat(payload).isNotNull()
        assertThat(payload!!.title).isEmpty()
        assertThat(payload.text).isEqualTo("Received ₹250 from Suresh")
    }

    @Test
    fun extractFromRawStrings_missingBody_extractsWithEmptyBodyWhenTitlePresent() {
        val payload = extractor.extractFromRawStrings(
            packageName = "com.phonepe.app",
            postTime = 1732400000000L,
            channelId = null,
            title = "Received ₹300 from Anita",
            text = null,
            bigText = null
        )

        assertThat(payload).isNotNull()
        assertThat(payload!!.title).isEqualTo("Received ₹300 from Anita")
        assertThat(payload.text).isEmpty()
    }

    @Test
    fun extractFromRawStrings_missingSubtext_keepsSubtextNull() {
        val payload = extractor.extractFromRawStrings(
            packageName = "com.phonepe.app",
            postTime = 1732400000000L,
            channelId = null,
            title = "Payment",
            text = "₹100 received",
            subText = "   "
        )

        assertThat(payload).isNotNull()
        assertThat(payload!!.subText).isNull()
    }

    @Test
    fun extractFromRawStrings_missingTimestamp_usesClockFallback() {
        val payload = extractor.extractFromRawStrings(
            packageName = "com.phonepe.app",
            postTime = 0L,
            channelId = null,
            title = "Payment",
            text = "₹100 received"
        )

        assertThat(payload).isNotNull()
        assertThat(payload!!.postTimestamp).isEqualTo(1732500000000L)
    }

    @Test
    fun extractFromRawStrings_emptyNotification_returnsNull() {
        val payload = extractor.extractFromRawStrings(
            packageName = "com.phonepe.app",
            postTime = 1732400000000L,
            channelId = null,
            title = "   ",
            text = "",
            bigText = null
        )

        assertThat(payload).isNull()
    }

    @Test
    fun extract_malformedAndFlaggedNotifications_returnNullSafely() {
        assertThat(extractor.extract(null)).isNull()

        val nullNotifSbn = mockk<StatusBarNotification> {
            every { notification } returns null
        }
        assertThat(extractor.extract(nullNotifSbn)).isNull()

        val ongoingNotif = Notification().apply {
            flags = Notification.FLAG_ONGOING_EVENT
        }
        val ongoingSbn = mockk<StatusBarNotification> {
            every { notification } returns ongoingNotif
            every { packageName } returns "com.phonepe.app"
        }
        assertThat(extractor.extract(ongoingSbn)).isNull()

        val summaryNotif = Notification().apply {
            flags = Notification.FLAG_GROUP_SUMMARY
        }
        val summarySbn = mockk<StatusBarNotification> {
            every { notification } returns summaryNotif
            every { packageName } returns "com.phonepe.app"
        }
        assertThat(extractor.extract(summarySbn)).isNull()

        val emptyExtrasNotif = Notification().apply {
            extras = null
        }
        val emptyExtrasSbn = mockk<StatusBarNotification> {
            every { notification } returns emptyExtrasNotif
            every { packageName } returns "com.phonepe.app"
            every { postTime } returns 1000L
        }
        assertThat(extractor.extract(emptyExtrasSbn)).isNull()
    }

    @Test
    fun extractFromFields_mockedBundleExtras_extractsCorrectly() {
        val bundle = mockk<Bundle> {
            every { getCharSequence(Notification.EXTRA_TITLE) } returns "Paid to Store"
            every { getCharSequence(Notification.EXTRA_TEXT) } returns "Rs 400 paid"
            every { getCharSequence(Notification.EXTRA_BIG_TEXT) } returns null
            every { getCharSequence(Notification.EXTRA_SUB_TEXT) } returns "HDFC"
        }

        val payload = extractor.extractFromFields(
            packageName = "com.snapwork.hdfc",
            postTime = 5000L,
            channelId = "alerts",
            extras = bundle
        )

        assertThat(payload).isNotNull()
        assertThat(payload!!.title).isEqualTo("Paid to Store")
        assertThat(payload.text).isEqualTo("Rs 400 paid")
        assertThat(payload.subText).isEqualTo("HDFC")
    }
}
