package com.ledgerly.android.debug

import com.google.common.truth.Truth.assertThat
import com.ledgerly.android.core.parser.DefaultNotificationNormalizationEngine
import com.ledgerly.android.core.parser.model.AmbiguityReason
import com.ledgerly.android.core.parser.model.NotificationPayload
import com.ledgerly.android.core.parser.model.ParsedPaymentMode
import com.ledgerly.android.core.parser.model.ParserResult
import com.ledgerly.android.core.parser.model.SettlementEvidence
import com.ledgerly.android.core.parser.model.TransactionDirection
import com.ledgerly.android.core.parser.model.TransactionStatus
import org.junit.Test

class DebugSyntheticNotificationFixturesTest {

    private val engine = DefaultNotificationNormalizationEngine()
    private val debugFilter = DebugNotificationSourceFilter()

    @Test
    fun debugFilter_acceptsLedgerlyDebugPackage_withoutModifyingDefaultAllowlist() {
        assertThat(debugFilter.isSupported("com.ledgerly.android")).isTrue()
        assertThat(debugFilter.isSupported("com.whatsapp")).isFalse()
    }

    @Test
    fun syntheticFixtures_parseToExpectedParserResults() {
        fun parseScenario(scenario: SyntheticScenario, suffix: String): ParserResult {
            val (title, text) = DebugSyntheticNotificationGenerator.buildFixtureStrings(scenario, suffix)
            val payload = NotificationPayload(
                title = title,
                text = text,
                subText = DebugSyntheticNotificationGenerator.SYNTHETIC_SUBTEXT,
                postTimestamp = 1_732_600_000_000L,
                sourcePackage = DebugNotificationSourceFilter.DEBUG_PACKAGE,
                channelId = DebugSyntheticNotificationGenerator.CHANNEL_ID
            )
            return engine.parse(payload)
        }

        val credit = parseScenario(SyntheticScenario.CREDIT_SUCCESS, "T01") as ParserResult.Success
        assertThat(credit.transaction.direction).isEqualTo(TransactionDirection.CREDIT)
        assertThat(credit.transaction.amountInPaise).isEqualTo(75000L)
        assertThat(credit.transaction.partyName).isEqualTo("Test Customer")
        assertThat(credit.transaction.paymentMode).isEqualTo(ParsedPaymentMode.UPI)
        assertThat(credit.transaction.referenceId).isEqualTo("SYNCRT01")
        assertThat(credit.transaction.status).isEqualTo(TransactionStatus.SUCCESS)
        assertThat(credit.transaction.settlementEvidence).isEqualTo(SettlementEvidence.EXPLICIT_SETTLED)

        val debit = parseScenario(SyntheticScenario.DEBIT_SUCCESS, "T02") as ParserResult.Success
        assertThat(debit.transaction.direction).isEqualTo(TransactionDirection.DEBIT)
        assertThat(debit.transaction.amountInPaise).isEqualTo(32000L)
        assertThat(debit.transaction.partyName).isEqualTo("Test Supplier")
        assertThat(debit.transaction.paymentMode).isEqualTo(ParsedPaymentMode.UPI)
        assertThat(debit.transaction.referenceId).isEqualTo("SYNDBT02")
        assertThat(debit.transaction.status).isEqualTo(TransactionStatus.SUCCESS)
        assertThat(debit.transaction.settlementEvidence).isEqualTo(SettlementEvidence.EXPLICIT_SETTLED)

        val pending = parseScenario(SyntheticScenario.PENDING, "T03") as ParserResult.Success
        assertThat(pending.transaction.status).isEqualTo(TransactionStatus.PENDING)
        assertThat(pending.transaction.settlementEvidence).isEqualTo(SettlementEvidence.PENDING_SETTLEMENT)

        val failed = parseScenario(SyntheticScenario.FAILED, "T04") as ParserResult.Success
        assertThat(failed.transaction.status).isEqualTo(TransactionStatus.FAILED)
        assertThat(failed.transaction.settlementEvidence).isEqualTo(SettlementEvidence.FAILED_SETTLEMENT)

        val ambiguous = parseScenario(SyntheticScenario.AMBIGUOUS, "T05") as ParserResult.Ambiguous
        assertThat(ambiguous.reason).isEqualTo(AmbiguityReason.CONTRADICTORY_DIRECTION_KEYWORDS)

        val unrecognized = parseScenario(SyntheticScenario.UNRECOGNIZED, "T06")
        assertThat(unrecognized).isInstanceOf(ParserResult.Unrecognized::class.java)
    }
}
