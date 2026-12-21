package com.ledgerly.android.core.notification

import android.app.Notification
import android.os.Bundle
import android.service.notification.StatusBarNotification
import androidx.room.withTransaction
import com.google.common.truth.Truth.assertThat
import com.ledgerly.android.core.database.AppDatabase
import com.ledgerly.android.core.database.dao.NotificationInboxDao
import com.ledgerly.android.core.database.dao.TransactionDao
import com.ledgerly.android.core.database.entity.NotificationInboxEntity
import com.ledgerly.android.core.database.entity.TransactionEntity
import com.ledgerly.android.core.parser.DefaultNotificationNormalizationEngine
import com.ledgerly.android.core.parser.dedup.TestDedupTokenProvider
import com.ledgerly.android.data.repository.NotificationInboxRepositoryImpl
import com.ledgerly.android.domain.model.ReviewStatus
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test

/**
 * End-to-end integration test exercising the full Phase 3.1 -> Phase 2.2 -> Phase 3.5.1 pipeline:
 * [LedgerlyNotificationListenerService] -> [NotificationPayloadExtractor] ->
 * [NotificationCaptureCoordinator] -> [DefaultNotificationSourceFilter] ->
 * [NotificationDeliveryDeduplicator] -> [DefaultNotificationNormalizationEngine] ->
 * [NotificationInboxRepositoryImpl] -> in-memory fake DAOs.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class NotificationCaptureIntegrationTest {

    private lateinit var database: AppDatabase
    private lateinit var fakeInboxDao: InMemoryNotificationInboxDao
    private lateinit var fakeTransactionDao: InMemoryTransactionDao
    private lateinit var repository: NotificationInboxRepositoryImpl
    private lateinit var stateHolder: NotificationListenerStateHolder
    private lateinit var service: LedgerlyNotificationListenerService
    private val tokenProvider = TestDedupTokenProvider()

    @Before
    fun setup() {
        mockkStatic("androidx.room.RoomDatabaseKt")
        database = mockk(relaxed = true)
        coEvery { database.withTransaction(any<suspend () -> Any>()) } coAnswers {
            val block = secondArg<suspend () -> Any>()
            block.invoke()
        }

        fakeInboxDao = InMemoryNotificationInboxDao()
        fakeTransactionDao = InMemoryTransactionDao()
        repository = NotificationInboxRepositoryImpl(database, fakeInboxDao, fakeTransactionDao, tokenProvider)
        stateHolder = NotificationListenerStateHolder()
    }

    private fun createService(dispatcher: kotlinx.coroutines.CoroutineDispatcher): LedgerlyNotificationListenerService {
        return LedgerlyNotificationListenerService().apply {
            payloadExtractor = NotificationPayloadExtractor()
            captureCoordinator = NotificationCaptureCoordinator(
                sourceFilter = DefaultNotificationSourceFilter(),
                deliveryDeduplicator = NotificationDeliveryDeduplicator(),
                normalizationEngine = DefaultNotificationNormalizationEngine(),
                inboxRepository = repository
            )
            stateHolder = this@NotificationCaptureIntegrationTest.stateHolder
            setDispatcherForTesting(dispatcher)
        }
    }

    @Test
    fun syntheticSuccessfulPayment_stagesStructuredFieldsOnly_doesNotAlterLedgerBalanceUntilConfirmed() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        service = createService(dispatcher)
        service.handleListenerConnected()

        val sbn = mockStatusBarNotification(
            packageName = "com.google.android.apps.nbu.paisa.user",
            key = "0|gpay|1001|null",
            postTime = 1_732_500_000_000L,
            title = "Google Pay",
            text = "Received ₹750 from Ramesh via UPI. Ref 432109876543"
        )

        service.handleNotificationPosted(sbn)
        advanceUntilIdle()

        // Staged in notification_inbox as PENDING_REVIEW with structured fields only
        assertThat(fakeInboxDao.items).hasSize(1)
        val staged = fakeInboxDao.items.first()
        assertThat(staged.parseResultType).isEqualTo("SUCCESS")
        assertThat(staged.status).isEqualTo("SUCCESS")
        assertThat(staged.reviewStatus).isEqualTo(ReviewStatus.PENDING_REVIEW.name)
        assertThat(staged.amountInPaise).isEqualTo(75000L)
        assertThat(staged.dedupToken).isEqualTo(tokenProvider.computeToken("432109876543"))
        assertThat(staged.explanation).doesNotContain("432109876543")

        // Authoritative ledger and dashboard balance MUST remain untouched
        assertThat(fakeTransactionDao.transactions).isEmpty()

        // Explicit user confirmation promotes to authoritative ledger
        val txnId = repository.confirmTransaction(staged.id)
        assertThat(txnId).isGreaterThan(0L)
        assertThat(fakeTransactionDao.transactions).hasSize(1)
        assertThat(fakeTransactionDao.transactions.first().amountInPaise).isEqualTo(75000L)
    }

    @Test
    fun pendingFailedAmbiguousUnrecognized_cannotEnterLedgerAndUnrecognizedIsDiscarded() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        service = createService(dispatcher)
        service.handleListenerConnected()

        val fixtures = listOf(
            // Pending payment
            mockStatusBarNotification(
                packageName = "com.phonepe.app",
                key = "0|phonepe|1|null",
                postTime = 1_732_500_010_000L,
                title = "PhonePe",
                text = "Payment of ₹400 to Supplier is pending"
            ),
            // Failed payment
            mockStatusBarNotification(
                packageName = "com.phonepe.app",
                key = "0|phonepe|2|null",
                postTime = 1_732_500_020_000L,
                title = "PhonePe",
                text = "Payment of ₹300 to Supplier failed"
            ),
            // Ambiguous contradictory signals (structured fields only, no raw text)
            mockStatusBarNotification(
                packageName = "com.snapwork.hdfc",
                key = "0|hdfc|3|null",
                postTime = 1_732_500_030_000L,
                title = "HDFC Bank",
                text = "Credited ₹500 and debited ₹500 in A/c XXXX1234"
            ),
            // Unrecognized format (MUST be discarded immediately, never persisted!)
            mockStatusBarNotification(
                packageName = "net.one97.paytm",
                key = "0|paytm|4|null",
                postTime = 1_732_500_040_000L,
                title = "Paytm",
                text = "Monthly summary updated for November"
            )
        )

        fixtures.forEach { service.handleNotificationPosted(it) }
        advanceUntilIdle()

        // Only Pending, Failed, and Ambiguous are staged (3 items); Unrecognized is discarded
        assertThat(fakeInboxDao.items).hasSize(3)
        assertThat(fakeInboxDao.items.none { it.parseResultType == "UNRECOGNIZED" }).isTrue()
        assertThat(fakeTransactionDao.transactions).isEmpty()

        // Even if confirmation is invoked on any of these, the confirmation barrier must reject it
        for (item in fakeInboxDao.items) {
            try {
                repository.confirmTransaction(item.id)
                fail("Expected IllegalStateException for item ${item.id} (${item.parseResultType}/${item.status})")
            } catch (_: IllegalStateException) {
                // Expected rejection
            }
        }

        // Authoritative ledger remains completely empty
        assertThat(fakeTransactionDao.transactions).isEmpty()
    }

    @Test
    fun unsupportedAppOtpPromoAndPersonalMessages_areDiscardedWithZeroPersistence() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        service = createService(dispatcher)
        service.handleListenerConnected()

        val unsupported = mockStatusBarNotification(
            packageName = "com.whatsapp",
            key = "0|wa|1|null",
            postTime = 1_732_500_050_000L,
            title = "Ramesh",
            text = "Received ₹500 from Ramesh"
        )
        val otp = mockStatusBarNotification(
            packageName = "com.snapwork.hdfc",
            key = "0|hdfc|otp|null",
            postTime = 1_732_500_060_000L,
            title = "HDFC Bank",
            text = "Your OTP is 482910 for INR 1,200.00. Do not share."
        )
        val promo = mockStatusBarNotification(
            packageName = "net.one97.paytm",
            key = "0|paytm|promo|null",
            postTime = 1_732_500_065_000L,
            title = "Paytm",
            text = "Flat Rs 50 cashback on mobile recharge now!"
        )
        val personal = mockStatusBarNotification(
            packageName = "com.google.android.apps.nbu.paisa.user",
            key = "0|gpay|chat|null",
            postTime = 1_732_500_068_000L,
            title = "Friend",
            text = "Let us meet at 6pm near the market"
        )

        listOf(unsupported, otp, promo, personal).forEach { service.handleNotificationPosted(it) }
        advanceUntilIdle()

        assertThat(fakeInboxDao.items).isEmpty()
        assertThat(fakeTransactionDao.transactions).isEmpty()
    }

    @Test
    fun sensitiveCredentialsAndRawText_neverPersistInInbox() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        service = createService(dispatcher)
        service.handleListenerConnected()

        val sbn = mockStatusBarNotification(
            packageName = "com.snapwork.hdfc",
            key = "0|hdfc|redaction|null",
            postTime = 1_732_500_070_000L,
            title = "Paid via HDFC A/c 123456789012",
            text = "Rs. 450.00 debited on card 4111-2222-3333-8899. Ref 998877665544"
        )

        service.handleNotificationPosted(sbn)
        advanceUntilIdle()

        assertThat(fakeInboxDao.items).hasSize(1)
        val saved = fakeInboxDao.items.first()
        assertThat(saved.amountInPaise).isEqualTo(45000L)
        assertThat(saved.dedupToken).isEqualTo(tokenProvider.computeToken("998877665544"))
        assertThat(saved.explanation).doesNotContain("123456789012")
        assertThat(saved.explanation).doesNotContain("4111-2222-3333-8899")
        assertThat(saved.explanation).doesNotContain("998877665544")
        assertThat(fakeTransactionDao.transactions).isEmpty()
    }

    @Test
    fun repeatedDeliveryAndListenerReconnect_handledSafely() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        service = createService(dispatcher)
        service.handleListenerConnected()
        assertThat(stateHolder.isConnected.value).isTrue()

        val sbn = mockStatusBarNotification(
            packageName = "com.phonepe.app",
            key = "0|phonepe|dup|null",
            postTime = 1_732_500_080_000L,
            title = "PhonePe",
            text = "Received ₹250 from Anita via UPI"
        )

        service.handleNotificationPosted(sbn)
        service.handleNotificationPosted(sbn) // Duplicate OS delivery
        advanceUntilIdle()
        assertThat(fakeInboxDao.items).hasSize(1)

        // Simulate disconnect and reconnect
        service.handleListenerDisconnected()
        assertThat(stateHolder.isConnected.value).isFalse()

        service.handleListenerConnected()
        assertThat(stateHolder.isConnected.value).isTrue()

        val nextSbn = mockStatusBarNotification(
            packageName = "com.phonepe.app",
            key = "0|phonepe|new|null",
            postTime = 1_732_500_090_000L,
            title = "PhonePe",
            text = "Received ₹350 from Kiran via UPI"
        )
        service.handleNotificationPosted(nextSbn)
        advanceUntilIdle()

        assertThat(fakeInboxDao.items).hasSize(2)
        assertThat(fakeTransactionDao.transactions).isEmpty()
    }

    private fun mockStatusBarNotification(
        packageName: String,
        key: String,
        postTime: Long,
        title: String,
        text: String
    ): StatusBarNotification {
        val bundle = mockk<Bundle> {
            every { getCharSequence(Notification.EXTRA_TITLE) } returns title
            every { getCharSequence(Notification.EXTRA_TEXT) } returns text
            every { getCharSequence(Notification.EXTRA_BIG_TEXT) } returns null
            every { getCharSequence(Notification.EXTRA_SUB_TEXT) } returns null
        }
        val notif = Notification().apply { extras = bundle }
        return mockk {
            every { this@mockk.packageName } returns packageName
            every { this@mockk.key } returns key
            every { this@mockk.postTime } returns postTime
            every { this@mockk.notification } returns notif
        }
    }

    private class InMemoryNotificationInboxDao : NotificationInboxDao {
        private var nextId = 1L
        val items = mutableListOf<NotificationInboxEntity>()
        private val flow = MutableStateFlow<List<NotificationInboxEntity>>(emptyList())

        override fun getAllInboxItems(): Flow<List<NotificationInboxEntity>> = flow

        override fun getPendingReviewItems(): Flow<List<NotificationInboxEntity>> =
            flow.map { list -> list.filter { it.reviewStatus == ReviewStatus.PENDING_REVIEW.name } }

        override suspend fun getInboxItemById(id: Long): NotificationInboxEntity? =
            items.firstOrNull { it.id == id }

        override suspend fun getInboxItemsByDedupToken(dedupToken: String): List<NotificationInboxEntity> =
            items.filter { it.dedupToken == dedupToken }

        override suspend fun getItemsInTimeWindow(startTime: Long, endTime: Long): List<NotificationInboxEntity> =
            items.filter { it.postTimestamp in startTime..endTime }

        override suspend fun insertInboxItem(item: NotificationInboxEntity): Long {
            val id = nextId++
            items.add(item.copy(id = id))
            flow.value = items.toList()
            return id
        }

        override suspend fun updateInboxItem(item: NotificationInboxEntity) {
            val idx = items.indexOfFirst { it.id == item.id }
            if (idx >= 0) {
                items[idx] = item
                flow.value = items.toList()
            }
        }

        override suspend fun updateReviewStatus(id: Long, reviewStatus: String, associatedTransactionId: Long?) {
            val idx = items.indexOfFirst { it.id == id }
            if (idx >= 0) {
                items[idx] = items[idx].copy(
                    reviewStatus = reviewStatus,
                    associatedTransactionId = associatedTransactionId
                )
                flow.value = items.toList()
            }
        }

        override suspend fun markConfirmedAtomic(id: Long): Int {
            val idx = items.indexOfFirst { it.id == id && it.reviewStatus == ReviewStatus.PENDING_REVIEW.name }
            if (idx < 0) return 0
            items[idx] = items[idx].copy(
                reviewStatus = ReviewStatus.CONFIRMED.name,
                associatedTransactionId = null
            )
            flow.value = items.toList()
            return 1
        }

        override suspend fun pruneResolvedInboxItems(cutoffEpoch: Long): Int = 0

        override suspend fun deleteInboxItem(item: NotificationInboxEntity) {
            items.removeIf { it.id == item.id }
            flow.value = items.toList()
        }
        override suspend fun getAllInboxItemsSnapshot(): List<NotificationInboxEntity> = items.toList()
        override suspend fun insertInboxItemAbortOnConflict(item: NotificationInboxEntity): Long = insertInboxItem(item)
        override suspend fun deleteAllInboxItems() {
            items.clear()
            flow.value = emptyList()
        }
    }

    private class InMemoryTransactionDao : TransactionDao {
        private var nextId = 1L
        val transactions = mutableListOf<TransactionEntity>()
        private val flow = MutableStateFlow<List<TransactionEntity>>(emptyList())

        override fun getAllTransactions(): Flow<List<TransactionEntity>> = flow

        override fun getTransactionsInRange(startInclusiveMs: Long, endExclusiveMs: Long): Flow<List<TransactionEntity>> =
            flow.map { list -> list.filter { it.timestamp in startInclusiveMs until endExclusiveMs } }

        override suspend fun insertTransaction(transaction: TransactionEntity): Long {
            val id = nextId++
            transactions.add(transaction.copy(id = id))
            flow.value = transactions.toList()
            return id
        }

        override suspend fun updateTransaction(transaction: TransactionEntity) {
            val idx = transactions.indexOfFirst { it.id == transaction.id }
            if (idx >= 0) {
                transactions[idx] = transaction
                flow.value = transactions.toList()
            }
        }

        override suspend fun deleteTransaction(transaction: TransactionEntity) {
            transactions.removeIf { it.id == transaction.id }
            flow.value = transactions.toList()
        }

        override fun getTotalCreditPaise(): Flow<Long?> =
            flow.map { list -> list.filter { it.type == "CREDIT" }.sumOf { it.amountInPaise } }

        override fun getTotalDebitPaise(): Flow<Long?> =
            flow.map { list -> list.filter { it.type == "DEBIT" }.sumOf { it.amountInPaise } }
        override suspend fun getAllTransactionsSnapshot(): List<TransactionEntity> = transactions.toList()
        override suspend fun insertTransactionAbortOnConflict(transaction: TransactionEntity): Long = insertTransaction(transaction)
        override suspend fun deleteAllTransactions() {
            transactions.clear()
            flow.value = emptyList()
        }
    }
}
