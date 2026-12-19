package com.ledgerly.android.core.parser

import com.google.common.truth.Truth.assertThat
import com.ledgerly.android.core.parser.model.AmbiguityReason
import com.ledgerly.android.core.parser.model.NonTransactionalCategory
import com.ledgerly.android.core.parser.model.NotificationPayload
import com.ledgerly.android.core.parser.model.ParserResult
import com.ledgerly.android.core.parser.model.SettlementEvidence
import com.ledgerly.android.core.parser.model.TransactionDirection
import com.ledgerly.android.core.parser.model.TransactionStatus
import com.ledgerly.android.core.parser.model.UnrecognizedReason
import org.junit.Test

class NotificationNormalizationEngineTest {

    private val engine = DefaultNotificationNormalizationEngine()

    // TC-01: Successful incoming UPI payment (Google Pay style)
    @Test
    fun tc01_successfulIncomingUpiPayment_gpayStyle() {
        val payload = NotificationPayload(
            title = "Payment received",
            text = "₹500 received from Ramesh Kumar via UPI (Ref: 432109876543)",
            postTimestamp = 1732280000000L,
            sourcePackage = "com.google.android.apps.nbu.paisa.user"
        )
        val result = engine.parse(payload)
        assertThat(result).isInstanceOf(ParserResult.Success::class.java)

        val txn = (result as ParserResult.Success).transaction
        assertThat(txn.direction).isEqualTo(TransactionDirection.CREDIT)
        assertThat(txn.amountInPaise).isEqualTo(50000L)
        assertThat(txn.partyName).isEqualTo("Ramesh Kumar")
        assertThat(txn.referenceId).isEqualTo("432109876543")
        assertThat(txn.status).isEqualTo(TransactionStatus.SUCCESS)
        assertThat(txn.settlementEvidence).isEqualTo(SettlementEvidence.EXPLICIT_SETTLED)
    }

    // TC-02: Successful outgoing UPI payment (PhonePe style)
    @Test
    fun tc02_successfulOutgoingUpiPayment_phonepeStyle() {
        val payload = NotificationPayload(
            title = "Payment Sent",
            text = "Paid Rs. 1,250.50 to Sri Murugan Stores. Txn ID: T2411221800123",
            postTimestamp = 1732280000000L,
            sourcePackage = "com.phonepe.app"
        )
        val result = engine.parse(payload)
        assertThat(result).isInstanceOf(ParserResult.Success::class.java)

        val txn = (result as ParserResult.Success).transaction
        assertThat(txn.direction).isEqualTo(TransactionDirection.DEBIT)
        assertThat(txn.amountInPaise).isEqualTo(125050L)
        assertThat(txn.partyName).isEqualTo("Sri Murugan Stores")
        assertThat(txn.referenceId).isEqualTo("T2411221800123")
        assertThat(txn.status).isEqualTo(TransactionStatus.SUCCESS)
    }

    // TC-03: Bank Credit SMS (HDFC style)
    @Test
    fun tc03_bankCreditSms_hdfcStyle() {
        val payload = NotificationPayload(
            title = "HDFCBK",
            text = "Your A/C ending with 4589 is credited with INR 3,400.00 on 22-Nov-26 by UPI/CR/432789123456/Suresh. Bal: INR 15,200.00",
            postTimestamp = 1732280000000L
        )
        val result = engine.parse(payload)
        assertThat(result).isInstanceOf(ParserResult.Success::class.java)

        val txn = (result as ParserResult.Success).transaction
        assertThat(txn.direction).isEqualTo(TransactionDirection.CREDIT)
        assertThat(txn.amountInPaise).isEqualTo(340000L) // NOT 1520000L!
        assertThat(txn.partyName).isEqualTo("Suresh")
        assertThat(txn.referenceId).isEqualTo("432789123456")
        assertThat(txn.status).isEqualTo(TransactionStatus.SUCCESS)
    }

    // TC-04: Bank Debit SMS (SBI style)
    @Test
    fun tc04_bankDebitSms_sbiStyle() {
        val payload = NotificationPayload(
            title = "SBISMS",
            text = "Dear SBI User, your A/c X9876 debited by Rs 450.00 on 22Nov26 transfer to Raju G. Ref No 432998877112",
            postTimestamp = 1732280000000L
        )
        val result = engine.parse(payload)
        assertThat(result).isInstanceOf(ParserResult.Success::class.java)

        val txn = (result as ParserResult.Success).transaction
        assertThat(txn.direction).isEqualTo(TransactionDirection.DEBIT)
        assertThat(txn.amountInPaise).isEqualTo(45000L)
        assertThat(txn.partyName).isEqualTo("Raju G")
        assertThat(txn.referenceId).isEqualTo("432998877112")
        assertThat(txn.status).isEqualTo(TransactionStatus.SUCCESS)
    }

    // TC-05: Missing sender information (strictly null)
    @Test
    fun tc05_missingSenderInformation_strictlyNull() {
        val payload = NotificationPayload(
            title = "UPI Alert",
            text = "Received ₹200.00 in your account via UPI. Ref: 998877665544",
            postTimestamp = 1732280000000L
        )
        val result = engine.parse(payload)
        assertThat(result).isInstanceOf(ParserResult.Success::class.java)

        val txn = (result as ParserResult.Success).transaction
        assertThat(txn.partyName).isNull()
        assertThat(txn.referenceId).isEqualTo("998877665544")
        assertThat(txn.amountInPaise).isEqualTo(20000L)
    }

    // TC-06: Missing reference ID (strictly null)
    @Test
    fun tc06_missingReferenceId_strictlyNull() {
        val payload = NotificationPayload(
            title = "Paytm",
            text = "Received ₹75 from Anitha",
            postTimestamp = 1732280000000L
        )
        val result = engine.parse(payload)
        assertThat(result).isInstanceOf(ParserResult.Success::class.java)

        val txn = (result as ParserResult.Success).transaction
        assertThat(txn.referenceId).isNull()
        assertThat(txn.partyName).isEqualTo("Anitha")
        assertThat(txn.amountInPaise).isEqualTo(7500L)
    }

    // TC-07: Different amount formats ("Paid Rs 1500/-")
    @Test
    fun tc07_amountFormatVariations() {
        val payload = NotificationPayload(
            title = "Bank Alert",
            text = "Paid Rs 1500/- to Wholesale Vegies on 22/11",
            postTimestamp = 1732280000000L
        )
        val result = engine.parse(payload)
        assertThat(result).isInstanceOf(ParserResult.Success::class.java)

        val txn = (result as ParserResult.Success).transaction
        assertThat(txn.amountInPaise).isEqualTo(150000L)
        assertThat(txn.partyName).isEqualTo("Wholesale Vegies")
    }

    // TC-08: Pending payment (status PENDING, never SUCCESS)
    @Test
    fun tc08_pendingPayment_statusPendingNeverSuccess() {
        val payload = NotificationPayload(
            title = "GPay",
            text = "Payment of ₹600 to Sharmaji Kirana is pending bank approval.",
            postTimestamp = 1732280000000L
        )
        val result = engine.parse(payload)
        assertThat(result).isInstanceOf(ParserResult.Success::class.java)

        val txn = (result as ParserResult.Success).transaction
        assertThat(txn.status).isEqualTo(TransactionStatus.PENDING)
        assertThat(txn.settlementEvidence).isEqualTo(SettlementEvidence.PENDING_SETTLEMENT)
    }

    // TC-09: Failed payment (status FAILED, never SUCCESS)
    @Test
    fun tc09_failedPayment_statusFailedNeverSuccess() {
        val payload = NotificationPayload(
            title = "PhonePe",
            text = "Payment of ₹1,000 to Apex Enterprises failed. If money was debited, it will be refunded in 3-5 days.",
            postTimestamp = 1732280000000L
        )
        val result = engine.parse(payload)
        assertThat(result).isInstanceOf(ParserResult.Success::class.java)

        val txn = (result as ParserResult.Success).transaction
        assertThat(txn.status).isEqualTo(TransactionStatus.FAILED)
        assertThat(txn.settlementEvidence).isEqualTo(SettlementEvidence.FAILED_SETTLEMENT)
    }

    // TC-10: Balance enquiry (NonTransactional)
    @Test
    fun tc10_balanceEnquiry_nonTransactional() {
        val payload = NotificationPayload(
            title = "ICICI Bank",
            text = "Avail Bal in A/c 1234 is INR 8,432.10. Thank you for banking with us.",
            postTimestamp = 1732280000000L
        )
        val result = engine.parse(payload)
        assertThat(result).isInstanceOf(ParserResult.NonTransactional::class.java)

        val nonTxn = result as ParserResult.NonTransactional
        assertThat(nonTxn.category).isEqualTo(NonTransactionalCategory.BALANCE_ENQUIRY)
    }

    // TC-11: Promotional notification (NonTransactional)
    @Test
    fun tc11_promotionalNotification_nonTransactional() {
        val payload = NotificationPayload(
            title = "Paytm Offers",
            text = "Flat ₹50 cashback on electric bill payment of Rs. 500 or more! Recharge now.",
            postTimestamp = 1732280000000L
        )
        val result = engine.parse(payload)
        assertThat(result).isInstanceOf(ParserResult.NonTransactional::class.java)

        val nonTxn = result as ParserResult.NonTransactional
        assertThat(nonTxn.category).isEqualTo(NonTransactionalCategory.PROMOTIONAL_OFFER)
    }

    // TC-12: OTP / Security alert (NonTransactional with redacted excerpt)
    @Test
    fun tc12_otpNotification_nonTransactionalRedacted() {
        val payload = NotificationPayload(
            title = "SBI OTP",
            text = "482910 is your OTP for transaction of INR 1,200.00 at Amazon. Do not share.",
            postTimestamp = 1732280000000L
        )
        val result = engine.parse(payload)
        assertThat(result).isInstanceOf(ParserResult.NonTransactional::class.java)

        val nonTxn = result as ParserResult.NonTransactional
        assertThat(nonTxn.category).isEqualTo(NonTransactionalCategory.OTP_OR_SECURITY_ALERT)
        assertThat(nonTxn.diagnosticInfo.sanitizedExcerpt).doesNotContain("482910")
        assertThat(nonTxn.diagnosticInfo.sanitizedExcerpt).contains("******")
    }

    // TC-13: Ambiguous contradictory notification
    @Test
    fun tc13_ambiguousNotification_contradictoryKeywords() {
        val payload = NotificationPayload(
            title = "Alert",
            text = "Amount of Rs. 500 debited from sender and credited to beneficiary account",
            postTimestamp = 1732280000000L
        )
        val result = engine.parse(payload)
        assertThat(result).isInstanceOf(ParserResult.Ambiguous::class.java)

        val ambiguous = result as ParserResult.Ambiguous
        assertThat(ambiguous.reason).isEqualTo(AmbiguityReason.CONTRADICTORY_DIRECTION_KEYWORDS)
    }

    // TC-14: Malformed / Truncated text
    @Test
    fun tc14_malformedNotification_unrecognized() {
        val payload = NotificationPayload(
            title = "Payment",
            text = "Paid to ...",
            postTimestamp = 1732280000000L
        )
        val result = engine.parse(payload)
        assertThat(result).isInstanceOf(ParserResult.Unrecognized::class.java)

        val unrecognized = result as ParserResult.Unrecognized
        assertThat(unrecognized.failureReason).isEqualTo(UnrecognizedReason.EMPTY_OR_MALFORMED_TEXT)
    }
}
