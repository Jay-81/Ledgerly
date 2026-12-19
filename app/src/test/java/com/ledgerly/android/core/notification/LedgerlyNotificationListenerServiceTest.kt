package com.ledgerly.android.core.notification

import android.app.Notification
import android.content.Context
import android.os.Bundle
import android.service.notification.StatusBarNotification
import com.google.common.truth.Truth.assertThat
import com.ledgerly.android.core.parser.DefaultNotificationNormalizationEngine
import com.ledgerly.android.core.parser.model.ParserResult
import com.ledgerly.android.domain.repository.NotificationInboxRepository
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class LedgerlyNotificationListenerServiceTest {

    @Test
    fun listenerLifecycle_disconnectionAndReconnection_updatesStateSafely() {
        val service = LedgerlyNotificationListenerService()
        val stateHolder = NotificationListenerStateHolder()
        service.stateHolder = stateHolder

        assertThat(stateHolder.isConnected.value).isFalse()

        service.handleListenerConnected()
        assertThat(stateHolder.isConnected.value).isTrue()

        service.handleListenerDisconnected()
        assertThat(stateHolder.isConnected.value).isFalse()

        // Reconnect after disconnect (simulates Android rebinding or app restart)
        service.handleListenerConnected()
        assertThat(stateHolder.isConnected.value).isTrue()

        service.handleListenerDisconnected()
        assertThat(stateHolder.isConnected.value).isFalse()
    }

    @Test
    fun handleNotificationPosted_whenDependenciesUninitialized_doesNotCrash() {
        val service = LedgerlyNotificationListenerService()
        val sbn = mockk<StatusBarNotification>(relaxed = true)

        // Neither payloadExtractor nor captureCoordinator injected
        service.handleNotificationPosted(sbn)
    }

    @Test
    fun handleNotificationPosted_repeatedNotificationUpdates_deduplicatedAtDeliveryLayer() = runTest {
        val testDispatcher = StandardTestDispatcher(testScheduler)
        val mockRepo = mockk<NotificationInboxRepository>()
        coEvery { mockRepo.recordParserResult(any<ParserResult>()) } returns 1L

        val service = LedgerlyNotificationListenerService().apply {
            payloadExtractor = NotificationPayloadExtractor()
            captureCoordinator = NotificationCaptureCoordinator(
                sourceFilter = DefaultNotificationSourceFilter(),
                deliveryDeduplicator = NotificationDeliveryDeduplicator(),
                normalizationEngine = DefaultNotificationNormalizationEngine(),
                inboxRepository = mockRepo
            )
            stateHolder = NotificationListenerStateHolder()
            setDispatcherForTesting(testDispatcher)
        }

        val bundle = mockk<Bundle> {
            every { getCharSequence(Notification.EXTRA_TITLE) } returns "Google Pay"
            every { getCharSequence(Notification.EXTRA_TEXT) } returns "Received ₹500 from Ramesh via UPI"
            every { getCharSequence(Notification.EXTRA_BIG_TEXT) } returns null
            every { getCharSequence(Notification.EXTRA_SUB_TEXT) } returns null
        }
        val notif = Notification().apply { extras = bundle }
        val sbn = mockk<StatusBarNotification> {
            every { notification } returns notif
            every { packageName } returns "com.google.android.apps.nbu.paisa.user"
            every { postTime } returns 1732400000000L
            every { key } returns "0|com.google.android.apps.nbu.paisa.user|44|null"
        }

        service.handleListenerConnected()
        service.handleNotificationPosted(sbn)
        service.handleNotificationPosted(sbn) // Repeated OS update with identical content
        advanceUntilIdle()

        coVerify(exactly = 1) { mockRepo.recordParserResult(any()) }
    }

    @Test
    fun permissionHelper_whenPermissionUnavailable_returnsFalseSafely() {
        val mockContext = mockk<Context> {
            every { packageName } returns "com.ledgerly.android"
            every { contentResolver } throws SecurityException("Settings unavailable")
        }

        assertThat(NotificationPermissionHelper.isNotificationAccessGranted(mockContext)).isFalse()
    }
}
