package com.ledgerly.android.core.parser.rules

import com.google.common.truth.Truth.assertThat
import com.ledgerly.android.core.parser.model.NotificationPayload
import com.ledgerly.android.core.parser.model.ParserResult
import com.ledgerly.android.core.parser.model.SettlementEvidence
import com.ledgerly.android.core.parser.model.TransactionDirection
import com.ledgerly.android.core.parser.model.TransactionStatus
import org.junit.Test

class SyntheticBankSmsDebitRuleTest {

    private val rule = SyntheticBankSmsDebitRule()

    @Test
    fun evaluate_bankDebit_sbiStyle() {
        val payload = NotificationPayload(
            title = "SBISMS",
            text = "Dear SBI User, your A/c X9876 debited by Rs 450.00 on 22Nov26 transfer to Raju G. Ref No 432998877112",
            postTimestamp = 1732280000000L
        )

        val result = rule.evaluate(payload)
        assertThat(result).isInstanceOf(ParserResult.Success::class.java)

        val txn = (result as ParserResult.Success).transaction
        assertThat(txn.direction).isEqualTo(TransactionDirection.DEBIT)
        assertThat(txn.amountInPaise).isEqualTo(45000L)
        assertThat(txn.partyName).isEqualTo("Raju G")
        assertThat(txn.referenceId).isEqualTo("432998877112")
        assertThat(txn.status).isEqualTo(TransactionStatus.SUCCESS)
        assertThat(txn.settlementEvidence).isEqualTo(SettlementEvidence.EXPLICIT_SETTLED)
    }

    @Test
    fun evaluate_paidWithTrailingSlash() {
        val payload = NotificationPayload(
            title = "Bank Alert",
            text = "Paid Rs 1500/- to Wholesale Vegies on 22/11",
            postTimestamp = 1732280000000L
        )

        val result = rule.evaluate(payload)
        assertThat(result).isInstanceOf(ParserResult.Success::class.java)

        val txn = (result as ParserResult.Success).transaction
        assertThat(txn.direction).isEqualTo(TransactionDirection.DEBIT)
        assertThat(txn.amountInPaise).isEqualTo(150000L)
        assertThat(txn.partyName).isEqualTo("Wholesale Vegies")
        assertThat(txn.referenceId).isNull()
    }
}
