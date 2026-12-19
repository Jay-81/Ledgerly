package com.ledgerly.android.core.parser.dedup

import com.google.common.truth.Truth.assertThat
import com.ledgerly.android.core.parser.model.NotificationPayload
import com.ledgerly.android.core.parser.model.ParsedPaymentMode
import com.ledgerly.android.core.parser.model.ParsedTransaction
import com.ledgerly.android.core.parser.model.SettlementEvidence
import com.ledgerly.android.core.parser.model.TransactionDirection
import com.ledgerly.android.core.parser.model.TransactionStatus
import org.junit.Test

class DuplicateDetectorTest {

    private fun createTxn(
        amountInPaise: Long,
        direction: TransactionDirection,
        partyName: String? = null,
        referenceId: String? = null,
        timestamp: Long = 1000000L,
        paymentMode: ParsedPaymentMode = ParsedPaymentMode.UPI,
        sourceApp: String? = "com.google.android.apps.nbu.paisa.user",
        title: String = "Payment received"
    ): ParsedTransaction {
        val payload = NotificationPayload(
            title = title,
            text = "Notification text",
            postTimestamp = timestamp,
            sourcePackage = sourceApp
        )
        return ParsedTransaction(
            direction = direction,
            amountInPaise = amountInPaise,
            currency = "INR",
            partyName = partyName,
            paymentMode = paymentMode,
            referenceId = referenceId,
            timestamp = timestamp,
            status = TransactionStatus.SUCCESS,
            sourceApp = sourceApp,
            rawPayload = payload,
            ruleIdentifier = "TEST_RULE",
            settlementEvidence = SettlementEvidence.EXPLICIT_SETTLED
        )
    }

    @Test
    fun evaluate_strategy1_strongReferenceIdMatch_highConfidence() {
        val existing = listOf(
            createTxn(amountInPaise = 50000L, direction = TransactionDirection.CREDIT, referenceId = "UTR_998877")
        )
        val candidate = createTxn(amountInPaise = 50000L, direction = TransactionDirection.CREDIT, referenceId = "UTR_998877")

        val result = DuplicateDetector.evaluate(candidate, existing)
        assertThat(result.isDuplicate).isTrue()
        assertThat(result.confidence).isEqualTo(DuplicateMatchConfidence.HIGH_CONFIDENCE_EXACT)
        assertThat(result.canAutoMerge).isTrue()
        assertThat(result.requiresReview).isFalse()
    }

    @Test
    fun evaluate_strategy2_fingerprintWithMatchingParty_suspectedDuplicateRequiresReview() {
        val existing = listOf(
            createTxn(
                amountInPaise = 50000L,
                direction = TransactionDirection.CREDIT,
                partyName = "Ramesh Kumar",
                referenceId = null,
                timestamp = 1000000L
            )
        )
        val candidate = createTxn(
            amountInPaise = 50000L,
            direction = TransactionDirection.CREDIT,
            partyName = "Ramesh Kumar",
            referenceId = null,
            timestamp = 1030000L // 30 seconds later (within 180s window)
        )

        val result = DuplicateDetector.evaluate(candidate, existing)
        assertThat(result.isDuplicate).isTrue()
        assertThat(result.confidence).isEqualTo(DuplicateMatchConfidence.SUSPECTED_FINGERPRINT)
        // Invariant: Probabilistic match must NEVER auto-merge; must remain reviewable!
        assertThat(result.canAutoMerge).isFalse()
        assertThat(result.requiresReview).isTrue()
    }

    @Test
    fun evaluate_strategy2_missingPartyDoesNotPreventFingerprintDetection_whenSourceAndTitleMatch() {
        val existing = listOf(
            createTxn(
                amountInPaise = 20000L,
                direction = TransactionDirection.CREDIT,
                partyName = null,
                referenceId = null,
                timestamp = 1000000L,
                sourceApp = "com.phonepe.app",
                title = "Payment Alert"
            )
        )
        val candidate = createTxn(
            amountInPaise = 20000L,
            direction = TransactionDirection.CREDIT,
            partyName = null,
            referenceId = null,
            timestamp = 1015000L, // 15 seconds later
            sourceApp = "com.phonepe.app",
            title = "Payment Alert"
        )

        val result = DuplicateDetector.evaluate(candidate, existing)
        assertThat(result.isDuplicate).isTrue()
        assertThat(result.confidence).isEqualTo(DuplicateMatchConfidence.SUSPECTED_FINGERPRINT)
        assertThat(result.requiresReview).isTrue()
    }

    @Test
    fun evaluate_falsePositivePrevention_differentPartiesWithSameAmountAreNotDuplicates() {
        // Micro-merchant scenario: 2 separate customers buy tea for ₹20 each within 30 seconds
        val existing = listOf(
            createTxn(
                amountInPaise = 2000L,
                direction = TransactionDirection.CREDIT,
                partyName = "Customer A",
                timestamp = 1000000L
            )
        )
        val candidate = createTxn(
            amountInPaise = 2000L,
            direction = TransactionDirection.CREDIT,
            partyName = "Customer B",
            timestamp = 1020000L
        )

        val result = DuplicateDetector.evaluate(candidate, existing)
        // Amount-only match must NOT flag this as duplicate
        assertThat(result.isDuplicate).isFalse()
        assertThat(result.confidence).isEqualTo(DuplicateMatchConfidence.NONE)
    }

    @Test
    fun evaluate_strategy3_crossChannelConvergence_pushAndSmsWithin60s() {
        val pushTxn = createTxn(
            amountInPaise = 125050L,
            direction = TransactionDirection.DEBIT,
            partyName = "Sri Murugan Stores",
            paymentMode = ParsedPaymentMode.UPI,
            timestamp = 1000000L
        )
        val smsTxn = createTxn(
            amountInPaise = 125050L,
            direction = TransactionDirection.DEBIT,
            partyName = "Sri Murugan Stores",
            paymentMode = ParsedPaymentMode.BANK_TRANSFER,
            timestamp = 1020000L // 20s later
        )

        val result = DuplicateDetector.evaluate(smsTxn, listOf(pushTxn))
        assertThat(result.isDuplicate).isTrue()
        assertThat(result.confidence).isEqualTo(DuplicateMatchConfidence.SUSPECTED_CROSS_CHANNEL)
        assertThat(result.canAutoMerge).isFalse()
        assertThat(result.requiresReview).isTrue()
    }

    @Test
    fun evaluate_directionMismatch_neverTreatedAsDuplicate() {
        // One CREDIT of ₹500 and one DEBIT of ₹500 at the same timestamp
        val creditTxn = createTxn(amountInPaise = 50000L, direction = TransactionDirection.CREDIT, timestamp = 1000000L)
        val debitTxn = createTxn(amountInPaise = 50000L, direction = TransactionDirection.DEBIT, timestamp = 1000000L)

        val result = DuplicateDetector.evaluate(debitTxn, listOf(creditTxn))
        assertThat(result.isDuplicate).isFalse()
    }
}
