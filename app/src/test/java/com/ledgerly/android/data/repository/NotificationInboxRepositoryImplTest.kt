package com.ledgerly.android.data.repository

import androidx.room.withTransaction
import app.cash.turbine.test
import com.google.common.truth.Truth.assertThat
import com.ledgerly.android.core.database.AppDatabase
import com.ledgerly.android.core.database.dao.NotificationInboxDao
import com.ledgerly.android.core.database.dao.TransactionDao
import com.ledgerly.android.core.database.entity.NotificationInboxEntity
import com.ledgerly.android.core.parser.dedup.DuplicateMatchConfidence
import com.ledgerly.android.core.parser.dedup.TestDedupTokenProvider
import com.ledgerly.android.core.parser.model.AmbiguityReason
import com.ledgerly.android.core.parser.model.CandidateTransaction
import com.ledgerly.android.core.parser.model.NonTransactionalCategory
import com.ledgerly.android.core.parser.model.NonTransactionalDiagnostics
import com.ledgerly.android.core.parser.model.NotificationPayload
import com.ledgerly.android.core.parser.model.ParsedPaymentMode
import com.ledgerly.android.core.parser.model.ParsedTransaction
import com.ledgerly.android.core.parser.model.ParserResult
import com.ledgerly.android.core.parser.model.SettlementEvidence
import com.ledgerly.android.core.parser.model.TransactionDirection
import com.ledgerly.android.core.parser.model.TransactionStatus
import com.ledgerly.android.core.parser.model.UnrecognizedReason
import com.ledgerly.android.domain.model.PaymentMode
import com.ledgerly.android.domain.model.ReviewStatus
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.slot
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test

class NotificationInboxRepositoryImplTest {

    private val database: AppDatabase = mockk(relaxed = true)
    private val inboxDao: NotificationInboxDao = mockk(relaxed = true)
    private val transactionDao: TransactionDao = mockk(relaxed = true)
    private val tokenProvider = TestDedupTokenProvider()
    private lateinit var repository: NotificationInboxRepositoryImpl

    @Before
    fun setup() {
        mockkStatic("androidx.room.RoomDatabaseKt")
        coEvery { database.withTransaction(any<suspend () -> Any>()) } coAnswers {
            val block = secondArg<suspend () -> Any>()
            block.invoke()
        }
        repository = NotificationInboxRepositoryImpl(database, inboxDao, transactionDao, tokenProvider)
    }

    @Test
    fun getPendingReviewItems_emitsMappedDomainList() = runTest {
        val entity = NotificationInboxEntity(
            id = 1L,
            postTimestamp = 1000L,
            sourcePackage = "com.google.android.apps.nbu.paisa.user",
            direction = "CREDIT",
            amountInPaise = 50000L,
            partyName = "Ramesh",
            paymentMode = "UPI",
            dedupToken = tokenProvider.computeToken("UTR_123"),
            status = "SUCCESS",
            parseResultType = "SUCCESS",
            explanation = "Parsed by SYNTHETIC_UPI_PUSH_RULE"
        )

        every { inboxDao.getPendingReviewItems() } returns flowOf(listOf(entity))

        repository.getPendingReviewItems().test {
            val items = awaitItem()
            assertThat(items).hasSize(1)
            assertThat(items[0].partyName).isEqualTo("Ramesh")
            assertThat(items[0].amountInPaise).isEqualTo(50000L)
            assertThat(items[0].reviewStatus).isEqualTo(ReviewStatus.PENDING_REVIEW)
            awaitComplete()
        }
    }

    // ==========================================
    // CRITICAL: SETTLEMENT VALIDATION TESTS (SEC-01)
    // ==========================================

    @Test
    fun confirmTransaction_success_promotesToAuthoritativeLedger() = runTest {
        val inboxEntity = createInboxEntity(
            id = 50L,
            amountInPaise = 120000L
        )

        coEvery { inboxDao.getInboxItemById(50L) } returns inboxEntity
        coEvery { inboxDao.markConfirmedAtomic(50L) } returns 1
        coEvery { transactionDao.insertTransaction(any()) } returns 999L
        coEvery { inboxDao.updateReviewStatus(50L, "CONFIRMED", 999L) } returns Unit

        val newTxnId = repository.confirmTransaction(50L, customPartyName = "Kirana Store", customNote = "Morning milk")

        assertThat(newTxnId).isEqualTo(999L)
        coVerify(exactly = 1) { transactionDao.insertTransaction(any()) }
        coVerify(exactly = 1) { inboxDao.markConfirmedAtomic(50L) }
        coVerify(exactly = 1) { inboxDao.updateReviewStatus(50L, "CONFIRMED", 999L) }
    }

    @Test
    fun confirmTransaction_rejectsFailedStatus() = runTest {
        val failedEntity = createInboxEntity(status = "FAILED", parseResultType = "SUCCESS")
        coEvery { inboxDao.getInboxItemById(failedEntity.id) } returns failedEntity

        val ex = assertSuspendingThrows<IllegalStateException> {
            repository.confirmTransaction(failedEntity.id)
        }
        assertThat(ex).hasMessageThat().contains("Only SUCCESS transactions may enter the authoritative ledger")
        coVerify(exactly = 0) { transactionDao.insertTransaction(any()) }
    }

    @Test
    fun confirmTransaction_rejectsPendingStatus() = runTest {
        val pendingEntity = createInboxEntity(status = "PENDING", parseResultType = "SUCCESS")
        coEvery { inboxDao.getInboxItemById(pendingEntity.id) } returns pendingEntity

        val ex = assertSuspendingThrows<IllegalStateException> {
            repository.confirmTransaction(pendingEntity.id)
        }
        assertThat(ex).hasMessageThat().contains("Only SUCCESS transactions may enter the authoritative ledger")
        coVerify(exactly = 0) { transactionDao.insertTransaction(any()) }
    }

    @Test
    fun confirmTransaction_rejectsUnknownStatus() = runTest {
        val unknownEntity = createInboxEntity(status = "UNKNOWN", parseResultType = "SUCCESS")
        coEvery { inboxDao.getInboxItemById(unknownEntity.id) } returns unknownEntity

        val ex = assertSuspendingThrows<IllegalStateException> {
            repository.confirmTransaction(unknownEntity.id)
        }
        assertThat(ex).hasMessageThat().contains("Only SUCCESS transactions may enter the authoritative ledger")
        coVerify(exactly = 0) { transactionDao.insertTransaction(any()) }
    }

    @Test
    fun confirmTransaction_rejectsAmbiguousParseType() = runTest {
        val ambiguousEntity = createInboxEntity(status = "SUCCESS", parseResultType = "AMBIGUOUS")
        coEvery { inboxDao.getInboxItemById(ambiguousEntity.id) } returns ambiguousEntity

        val ex = assertSuspendingThrows<IllegalStateException> {
            repository.confirmTransaction(ambiguousEntity.id)
        }
        assertThat(ex).hasMessageThat().contains("Only unambiguous SUCCESS items are eligible")
        coVerify(exactly = 0) { transactionDao.insertTransaction(any()) }
    }

    @Test
    fun confirmTransaction_rejectsUnrecognizedParseType() = runTest {
        val unrecognizedEntity = createInboxEntity(status = "SUCCESS", parseResultType = "UNRECOGNIZED")
        coEvery { inboxDao.getInboxItemById(unrecognizedEntity.id) } returns unrecognizedEntity

        val ex = assertSuspendingThrows<IllegalStateException> {
            repository.confirmTransaction(unrecognizedEntity.id)
        }
        assertThat(ex).hasMessageThat().contains("Only unambiguous SUCCESS items are eligible")
        coVerify(exactly = 0) { transactionDao.insertTransaction(any()) }
    }

    @Test
    fun confirmTransaction_rejectsPendingSettlementEvidence() = runTest {
        val pendingEvidenceEntity = createInboxEntity(
            status = "SUCCESS",
            parseResultType = "SUCCESS",
            settlementEvidence = "PENDING_SETTLEMENT"
        )
        coEvery { inboxDao.getInboxItemById(pendingEvidenceEntity.id) } returns pendingEvidenceEntity

        val ex = assertSuspendingThrows<IllegalStateException> {
            repository.confirmTransaction(pendingEvidenceEntity.id)
        }
        assertThat(ex).hasMessageThat().contains("Explicit EXPLICIT_SETTLED evidence is required")
        coVerify(exactly = 0) { transactionDao.insertTransaction(any()) }
    }

    @Test
    fun confirmTransaction_rejectsNullSettlementEvidence() = runTest {
        val nullEvidenceEntity = createInboxEntity(
            status = "SUCCESS",
            parseResultType = "SUCCESS",
            settlementEvidence = null
        )
        coEvery { inboxDao.getInboxItemById(nullEvidenceEntity.id) } returns nullEvidenceEntity

        val ex = assertSuspendingThrows<IllegalStateException> {
            repository.confirmTransaction(nullEvidenceEntity.id)
        }
        assertThat(ex).hasMessageThat().contains("Explicit EXPLICIT_SETTLED evidence is required")
        coVerify(exactly = 0) { transactionDao.insertTransaction(any()) }
    }

    @Test
    fun confirmTransaction_rejectsInsufficientSettlementEvidence() = runTest {
        val insufficientEntity = createInboxEntity(
            status = "SUCCESS",
            parseResultType = "SUCCESS",
            settlementEvidence = "INSUFFICIENT_EVIDENCE"
        )
        coEvery { inboxDao.getInboxItemById(insufficientEntity.id) } returns insufficientEntity

        val ex = assertSuspendingThrows<IllegalStateException> {
            repository.confirmTransaction(insufficientEntity.id)
        }
        assertThat(ex).hasMessageThat().contains("Explicit EXPLICIT_SETTLED evidence is required")
        coVerify(exactly = 0) { transactionDao.insertTransaction(any()) }
    }

    @Test
    fun confirmTransaction_rejectsNullPaymentModeWithoutExplicitMerchantSelection() = runTest {
        val missingModeEntity = createInboxEntity(paymentMode = null)
        coEvery { inboxDao.getInboxItemById(missingModeEntity.id) } returns missingModeEntity

        val ex = assertSuspendingThrows<IllegalStateException> {
            repository.confirmTransaction(missingModeEntity.id)
        }
        assertThat(ex).hasMessageThat().contains("Explicit merchant payment mode selection is required")
        coVerify(exactly = 0) { transactionDao.insertTransaction(any()) }
    }

    @Test
    fun confirmTransaction_rejectsUnsupportedWalletModeWithoutExplicitMerchantSelection() = runTest {
        val walletEntity = createInboxEntity(paymentMode = "WALLET")
        coEvery { inboxDao.getInboxItemById(walletEntity.id) } returns walletEntity

        val ex = assertSuspendingThrows<IllegalStateException> {
            repository.confirmTransaction(walletEntity.id)
        }
        assertThat(ex).hasMessageThat().contains("Explicit merchant payment mode selection is required")
        coVerify(exactly = 0) { transactionDao.insertTransaction(any()) }
    }

    @Test
    fun confirmTransaction_nullPaymentModeWithExplicitMerchantSelection_succeeds() = runTest {
        val missingModeEntity = createInboxEntity(id = 55L, paymentMode = null)
        coEvery { inboxDao.getInboxItemById(55L) } returns missingModeEntity
        coEvery { inboxDao.markConfirmedAtomic(55L) } returns 1
        coEvery { transactionDao.insertTransaction(any()) } returns 777L

        val txnId = repository.confirmTransaction(
            inboxId = 55L,
            customPaymentMode = PaymentMode.BANK
        )

        assertThat(txnId).isEqualTo(777L)
        coVerify(exactly = 1) {
            transactionDao.insertTransaction(match { it.paymentMode == "BANK" })
        }
    }

    @Test
    fun getPendingReviewItems_attachesStructuredDuplicateMetadataWithoutParsingExplanation() = runTest {
        val appPushEntity = NotificationInboxEntity(
            id = 1L,
            postTimestamp = 100_000L,
            sourcePackage = "com.google.android.apps.nbu.paisa.user",
            direction = "CREDIT",
            amountInPaise = 50000L,
            partyName = "Ramesh",
            paymentMode = "UPI",
            dedupToken = null,
            status = "SUCCESS",
            parseResultType = "SUCCESS",
            settlementEvidence = "EXPLICIT_SETTLED",
            explanation = "Parsed by SYNTHETIC_UPI_PUSH_RULE"
        )
        val bankSmsEntity = NotificationInboxEntity(
            id = 2L,
            postTimestamp = 115_000L,
            sourcePackage = "com.snapwork.hdfc",
            direction = "CREDIT",
            amountInPaise = 50000L,
            partyName = "Ramesh",
            paymentMode = "BANK_TRANSFER",
            dedupToken = null,
            status = "SUCCESS",
            parseResultType = "SUCCESS",
            settlementEvidence = "EXPLICIT_SETTLED",
            explanation = "Parsed by SYNTHETIC_BANK_SMS_CREDIT_RULE"
        )

        every { inboxDao.getPendingReviewItems() } returns flowOf(listOf(appPushEntity))
        coEvery { inboxDao.getItemsInTimeWindow(any(), any()) } returns listOf(appPushEntity, bankSmsEntity)

        repository.getPendingReviewItems().test {
            val items = awaitItem()
            assertThat(items).hasSize(1)
            assertThat(items[0].duplicateConfidence).isEqualTo(DuplicateMatchConfidence.SUSPECTED_CROSS_CHANNEL)
            assertThat(items[0].duplicateStrategy).isEqualTo("STRATEGY_3_CROSS_CHANNEL_CONVERGENCE")
            awaitComplete()
        }
    }

    @Test
    fun confirmTransaction_rejectsNullDirection() = runTest {
        val noDirectionEntity = createInboxEntity(direction = null)
        coEvery { inboxDao.getInboxItemById(noDirectionEntity.id) } returns noDirectionEntity

        val ex = assertSuspendingThrows<IllegalStateException> {
            repository.confirmTransaction(noDirectionEntity.id)
        }
        assertThat(ex).hasMessageThat().contains("Cannot confirm transaction with indeterminate direction")
        coVerify(exactly = 0) { transactionDao.insertTransaction(any()) }
    }

    @Test
    fun confirmTransaction_rejectsZeroOrNegativeAmount() = runTest {
        val zeroAmtEntity = createInboxEntity(amountInPaise = 0L)
        coEvery { inboxDao.getInboxItemById(zeroAmtEntity.id) } returns zeroAmtEntity

        val ex = assertSuspendingThrows<IllegalStateException> {
            repository.confirmTransaction(zeroAmtEntity.id)
        }
        assertThat(ex).hasMessageThat().contains("Cannot confirm transaction with zero or negative amount")
        coVerify(exactly = 0) { transactionDao.insertTransaction(any()) }
    }

    @Test
    fun confirmTransaction_rejectsAlreadyConfirmedItem() = runTest {
        val confirmedEntity = createInboxEntity(reviewStatus = "CONFIRMED")
        coEvery { inboxDao.getInboxItemById(confirmedEntity.id) } returns confirmedEntity

        val ex = assertSuspendingThrows<IllegalStateException> {
            repository.confirmTransaction(confirmedEntity.id)
        }
        assertThat(ex).hasMessageThat().contains("Only PENDING_REVIEW items can be confirmed")
        coVerify(exactly = 0) { transactionDao.insertTransaction(any()) }
    }

    // ==========================================
    // CONCURRENCY & ATOMIC PROTECTION (SEC-02 & SEC-03)
    // ==========================================

    @Test
    fun confirmTransaction_atomicConditionalUpdateFailure_abortsWithoutInsertingTransaction() = runTest {
        val entity = createInboxEntity()
        coEvery { inboxDao.getInboxItemById(entity.id) } returns entity
        coEvery { inboxDao.markConfirmedAtomic(entity.id) } returns 0

        val ex = assertSuspendingThrows<IllegalStateException> {
            repository.confirmTransaction(entity.id)
        }
        assertThat(ex).hasMessageThat().contains("modified concurrently")
        coVerify(exactly = 0) { transactionDao.insertTransaction(any()) }
    }

    @Test
    fun confirmTransaction_inboxUpdateFailure_propagatesExceptionAndRollsBack() = runTest {
        val inboxEntity = createInboxEntity(id = 60L)
        coEvery { inboxDao.getInboxItemById(60L) } returns inboxEntity
        coEvery { inboxDao.markConfirmedAtomic(60L) } returns 1
        coEvery { transactionDao.insertTransaction(any()) } returns 888L
        coEvery { inboxDao.updateReviewStatus(60L, "CONFIRMED", 888L) } throws RuntimeException("Database disk full")

        val ex = assertSuspendingThrows<RuntimeException> {
            repository.confirmTransaction(60L)
        }
        assertThat(ex).hasMessageThat().contains("Database disk full")
    }

    // ==========================================
    // KEYED TOKEN DEDUPLICATION (DEDUP-01 + PRIVACY)
    // ==========================================

    @Test
    fun recordParserResult_duplicateReferenceTokenAndSameAmount_returnsExistingIdWithoutDuplicateRow() = runTest {
        val token = tokenProvider.computeToken("UTR_EXACT_MATCH")!!
        val existingEntity = createInboxEntity(
            id = 77L,
            dedupToken = token,
            amountInPaise = 50000L,
            direction = "CREDIT"
        )

        val duplicateTxn = createParsedTxn(referenceId = "utr_exact_match", amountInPaise = 50000L, direction = TransactionDirection.CREDIT)
        val parseResult = ParserResult.Success(duplicateTxn, "New alert")

        coEvery { inboxDao.getInboxItemsByDedupToken(token) } returns listOf(existingEntity)

        val id = repository.recordParserResult(parseResult)

        assertThat(id).isEqualTo(77L)
        coVerify(exactly = 0) { inboxDao.insertInboxItem(any()) }
    }

    @Test
    fun recordParserResult_referenceCollisionWithDifferentAmount_doesNotDiscard_recordsAsReviewable() = runTest {
        val token = tokenProvider.computeToken("TXN101")!!
        val existingEntity = createInboxEntity(
            id = 88L,
            dedupToken = token,
            amountInPaise = 2000L,
            direction = "CREDIT"
        )

        val candidateTxn = createParsedTxn(
            referenceId = "TXN101",
            amountInPaise = 50000L,
            direction = TransactionDirection.CREDIT
        )
        val parseResult = ParserResult.Success(candidateTxn, "New payment")

        coEvery { inboxDao.getInboxItemsByDedupToken(token) } returns listOf(existingEntity)
        coEvery { inboxDao.getItemsInTimeWindow(any(), any()) } returns emptyList()
        coEvery { inboxDao.insertInboxItem(any()) } returns 99L

        val id = repository.recordParserResult(parseResult)

        assertThat(id).isEqualTo(99L)
        coVerify(exactly = 1) { inboxDao.insertInboxItem(any()) }
    }

    // ==========================================
    // PRIVACY REMEDIATION (PHASE 3.5.1)
    // ==========================================

    @Test
    fun recordParserResult_successDoesNotPersistRawTextOrReferenceId() = runTest {
        val payload = NotificationPayload(
            title = "Sensitive Title 9988 A/c 123456789012",
            text = "Rs 500 received from Ramesh. Ref 432109876543",
            postTimestamp = 1000L
        )
        val txn = createParsedTxn(referenceId = "432109876543", rawPayload = payload)
        val parseResult = ParserResult.Success(txn, "Raw explanation with 432109876543")

        val slot = slot<NotificationInboxEntity>()
        coEvery { inboxDao.getInboxItemsByDedupToken(any()) } returns emptyList()
        coEvery { inboxDao.getItemsInTimeWindow(any(), any()) } returns emptyList()
        coEvery { inboxDao.insertInboxItem(capture(slot)) } returns 123L

        repository.recordParserResult(parseResult)

        val saved = slot.captured
        assertThat(saved.dedupToken).isEqualTo(tokenProvider.computeToken("432109876543"))
        assertThat(saved.dedupToken).isNotEqualTo("432109876543")
        assertThat(saved.explanation).doesNotContain("432109876543")
        assertThat(saved.explanation).doesNotContain("123456789012")
        assertThat(saved.explanation).doesNotContain("Sensitive Title")
    }

    @Test
    fun recordParserResult_ambiguousDoesNotPersistRawContent() = runTest {
        val payload = NotificationPayload(
            title = "Secret Bank Alert A/c 987654321012",
            text = "Credited and debited ₹500 Ref 112233445566",
            postTimestamp = 2000L,
            sourcePackage = "com.snapwork.hdfc"
        )
        val ambiguous = ParserResult.Ambiguous(
            reason = AmbiguityReason.CONTRADICTORY_DIRECTION_KEYWORDS,
            extractedCandidates = listOf(CandidateTransaction(possibleDirection = null, possibleAmountInPaise = 50000L, candidateReference = "112233445566")),
            rawPayload = payload,
            explanation = "Contains raw text Secret Bank Alert"
        )

        val slot = slot<NotificationInboxEntity>()
        coEvery { inboxDao.insertInboxItem(capture(slot)) } returns 200L

        val id = repository.recordParserResult(ambiguous)

        assertThat(id).isEqualTo(200L)
        val saved = slot.captured
        assertThat(saved.partyName).isNull()
        assertThat(saved.explanation).isEqualTo("Ambiguous: CONTRADICTORY_DIRECTION_KEYWORDS")
        assertThat(saved.explanation).doesNotContain("Secret Bank Alert")
        assertThat(saved.explanation).doesNotContain("112233445566")
    }

    @Test
    fun recordParserResult_unrecognizedAndNonTransactional_areDiscardedWithZeroDbEntry() = runTest {
        val nonTxnResult = ParserResult.NonTransactional(
            category = NonTransactionalCategory.OTP_OR_SECURITY_ALERT,
            diagnosticInfo = NonTransactionalDiagnostics(
                timestamp = 1000L,
                sourcePackage = "com.sbi.banking",
                matchedPatternRule = "OTP",
                sanitizedExcerpt = "Your OTP is ******"
            ),
            explanation = "Discarded OTP"
        )
        val unrecognizedResult = ParserResult.Unrecognized(
            rawPayload = NotificationPayload("Personal Chat", "See you at 5pm", null, 1000L),
            failureReason = UnrecognizedReason.NO_MATCHING_RULE,
            explanation = "Unrecognized"
        )

        assertThat(repository.recordParserResult(nonTxnResult)).isNull()
        assertThat(repository.recordParserResult(unrecognizedResult)).isNull()
        coVerify(exactly = 0) { inboxDao.insertInboxItem(any()) }
    }

    // ==========================================
    // RETENTION POLICY (PRIV-02)
    // ==========================================

    @Test
    fun pruneResolvedItems_delegatesToDaoWithCalculatedCutoff() = runTest {
        coEvery { inboxDao.pruneResolvedInboxItems(any()) } returns 5

        val prunedCount = repository.pruneResolvedItems(retentionDays = 30)

        assertThat(prunedCount).isEqualTo(5)
        coVerify(exactly = 1) { inboxDao.pruneResolvedInboxItems(any()) }
    }

    @Test
    fun dismissInboxItem_rejectsAlreadyConfirmedTransaction() = runTest {
        val confirmedEntity = createInboxEntity(reviewStatus = "CONFIRMED")
        coEvery { inboxDao.getInboxItemById(confirmedEntity.id) } returns confirmedEntity

        val ex = assertSuspendingThrows<IllegalStateException> {
            repository.dismissInboxItem(confirmedEntity.id)
        }
        assertThat(ex).hasMessageThat().contains("Cannot dismiss an inbox item that has already been confirmed")
        coVerify(exactly = 0) { inboxDao.updateReviewStatus(any(), any(), any()) }
    }

    // ==========================================
    // HELPER METHODS
    // ==========================================

    private suspend inline fun <reified T : Throwable> assertSuspendingThrows(
        crossinline block: suspend () -> Unit
    ): T {
        try {
            block()
            fail("Expected ${T::class.java.simpleName} to be thrown, but nothing was thrown.")
            throw AssertionError("Unreachable")
        } catch (t: Throwable) {
            if (t is T) {
                return t
            }
            throw t
        }
    }

    private fun createInboxEntity(
        id: Long = 10L,
        status: String = "SUCCESS",
        parseResultType: String = "SUCCESS",
        direction: String? = "CREDIT",
        amountInPaise: Long? = 50000L,
        paymentMode: String? = "UPI",
        reviewStatus: String = "PENDING_REVIEW",
        settlementEvidence: String? = "EXPLICIT_SETTLED",
        dedupToken: String? = "token_123"
    ) = NotificationInboxEntity(
        id = id,
        postTimestamp = 1000L,
        sourcePackage = "com.test.app",
        direction = direction,
        amountInPaise = amountInPaise,
        currency = "INR",
        partyName = "Party",
        paymentMode = paymentMode,
        dedupToken = dedupToken,
        status = status,
        parseResultType = parseResultType,
        reviewStatus = reviewStatus,
        associatedTransactionId = null,
        ruleIdentifier = "TEST_RULE",
        settlementEvidence = settlementEvidence,
        explanation = "Test entity"
    )

    private fun createParsedTxn(
        referenceId: String? = "REF123",
        amountInPaise: Long = 50000L,
        direction: TransactionDirection = TransactionDirection.CREDIT,
        rawPayload: NotificationPayload = NotificationPayload("Title", "Text", null, 1000L)
    ) = ParsedTransaction(
        direction = direction,
        amountInPaise = amountInPaise,
        currency = "INR",
        partyName = "Party",
        paymentMode = ParsedPaymentMode.UPI,
        referenceId = referenceId,
        timestamp = 1000L,
        status = TransactionStatus.SUCCESS,
        sourceApp = "com.test.app",
        rawPayload = rawPayload,
        ruleIdentifier = "TEST_RULE",
        settlementEvidence = SettlementEvidence.EXPLICIT_SETTLED
    )
}
