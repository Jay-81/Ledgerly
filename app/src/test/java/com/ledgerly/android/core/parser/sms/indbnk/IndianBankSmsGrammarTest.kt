package com.ledgerly.android.core.parser.sms.indbnk

import com.google.common.truth.Truth.assertThat
import com.ledgerly.android.core.parser.model.SettlementEvidence
import com.ledgerly.android.core.parser.model.TransactionDirection
import com.ledgerly.android.core.parser.sms.BankSmsContext
import com.ledgerly.android.core.parser.sms.BankSmsParseResult
import com.ledgerly.android.core.parser.sms.BankSmsPaymentChannel
import com.ledgerly.android.core.parser.sms.NonSettledKind
import com.ledgerly.android.core.sms.header.SmsHeaderCategory
import org.junit.Test

class IndianBankSmsGrammarTest {

    private val grammar = IndianBankSmsGrammarSet()
    private val context = BankSmsContext(
        bankId = "INDIAN_BANK",
        sourceId = "sms:bank:indian_bank",
        displayLabel = "Indian Bank SMS",
        headerCategory = SmsHeaderCategory.SERVICE,
        receiptTimestampMillis = 1_797_690_000_000L
    )

    @Test
    fun creditV1_parsesObservedIndianBankCreditSample() {
        val body = "Your A/c *3272 is credited with Rs.1.00 on 13-12-26 by RAJA. RRN 634712345678. Available balance is Rs.135.50 - Indian Bank"
        val result = grammar.parse(body, context) as BankSmsParseResult.Transaction

        val c = result.candidate
        assertThat(c.grammarId).isEqualTo("INDBNK_CREDIT_V1")
        assertThat(c.direction).isEqualTo(TransactionDirection.CREDIT)
        assertThat(c.amountMinorUnits).isEqualTo(100L)
        assertThat(c.availableBalanceMinorUnits).isEqualTo(13_550L)
        assertThat(c.accountLastFour).isEqualTo("3272")
        assertThat(c.counterparty).isEqualTo("RAJA")
        assertThat(c.referenceId).isEqualTo("634712345678")
        assertThat(c.paymentChannel).isNull()
        assertThat(c.transactionDate).isEqualTo("13-12-26")
        assertThat(c.transactionTime).isNull()
        assertThat(c.transactionTimestampMillis).isNull()
        assertThat(c.receiptTimestampMillis).isEqualTo(1_797_690_000_000L)
        assertThat(c.settlementEvidence).isEqualTo(SettlementEvidence.EXPLICIT_SETTLED)
    }

    @Test
    fun creditV1_keepsTransactionTimestampNullWhenDateAbsentAndSupportsIndianGrouping() {
        val body = "Your A/c *3272 is credited with Rs.1,25,000.50 by ACME TRADERS. Available balance is Rs.2,00,000.00 - Indian Bank"
        val result = grammar.parse(body, context) as BankSmsParseResult.Transaction

        assertThat(result.candidate.amountMinorUnits).isEqualTo(12_500_050L)
        assertThat(result.candidate.availableBalanceMinorUnits).isEqualTo(20_000_000L)
        assertThat(result.candidate.transactionTimestampMillis).isNull()
        assertThat(result.candidate.receiptTimestampMillis).isEqualTo(1_797_690_000_000L)
    }

    @Test
    fun debitV1_parsesObservedIndianBankDebitSample() {
        val body = "Sent Rs.1.00 from A/c *3272 on 13-12-26 to KAVITHA. RRN 634798765432. Avl Bal Rs.134.50. Not you? SMS BLOCK 3272 to 9289592895 - Indian Bank"
        val result = grammar.parse(body, context) as BankSmsParseResult.Transaction

        val c = result.candidate
        assertThat(c.grammarId).isEqualTo("INDBNK_DEBIT_V1")
        assertThat(c.direction).isEqualTo(TransactionDirection.DEBIT)
        assertThat(c.amountMinorUnits).isEqualTo(100L)
        assertThat(c.availableBalanceMinorUnits).isEqualTo(13_450L)
        assertThat(c.accountLastFour).isEqualTo("3272")
        assertThat(c.counterparty).isEqualTo("KAVITHA")
        assertThat(c.referenceId).isEqualTo("634798765432")
        assertThat(c.settlementEvidence).isEqualTo(SettlementEvidence.EXPLICIT_SETTLED)
    }

    @Test
    fun debitV1_rejectsUnrestrictedSentKeywordWithoutObservedStructure() {
        val body = "We sent your new debit card statement for Rs.500.00 to your email."
        assertThat(grammar.parse(body, context)).isEqualTo(BankSmsParseResult.Unrecognized)
    }

    @Test
    fun atmCreditV1_parsesObservedIndianBankAtmCreditSampleWithoutAssumingCashDeposit() {
        val body = "Rs.7,000 credited to Indian Bank A/c XX6327 through ATM:S1C003942 on 14-12-26 20:10. Avl Bal: Rs.7,634.50."
        val result = grammar.parse(body, context) as BankSmsParseResult.Transaction

        val c = result.candidate
        assertThat(c.grammarId).isEqualTo("INDBNK_ATM_CREDIT_V1")
        assertThat(c.direction).isEqualTo(TransactionDirection.CREDIT)
        assertThat(c.amountMinorUnits).isEqualTo(700_000L)
        assertThat(c.availableBalanceMinorUnits).isEqualTo(763_450L)
        assertThat(c.accountLastFour).isEqualTo("6327")
        assertThat(c.paymentChannel).isEqualTo(BankSmsPaymentChannel.ATM)
        assertThat(c.referenceId).isEqualTo("S1C003942")
        assertThat(c.counterparty).isNull()
        assertThat(c.transactionDate).isEqualTo("14-12-26")
        assertThat(c.transactionTime).isEqualTo("20:10")
        assertThat(c.transactionTimestampMillis).isNotNull()
        assertThat(c.settlementEvidence).isEqualTo(SettlementEvidence.EXPLICIT_SETTLED)
    }

    @Test
    fun nonTransactional_otpPromoAndBalanceEnquiry() {
        val otp = grammar.parse("Your OTP for Indian Bank transaction is 482913. Do not share this code.", context)
        assertThat(otp).isInstanceOf(BankSmsParseResult.NonTransactional::class.java)

        val promo = grammar.parse("Special offer! Get a pre-approved loan at 8.5% interest rate. Apply now!", context)
        assertThat(promo).isInstanceOf(BankSmsParseResult.NonTransactional::class.java)

        val bal = grammar.parse("Available balance in your A/c *3272 is Rs.8,500.00 - Indian Bank", context)
        assertThat(bal).isInstanceOf(BankSmsParseResult.NonTransactional::class.java)
    }

    @Test
    fun nonSettledAndContradictoryAndCombined_areClassifiedSafely() {
        val failed = grammar.parse("Your payment of Rs. 500.00 from A/c *3272 has failed.", context) as BankSmsParseResult.NonSettled
        assertThat(failed.kind).isEqualTo(NonSettledKind.FAILED)
        assertThat(failed.amountMinorUnits).isEqualTo(50_000L)

        val pending = grammar.parse("Your transfer of Rs. 500.00 from A/c *3272 is currently pending.", context) as BankSmsParseResult.NonSettled
        assertThat(pending.kind).isEqualTo(NonSettledKind.PENDING)
        assertThat(pending.amountMinorUnits).isEqualTo(50_000L)

        val reversal = grammar.parse("Your A/c *3272 is credited with Rs.500.00 on 13-12-26. The transaction has been reversed.", context) as BankSmsParseResult.NonSettled
        assertThat(reversal.kind).isEqualTo(NonSettledKind.REVERSAL_OR_REFUND)
        assertThat(reversal.direction).isNull()
        assertThat(reversal.amountMinorUnits).isEqualTo(50_000L)

        val refund = grammar.parse("Your A/c *3272 is credited with Rs.500.00 as refund.", context) as BankSmsParseResult.NonSettled
        assertThat(refund.kind).isEqualTo(NonSettledKind.REVERSAL_OR_REFUND)
        assertThat(refund.direction).isNull()

        val combined = grammar.parse(
            "Your A/c *3272 is credited with Rs.1.00 on 13-12-26 by A. Sent Rs.1.00 from A/c *3272 on 13-12-26 to B.",
            context
        )
        assertThat(combined).isInstanceOf(BankSmsParseResult.Ambiguous::class.java)

        val zeroAmt = grammar.parse("Your A/c *3272 is credited with Rs.0.00 on 13-12-26 by A.", context)
        assertThat(zeroAmt).isEqualTo(BankSmsParseResult.Unrecognized)
    }
}
