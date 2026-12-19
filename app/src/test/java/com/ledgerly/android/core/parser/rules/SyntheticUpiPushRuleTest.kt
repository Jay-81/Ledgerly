package com.ledgerly.android.core.parser.rules

import com.google.common.truth.Truth.assertThat
import com.ledgerly.android.core.parser.model.NotificationPayload
import com.ledgerly.android.core.parser.model.ParsedPaymentMode
import com.ledgerly.android.core.parser.model.ParserResult
import com.ledgerly.android.core.parser.model.SettlementEvidence
import com.ledgerly.android.core.parser.model.TransactionDirection
import com.ledgerly.android.core.parser.model.TransactionStatus
import org.junit.Test

class SyntheticUpiPushRuleTest {

    private val rule = SyntheticUpiPushRule()

    @Test
    fun evaluate_incomingUpiPayment_gpayStyle() {
        val payload = NotificationPayload(
            title = "Payment received",
            text = "₹500 received from Ramesh Kumar via UPI (Ref: 432109876543)",
            postTimestamp = 1732280000000L,
            sourcePackage = "com.google.android.apps.nbu.paisa.user"
        )

        val result = rule.evaluate(payload)
        assertThat(result).isInstanceOf(ParserResult.Success::class.java)

        val txn = (result as ParserResult.Success).transaction
        assertThat(txn.direction).isEqualTo(TransactionDirection.CREDIT)
        assertThat(txn.amountInPaise).isEqualTo(50000L)
        assertThat(txn.partyName).isEqualTo("Ramesh Kumar")
        assertThat(txn.referenceId).isEqualTo("432109876543")
        assertThat(txn.paymentMode).isEqualTo(ParsedPaymentMode.UPI)
        assertThat(txn.status).isEqualTo(TransactionStatus.SUCCESS)
        assertThat(txn.settlementEvidence).isEqualTo(SettlementEvidence.EXPLICIT_SETTLED)
    }

    @Test
    fun evaluate_outgoingUpiPayment_phonepeStyle() {
        val payload = NotificationPayload(
            title = "Payment Sent",
            text = "Paid Rs. 1,250.50 to Sri Murugan Stores. Txn ID: T2411221800123",
            postTimestamp = 1732280000000L,
            sourcePackage = "com.phonepe.app"
        )

        val result = rule.evaluate(payload)
        assertThat(result).isInstanceOf(ParserResult.Success::class.java)

        val txn = (result as ParserResult.Success).transaction
        assertThat(txn.direction).isEqualTo(TransactionDirection.DEBIT)
        assertThat(txn.amountInPaise).isEqualTo(125050L)
        assertThat(txn.partyName).isEqualTo("Sri Murugan Stores")
        assertThat(txn.referenceId).isEqualTo("T2411221800123")
        assertThat(txn.status).isEqualTo(TransactionStatus.SUCCESS)
    }

    @Test
    fun evaluate_missingSender_strictlyNull() {
        val payload = NotificationPayload(
            title = "UPI Alert",
            text = "Received ₹200.00 in your account via UPI. Ref: 998877665544",
            postTimestamp = 1732280000000L
        )

        val result = rule.evaluate(payload)
        assertThat(result).isInstanceOf(ParserResult.Success::class.java)

        val txn = (result as ParserResult.Success).transaction
        assertThat(txn.partyName).isNull()
        assertThat(txn.referenceId).isEqualTo("998877665544")
        assertThat(txn.amountInPaise).isEqualTo(20000L)
        assertThat(txn.direction).isEqualTo(TransactionDirection.CREDIT)
    }

    @Test
    fun evaluate_missingReference_strictlyNull() {
        val payload = NotificationPayload(
            title = "Paytm",
            text = "Received ₹75 from Anitha",
            postTimestamp = 1732280000000L,
            sourcePackage = "net.one97.paytm"
        )

        val result = rule.evaluate(payload)
        assertThat(result).isInstanceOf(ParserResult.Success::class.java)

        val txn = (result as ParserResult.Success).transaction
        assertThat(txn.referenceId).isNull()
        assertThat(txn.partyName).isEqualTo("Anitha")
        assertThat(txn.amountInPaise).isEqualTo(7500L)
    }

    @Test
    fun evaluate_pendingPayment_statusPendingNeverSuccess() {
        val payload = NotificationPayload(
            title = "GPay",
            text = "Payment of ₹600 to Sharmaji Kirana is pending bank approval.",
            postTimestamp = 1732280000000L
        )

        val result = rule.evaluate(payload)
        assertThat(result).isInstanceOf(ParserResult.Success::class.java)

        val txn = (result as ParserResult.Success).transaction
        assertThat(txn.direction).isEqualTo(TransactionDirection.DEBIT)
        assertThat(txn.amountInPaise).isEqualTo(60000L)
        assertThat(txn.partyName).isEqualTo("Sharmaji Kirana")
        assertThat(txn.status).isEqualTo(TransactionStatus.PENDING)
        assertThat(txn.settlementEvidence).isEqualTo(SettlementEvidence.PENDING_SETTLEMENT)
    }

    @Test
    fun evaluate_failedPayment_statusFailedNeverSuccess() {
        val payload = NotificationPayload(
            title = "PhonePe",
            text = "Payment of ₹1,000 to Apex Enterprises failed. If money was debited, it will be refunded in 3-5 days.",
            postTimestamp = 1732280000000L
        )

        val result = rule.evaluate(payload)
        assertThat(result).isInstanceOf(ParserResult.Success::class.java)

        val txn = (result as ParserResult.Success).transaction
        assertThat(txn.direction).isEqualTo(TransactionDirection.DEBIT)
        assertThat(txn.amountInPaise).isEqualTo(100000L)
        assertThat(txn.partyName).isEqualTo("Apex Enterprises")
        assertThat(txn.status).isEqualTo(TransactionStatus.FAILED)
        assertThat(txn.settlementEvidence).isEqualTo(SettlementEvidence.FAILED_SETTLEMENT)
    }
}
