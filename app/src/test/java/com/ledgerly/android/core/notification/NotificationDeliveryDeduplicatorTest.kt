package com.ledgerly.android.core.notification

import com.google.common.truth.Truth.assertThat
import com.ledgerly.android.core.parser.model.NotificationPayload
import org.junit.Test

class NotificationDeliveryDeduplicatorTest {

    @Test
    fun shouldProcess_identicalNotificationRedelivery_returnsFalse() {
        var now = 100_000L
        val deduplicator = NotificationDeliveryDeduplicator(clock = { now })
        val payload = NotificationPayload(
            title = "Payment received",
            text = "₹500 received from Ramesh",
            postTimestamp = 100_000L,
            sourcePackage = "com.phonepe.app"
        )

        assertThat(deduplicator.shouldProcess("0|com.phonepe.app|101|null", payload)).isTrue()

        now += 10_000L
        assertThat(deduplicator.shouldProcess("0|com.phonepe.app|101|null", payload)).isFalse()
    }

    @Test
    fun shouldProcess_sameNotificationIdWithDifferentContent_returnsTrue() {
        val deduplicator = NotificationDeliveryDeduplicator(clock = { 100_000L })
        val firstPayload = NotificationPayload(
            title = "Payment received",
            text = "₹500 received from Ramesh",
            postTimestamp = 100_000L,
            sourcePackage = "com.phonepe.app"
        )
        val secondPayload = NotificationPayload(
            title = "Payment received",
            text = "₹500 received from Suresh",
            postTimestamp = 105_000L,
            sourcePackage = "com.phonepe.app"
        )

        assertThat(deduplicator.shouldProcess("0|com.phonepe.app|101|null", firstPayload)).isTrue()
        assertThat(deduplicator.shouldProcess("0|com.phonepe.app|101|null", secondPayload)).isTrue()
    }

    @Test
    fun shouldProcess_differentNotificationKeysWithSameAmount_returnsTrue() {
        val deduplicator = NotificationDeliveryDeduplicator(clock = { 100_000L })
        val firstPayload = NotificationPayload(
            title = "Payment received",
            text = "₹500 received from Ramesh",
            postTimestamp = 100_000L,
            sourcePackage = "com.phonepe.app"
        )
        val secondPayload = NotificationPayload(
            title = "Payment received",
            text = "₹500 received from Ramesh",
            postTimestamp = 101_000L,
            sourcePackage = "com.phonepe.app"
        )

        assertThat(deduplicator.shouldProcess("0|com.phonepe.app|101|null", firstPayload)).isTrue()
        assertThat(deduplicator.shouldProcess("0|com.phonepe.app|102|null", secondPayload)).isTrue()
    }
}
