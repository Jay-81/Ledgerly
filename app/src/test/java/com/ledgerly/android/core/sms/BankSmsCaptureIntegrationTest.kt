package com.ledgerly.android.core.sms

import android.content.Context
import android.content.Intent
import android.provider.Telephony
import androidx.room.withTransaction
import com.google.common.truth.Truth.assertThat
import com.ledgerly.android.core.database.AppDatabase
import com.ledgerly.android.core.database.dao.NotificationInboxDao
import com.ledgerly.android.core.database.dao.TransactionDao
import com.ledgerly.android.core.database.entity.NotificationInboxEntity
import com.ledgerly.android.core.database.entity.TransactionEntity
import com.ledgerly.android.core.notification.DefaultNotificationSourceFilter
import com.ledgerly.android.core.notification.NotificationCaptureCoordinator
import com.ledgerly.android.core.notification.NotificationDeliveryDeduplicator
import com.ledgerly.android.core.parser.DefaultNotificationNormalizationEngine
import com.ledgerly.android.core.parser.dedup.DuplicateMatchConfidence
import com.ledgerly.android.core.parser.dedup.TestDedupTokenProvider
import com.ledgerly.android.core.parser.model.NotificationPayload
import com.ledgerly.android.core.parser.model.SettlementEvidence
import com.ledgerly.android.core.parser.model.TransactionStatus
import com.ledgerly.android.core.parser.sms.BankSmsGrammarRegistry
import com.ledgerly.android.data.repository.NotificationInboxRepositoryImpl
import com.ledgerly.android.domain.model.PaymentMode
import com.ledgerly.android.domain.model.ReviewStatus
import com.ledgerly.android.domain.model.TransactionType
import com.ledgerly.android.domain.repository.UserPreferencesRepository
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class BankSmsCaptureIntegrationTest {

    private lateinit var database: AppDatabase
    private lateinit var fakeInboxDao: InMemoryInboxDao
    private lateinit var fakeTransactionDao: InMemoryTxDao
    private lateinit var repository: NotificationInboxRepositoryImpl
    private lateinit var coordinator: NotificationCaptureCoordinator
    private lateinit var receiver: BankSmsBroadcastReceiver
    private lateinit var context: Context

    private val smsEnabledFlow = MutableStateFlow(true)
    private var permissionGranted = true
    private var currentParts: List<SmsPduPart> = emptyList()
    private val testDispatcher = StandardTestDispatcher()

    @Before
    fun setup() {
        mockkStatic("androidx.room.RoomDatabaseKt")
        database = mockk(relaxed = true)
        coEvery { database.withTransaction(any<suspend () -> Any>()) } coAnswers {
            val block = secondArg<suspend () -> Any>()
            block.invoke()
        }

        fakeInboxDao = InMemoryInboxDao()
        fakeTransactionDao = InMemoryTxDao()
        repository = NotificationInboxRepositoryImpl(
            database = database,
            inboxDao = fakeInboxDao,
            transactionDao = fakeTransactionDao,
            dedupTokenProvider = TestDedupTokenProvider()
        )
        coordinator = NotificationCaptureCoordinator(
            sourceFilter = DefaultNotificationSourceFilter(),
            deliveryDeduplicator = NotificationDeliveryDeduplicator(),
            normalizationEngine = DefaultNotificationNormalizationEngine(),
            inboxRepository = repository,
            bankSmsGrammarRegistry = BankSmsGrammarRegistry()
        )

        val prefs = mockk<UserPreferencesRepository>(relaxed = true)
        every { prefs.isBankSmsCaptureEnabled } returns smsEnabledFlow

        context = mockk(relaxed = true)
        receiver = BankSmsBroadcastReceiver().apply {
            smsPduExtractor = SmsPduExtractor(pduReader = { currentParts })
            senderAllowlist = DefaultBankSmsSenderAllowlist()
            captureCoordinator = coordinator
            userPreferencesRepository = prefs
            ioDispatcher = testDispatcher
            permissionChecker = { permissionGranted }
            smsBuildSupported = true
            goAsyncStarter = { null }
        }
    }

    private fun smsIntent(): Intent = mockk {
        every { action } returns Telephony.Sms.Intents.SMS_RECEIVED_ACTION
    }

    @Test
    fun indianBankCreditAndDebitAndAtmCredit_reachPendingInboxAndConfirmCreatesOneTransaction() = runTest(testDispatcher) {
        // 1. Observed Indian Bank Credit
        currentParts = listOf(
            SmsPduPart(
                originatingAddress = "BV-INDBNK-S",
                messageBody = "Your A/c *3272 is credited with Rs.1.00 on 13-12-26 by RAJA. RRN 634712345678. Available balance is Rs.135.50 - Indian Bank",
                timestampMillis = 1_700_000_000_000L
            )
        )
        receiver.handleSmsReceived(context, smsIntent())
        advanceUntilIdle()

        // 2. Observed Indian Bank Debit
        currentParts = listOf(
            SmsPduPart(
                originatingAddress = "AX-INDBNK-T",
                messageBody = "Sent Rs.1.00 from A/c *3272 on 13-12-26 to KAVITHA. RRN 634798765432. Avl Bal Rs.134.50. Not you? SMS BLOCK 3272 - Indian Bank",
                timestampMillis = 1_700_000_010_000L
            )
        )
        receiver.handleSmsReceived(context, smsIntent())
        advanceUntilIdle()

        // 3. Observed Indian Bank ATM Credit (multipart)
        currentParts = listOf(
            SmsPduPart("BV-INDBNK", "Rs.7,000 credited to Indian Bank A/c XX6327 ", 1_700_000_020_000L),
            SmsPduPart("BV-INDBNK", "through ATM:S1C003942 on 14-12-26 20:10. Avl Bal: Rs.7,634.50.", 1_700_000_020_000L)
        )
        receiver.handleSmsReceived(context, smsIntent())
        advanceUntilIdle()

        assertThat(fakeInboxDao.items).hasSize(3)
        assertThat(fakeInboxDao.items[0].direction).isEqualTo(TransactionType.CREDIT.name)
        assertThat(fakeInboxDao.items[0].amountInPaise).isEqualTo(100L)
        assertThat(fakeInboxDao.items[0].dedupToken).doesNotContain("634712345678")
        assertThat(fakeInboxDao.items[0].explanation).doesNotContain("3272")
        assertThat(fakeInboxDao.items[1].direction).isEqualTo(TransactionType.DEBIT.name)
        assertThat(fakeInboxDao.items[2].amountInPaise).isEqualTo(700_000L)
        assertThat(fakeTransactionDao.transactions).isEmpty()

        // Confirming the credit creates exactly one authoritative ledger transaction
        val creditId = fakeInboxDao.items[0].id
        repository.confirmTransaction(
            inboxId = creditId,
            customPartyName = "RAJA",
            customNote = "Milk",
            customPaymentMode = PaymentMode.BANK
        )
        assertThat(fakeTransactionDao.transactions).hasSize(1)
        assertThat(fakeTransactionDao.transactions.single().amountInPaise).isEqualTo(100L)
        assertThat(fakeInboxDao.items[0].reviewStatus).isEqualTo(ReviewStatus.CONFIRMED.name)
    }

    @Test
    fun otpAndPromotionalAndPersonalAndUnknownSenders_neverReachInbox() = runTest(testDispatcher) {
        currentParts = listOf(
            SmsPduPart("BV-INDBNK-S", "482910 is your OTP for transaction of Rs. 500. Do not share.", 1_700_000_020_000L)
        )
        receiver.handleSmsReceived(context, smsIntent())
        advanceUntilIdle()

        currentParts = listOf(
            SmsPduPart("AX-INDBNK-P", "Special offer! Get a pre-approved loan at 8.5% interest. Apply now!", 1_700_000_030_000L)
        )
        receiver.handleSmsReceived(context, smsIntent())
        advanceUntilIdle()

        currentParts = listOf(
            SmsPduPart("+919876543210", "Your A/c *3272 is credited with Rs.1.00 on 13-12-26 by RAJA.", 1_700_000_040_000L)
        )
        receiver.handleSmsReceived(context, smsIntent())
        advanceUntilIdle()

        currentParts = listOf(
            SmsPduPart("VM-UNKNWN-S", "Your A/c *3272 is credited with Rs.1.00 on 13-12-26 by RAJA.", 1_700_000_050_000L)
        )
        receiver.handleSmsReceived(context, smsIntent())
        advanceUntilIdle()

        assertThat(fakeInboxDao.items).isEmpty()
        assertThat(fakeTransactionDao.transactions).isEmpty()
    }

    @Test
    fun duplicateSmsDelivery_isSuppressedInMemory() = runTest(testDispatcher) {
        currentParts = listOf(
            SmsPduPart(
                "BV-INDBNK-S",
                "Your A/c *3272 is credited with Rs.1.00 on 13-12-26 by RAJA. RRN 112233445566. Available balance is Rs.135.50 - Indian Bank",
                1_700_000_080_000L
            )
        )

        receiver.handleSmsReceived(context, smsIntent())
        advanceUntilIdle()
        receiver.handleSmsReceived(context, smsIntent())
        advanceUntilIdle()

        assertThat(fakeInboxDao.items).hasSize(1)
    }

    @Test
    fun duplicateAcrossSmsAndUpiNotification_isHandledSafely() = runTest(testDispatcher) {
        // 19-12-26 00:00:00 IST
        val ts = 1_797_618_600_000L
        coordinator.processNotification(
            deliveryKey = "upi-key-1",
            payload = NotificationPayload(
                title = "Google Pay",
                text = "Received ₹750 from Asha via UPI. Ref 777888999000",
                postTimestamp = ts,
                sourcePackage = "com.google.android.apps.nbu.paisa.user"
            )
        )

        // Same ref ID, amount, and direction -> deduplicated
        currentParts = listOf(
            SmsPduPart(
                "BV-INDBNK-S",
                "Your A/c *3272 is credited with Rs.750.00 on 19-12-26 by Asha. RRN 777888999000. Available balance is Rs.1000.00 - Indian Bank",
                ts + 2_000L
            )
        )
        receiver.handleSmsReceived(context, smsIntent())
        advanceUntilIdle()
        assertThat(fakeInboxDao.items).hasSize(1)

        // Same ref ID with differing amount -> staged for review
        currentParts = listOf(
            SmsPduPart(
                "BV-INDBNK-S",
                "Your A/c *3272 is credited with Rs.800.00 on 19-12-26 by Asha. RRN 777888999000. Available balance is Rs.1800.00 - Indian Bank",
                ts + 5_000L
            )
        )
        receiver.handleSmsReceived(context, smsIntent())
        advanceUntilIdle()

        assertThat(fakeInboxDao.items).hasSize(2)
        val mappedItems = repository.getAllInboxItems().first()
        val smsItem = mappedItems.first { it.sourcePackage == "sms:bank:indian_bank" }
        assertThat(smsItem.duplicateConfidence).isEqualTo(DuplicateMatchConfidence.HIGH_CONFIDENCE_EXACT)

        // Same ref ID with differing direction (DEBIT collision) -> staged for review, never discarded
        currentParts = listOf(
            SmsPduPart(
                "AX-INDBNK-T",
                "Sent Rs.750.00 from A/c *3272 on 19-12-26 to Asha. RRN 777888999000. Avl Bal Rs.250.00. Not you? SMS BLOCK - Indian Bank",
                ts + 8_000L
            )
        )
        receiver.handleSmsReceived(context, smsIntent())
        advanceUntilIdle()
        assertThat(fakeInboxDao.items).hasSize(3)

        // Different ref ID with same amount and direction -> distinct transaction, never amount-only deduped
        currentParts = listOf(
            SmsPduPart(
                "BV-INDBNK-S",
                "Your A/c *3272 is credited with Rs.750.00 on 19-12-26 by Asha. RRN 111222333444. Available balance is Rs.2550.00 - Indian Bank",
                ts + 10_000L
            )
        )
        receiver.handleSmsReceived(context, smsIntent())
        advanceUntilIdle()
        assertThat(fakeInboxDao.items).hasSize(4)
    }

    @Test
    fun permissionDeniedOrCaptureDisabled_ignoresSmsWhileAppNotificationsStillWork() = runTest(testDispatcher) {
        currentParts = listOf(
            SmsPduPart(
                "BV-INDBNK-S",
                "Your A/c *3272 is credited with Rs.1.00 on 13-12-26 by RAJA. RRN 123123123123. Available balance is Rs.135.50 - Indian Bank",
                1_700_000_110_000L
            )
        )

        permissionGranted = false
        receiver.handleSmsReceived(context, smsIntent())
        advanceUntilIdle()
        assertThat(fakeInboxDao.items).isEmpty()

        permissionGranted = true
        smsEnabledFlow.value = false
        receiver.handleSmsReceived(context, smsIntent())
        advanceUntilIdle()
        assertThat(fakeInboxDao.items).isEmpty()

        coordinator.processNotification(
            deliveryKey = "upi-key-2",
            payload = NotificationPayload(
                title = "PhonePe",
                text = "Received ₹300 from Ravi via UPI",
                postTimestamp = 1_700_000_120_000L,
                sourcePackage = "com.phonepe.app"
            )
        )
        assertThat(fakeInboxDao.items).hasSize(1)
        assertThat(fakeInboxDao.items.single().sourcePackage).isEqualTo("com.phonepe.app")
    }

    @Test
    fun failedPendingRefundReversalAndContradictorySms_areNeverConfirmableIntoLedger() = runTest(testDispatcher) {
        val ts = 1_797_618_700_000L
        val messages = listOf(
            "Your payment of Rs. 500.00 from A/c *3272 has failed." to ts,
            "Your transfer of Rs. 400.00 from A/c *3272 is currently pending." to (ts + 1_000L),
            "Your A/c *3272 is credited with Rs. 300.00 as refund." to (ts + 2_000L),
            "Your A/c *3272 is credited with Rs. 200.00. The transaction has been reversed." to (ts + 3_000L),
            "Your A/c *3272 is credited with Rs.1.00 on 13-12-26 by A. Sent Rs.1.00 from A/c *3272 on 13-12-26 to B." to (ts + 4_000L)
        )

        for ((body, msgTs) in messages) {
            currentParts = listOf(SmsPduPart("BV-INDBNK-S", body, msgTs))
            receiver.handleSmsReceived(context, smsIntent())
            advanceUntilIdle()
        }

        assertThat(fakeInboxDao.items).hasSize(5)
        assertThat(fakeInboxDao.items[0].status).isEqualTo(TransactionStatus.FAILED.name)
        assertThat(fakeInboxDao.items[0].settlementEvidence).isEqualTo(SettlementEvidence.FAILED_SETTLEMENT.name)
        assertThat(fakeInboxDao.items[0].ruleIdentifier).isEqualTo("FAILED_TRANSACTION")

        assertThat(fakeInboxDao.items[1].status).isEqualTo(TransactionStatus.PENDING.name)
        assertThat(fakeInboxDao.items[1].settlementEvidence).isEqualTo(SettlementEvidence.PENDING_SETTLEMENT.name)
        assertThat(fakeInboxDao.items[1].ruleIdentifier).isEqualTo("PENDING_TRANSACTION")

        assertThat(fakeInboxDao.items[2].ruleIdentifier).isEqualTo("REVERSAL_OR_REFUND")
        assertThat(fakeInboxDao.items[3].ruleIdentifier).isEqualTo("REVERSAL_OR_REFUND")
        assertThat(fakeInboxDao.items[4].ruleIdentifier).isEqualTo("CONTRADICTORY_DIRECTION_KEYWORDS")

        for (item in fakeInboxDao.items) {
            var threw = false
            try {
                repository.confirmTransaction(item.id, null, null, PaymentMode.BANK)
            } catch (_: IllegalStateException) {
                threw = true
            }
            assertThat(threw).isTrue()
        }
        assertThat(fakeTransactionDao.transactions).isEmpty()
    }

    private class InMemoryInboxDao : NotificationInboxDao {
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
                items[idx] = items[idx].copy(reviewStatus = reviewStatus, associatedTransactionId = associatedTransactionId)
                flow.value = items.toList()
            }
        }
        override suspend fun markConfirmedAtomic(id: Long): Int {
            val idx = items.indexOfFirst { it.id == id && it.reviewStatus == ReviewStatus.PENDING_REVIEW.name }
            if (idx < 0) return 0
            items[idx] = items[idx].copy(reviewStatus = ReviewStatus.CONFIRMED.name, associatedTransactionId = null)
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

    private class InMemoryTxDao : TransactionDao {
        private var nextId = 1L
        val transactions = mutableListOf<TransactionEntity>()
        private val flow = MutableStateFlow<List<TransactionEntity>>(emptyList())

        override fun getAllTransactions(): Flow<List<TransactionEntity>> = flow
        override fun getTransactionsInRange(startInclusiveMs: Long, endExclusiveMs: Long): Flow<List<TransactionEntity>> =
            flow.map { list -> list.filter { it.timestamp in startInclusiveMs until endExclusiveMs } }
        override fun getTotalCreditPaise(): Flow<Long?> = flow.map { list ->
            list.filter { it.type == TransactionType.CREDIT.name }.sumOf { it.amountInPaise }
        }
        override fun getTotalDebitPaise(): Flow<Long?> = flow.map { list ->
            list.filter { it.type == TransactionType.DEBIT.name }.sumOf { it.amountInPaise }
        }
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
        override suspend fun getAllTransactionsSnapshot(): List<TransactionEntity> = transactions.toList()
        override suspend fun insertTransactionAbortOnConflict(transaction: TransactionEntity): Long = insertTransaction(transaction)
        override suspend fun deleteAllTransactions() {
            transactions.clear()
            flow.value = emptyList()
        }
    }
}
