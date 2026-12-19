package com.ledgerly.android.core.notification

import com.google.common.truth.Truth.assertThat
import com.ledgerly.android.core.database.AppDatabase
import com.ledgerly.android.core.database.dao.NotificationInboxDao
import com.ledgerly.android.core.database.dao.TransactionDao
import com.ledgerly.android.core.database.entity.NotificationInboxEntity
import com.ledgerly.android.core.parser.DefaultNotificationNormalizationEngine
import com.ledgerly.android.core.parser.NotificationNormalizationEngine
import com.ledgerly.android.core.parser.dedup.TestDedupTokenProvider
import com.ledgerly.android.core.parser.model.NotificationPayload
import com.ledgerly.android.data.repository.NotificationInboxRepositoryImpl
import com.ledgerly.android.domain.repository.NotificationInboxRepository
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.test.runTest
import org.junit.Test

class NotificationCaptureCoordinatorTest {

    private val sourceFilter = DefaultNotificationSourceFilter()
    private val normalizationEngine: NotificationNormalizationEngine = DefaultNotificationNormalizationEngine()
    private val tokenProvider = TestDedupTokenProvider()

    @Test
    fun processNotification_unsupportedPackage_neverParsesOrPersists() = runTest {
        val mockEngine = mockk<NotificationNormalizationEngine>()
        val mockRepo = mockk<NotificationInboxRepository>()
        val coordinator = NotificationCaptureCoordinator(
            sourceFilter = sourceFilter,
            deliveryDeduplicator = NotificationDeliveryDeduplicator(),
            normalizationEngine = mockEngine,
            inboxRepository = mockRepo
        )

        val payload = NotificationPayload(
            title = "WhatsApp",
            text = "Received ₹500 from Ramesh",
            postTimestamp = 1000L,
            sourcePackage = "com.whatsapp"
        )

        val result = coordinator.processNotification("key-1", payload)

        assertThat(result).isNull()
        coVerify(exactly = 0) { mockRepo.recordParserResult(any()) }
    }

    @Test
    fun processNotification_nonTransactionalOtpAndPromo_areNeverPersisted() = runTest {
        val mockRepo = mockk<NotificationInboxRepository>()
        val coordinator = NotificationCaptureCoordinator(
            sourceFilter = sourceFilter,
            deliveryDeduplicator = NotificationDeliveryDeduplicator(),
            normalizationEngine = normalizationEngine,
            inboxRepository = mockRepo
        )

        val otpPayload = NotificationPayload(
            title = "HDFC Bank",
            text = "Your OTP for transaction of INR 500 is 482910. Do not share.",
            postTimestamp = 1000L,
            sourcePackage = "com.snapwork.hdfc"
        )
        val promoPayload = NotificationPayload(
            title = "Paytm",
            text = "Win Rs 100 cashback on your next recharge now! Use code SAVE100",
            postTimestamp = 1001L,
            sourcePackage = "net.one97.paytm"
        )

        assertThat(coordinator.processNotification("key-otp", otpPayload)).isNull()
        assertThat(coordinator.processNotification("key-promo", promoPayload)).isNull()
        coVerify(exactly = 0) { mockRepo.recordParserResult(any()) }
    }

    @Test
    fun processNotification_unrecognizedAndOrdinaryPersonalMessage_areNeverPersisted() = runTest {
        val mockRepo = mockk<NotificationInboxRepository>()
        val coordinator = NotificationCaptureCoordinator(
            sourceFilter = sourceFilter,
            deliveryDeduplicator = NotificationDeliveryDeduplicator(),
            normalizationEngine = normalizationEngine,
            inboxRepository = mockRepo
        )

        val personalPayload = NotificationPayload(
            title = "Contact Name",
            text = "Hey, reached the shop safely, call me in 10 mins",
            postTimestamp = 1002L,
            sourcePackage = "com.google.android.apps.nbu.paisa.user"
        )

        assertThat(coordinator.processNotification("key-personal", personalPayload)).isNull()
        coVerify(exactly = 0) { mockRepo.recordParserResult(any()) }
    }

    @Test
    fun processNotification_sensitiveDataInSupportedAlert_notPersistedInInbox() = runTest {
        val database = mockk<AppDatabase>(relaxed = true)
        val inboxDao = mockk<NotificationInboxDao>(relaxed = true)
        val transactionDao = mockk<TransactionDao>(relaxed = true)
        val repository = NotificationInboxRepositoryImpl(database, inboxDao, transactionDao, tokenProvider)

        val entitySlot = slot<NotificationInboxEntity>()
        coEvery { inboxDao.getInboxItemsByDedupToken(any()) } returns emptyList()
        coEvery { inboxDao.getItemsInTimeWindow(any(), any()) } returns emptyList()
        coEvery { inboxDao.insertInboxItem(capture(entitySlot)) } returns 42L

        val coordinator = NotificationCaptureCoordinator(
            sourceFilter = sourceFilter,
            deliveryDeduplicator = NotificationDeliveryDeduplicator(),
            normalizationEngine = normalizationEngine,
            inboxRepository = repository
        )

        val payload = NotificationPayload(
            title = "Paid via HDFC",
            text = "Rs. 450.00 debited from A/c 123456789012 on card 4111-2222-3333-8899. Ref 432109876543",
            postTimestamp = 5000L,
            sourcePackage = "com.snapwork.hdfc"
        )

        val insertedId = coordinator.processNotification("key-sensitive", payload)

        assertThat(insertedId).isEqualTo(42L)
        val persisted = entitySlot.captured
        assertThat(persisted.amountInPaise).isEqualTo(45000L)
        assertThat(persisted.explanation).doesNotContain("123456789012")
        assertThat(persisted.explanation).doesNotContain("4111-2222-3333-8899")
        assertThat(persisted.explanation).doesNotContain("432109876543")
        // Original reference ID is replaced by a keyed 64-char HMAC token
        assertThat(persisted.dedupToken).isNotNull()
        assertThat(persisted.dedupToken).isNotEqualTo("432109876543")
        assertThat(persisted.dedupToken).hasLength(64)
    }

    @Test
    fun processNotification_repositoryFailure_doesNotThrowException() = runTest {
        val mockRepo = mockk<NotificationInboxRepository>()
        coEvery { mockRepo.recordParserResult(any()) } throws RuntimeException("DB unavailable")

        val coordinator = NotificationCaptureCoordinator(
            sourceFilter = sourceFilter,
            deliveryDeduplicator = NotificationDeliveryDeduplicator(),
            normalizationEngine = normalizationEngine,
            inboxRepository = mockRepo
        )

        val payload = NotificationPayload(
            title = "Google Pay",
            text = "Received ₹500 from Ramesh via UPI",
            postTimestamp = 1000L,
            sourcePackage = "com.google.android.apps.nbu.paisa.user"
        )

        val result = coordinator.processNotification("key-err", payload)
        assertThat(result).isNull()
    }
}
