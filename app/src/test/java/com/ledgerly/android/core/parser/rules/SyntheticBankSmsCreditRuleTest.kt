package com.ledgerly.android.core.parser.rules

import com.google.common.truth.Truth.assertThat
import com.ledgerly.android.core.parser.model.NotificationPayload
import com.ledgerly.android.core.parser.model.ParsedPaymentMode
import com.ledgerly.android.core.parser.model.ParserResult
import com.ledgerly.android.core.parser.model.SettlementEvidence
import com.ledgerly.android.core.parser.model.TransactionDirection
import com.ledgerly.android.core.parser.model.TransactionStatus
import org.junit.Test

class SyntheticBankSmsCreditRuleTest {

    private val rule = SyntheticBankSmsCreditRule()

    @Test
    fun evaluate_bankCreditWithUpiDescriptor_hdfcStyle() {
        val payload = NotificationPayload(
            title = "HDFCBK",
            text = "Your A/C ending with 4589 is credited with INR 3,400.00 on 22-Nov-26 by UPI/CR/432789123456/Suresh. Bal: INR 15,200.00",
            postTimestamp = 1732280000000L
        )

        val result = rule.evaluate(payload)
        assertThat(result).isInstanceOf(ParserResult.Success::class.java)

        val txn = (result as ParserResult.Success).transaction
        assertThat(txn.direction).isEqualTo(TransactionDirection.CREDIT)
        // Must extract 3,400.00 (340000L paise), NOT the balance 15,200.00 (1520000L paise)!
        assertThat(txn.amountInPaise).isEqualTo(340000L)
        assertThat(txn.referenceId).isEqualTo("432789123456")
        assertThat(txn.partyName).isEqualTo("Suresh")
        assertThat(txn.paymentMode).isEqualTo(ParsedPaymentMode.UPI)
        assertThat(txn.status).isEqualTo(TransactionStatus.SUCCESS)
        assertThat(txn.settlementEvidence).isEqualTo(SettlementEvidence.EXPLICIT_SETTLED)
    }

    @Test
    fun evaluate_genericBankCredit_missingPartyStrictlyNull() {
        val payload = NotificationPayload(
            title = "Bank Alert",
            text = "A/c *1234 credited by Rs 500.00 on 22-Nov-26. Ref: 432109876543",
            postTimestamp = 1732280000000L
        )

        val result = rule.evaluate(payload)
        assertThat(result).isInstanceOf(ParserResult.Success::class.java)

        val txn = (result as ParserResult.Success).transaction
        assertThat(txn.direction).isEqualTo(TransactionDirection.CREDIT)
        assertThat(txn.amountInPaise).isEqualTo(50000L)
        assertThat(txn.partyName).isNull()
        assertThat(txn.referenceId).isEqualTo("432109876543")
        assertThat(txn.paymentMode).isEqualTo(ParsedPaymentMode.BANK_TRANSFER)
    }
}
