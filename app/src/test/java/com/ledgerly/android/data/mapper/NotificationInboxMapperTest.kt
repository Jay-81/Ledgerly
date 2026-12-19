package com.ledgerly.android.data.mapper

import com.google.common.truth.Truth.assertThat
import com.ledgerly.android.core.database.entity.NotificationInboxEntity
import com.ledgerly.android.core.parser.model.ParsedPaymentMode
import com.ledgerly.android.core.parser.model.TransactionDirection
import com.ledgerly.android.core.parser.model.TransactionStatus
import com.ledgerly.android.domain.model.NotificationInboxItem
import com.ledgerly.android.domain.model.ReviewStatus
import org.junit.Test

class NotificationInboxMapperTest {

    @Test
    fun toDomain_mapsAllEntityFieldsCorrectly() {
        val entity = NotificationInboxEntity(
            id = 42L,
            postTimestamp = 1732280000000L,
            sourcePackage = "com.google.android.apps.nbu.paisa.user",
            direction = "CREDIT",
            amountInPaise = 50000L,
            currency = "INR",
            partyName = "Ramesh",
            paymentMode = "UPI",
            dedupToken = "hmac_token_abc",
            status = "SUCCESS",
            parseResultType = "SUCCESS",
            reviewStatus = "PENDING_REVIEW",
            associatedTransactionId = null,
            ruleIdentifier = "SYNTHETIC_UPI_PUSH_RULE",
            explanation = "Parsed by SYNTHETIC_UPI_PUSH_RULE"
        )

        val domain = entity.toDomain()

        assertThat(domain.id).isEqualTo(42L)
        assertThat(domain.direction).isEqualTo(TransactionDirection.CREDIT)
        assertThat(domain.amountInPaise).isEqualTo(50000L)
        assertThat(domain.currency).isEqualTo("INR")
        assertThat(domain.partyName).isEqualTo("Ramesh")
        assertThat(domain.paymentMode).isEqualTo(ParsedPaymentMode.UPI)
        assertThat(domain.dedupToken).isEqualTo("hmac_token_abc")
        assertThat(domain.status).isEqualTo(TransactionStatus.SUCCESS)
        assertThat(domain.reviewStatus).isEqualTo(ReviewStatus.PENDING_REVIEW)
        assertThat(domain.associatedTransactionId).isNull()
    }

    @Test
    fun toEntity_mapsAllDomainFieldsCorrectly() {
        val domain = NotificationInboxItem(
            id = 101L,
            postTimestamp = 1732280000000L,
            sourcePackage = "com.phonepe.app",
            direction = TransactionDirection.DEBIT,
            amountInPaise = 30000L,
            currency = "INR",
            partyName = "Bakery",
            paymentMode = ParsedPaymentMode.UPI,
            dedupToken = "hmac_token_xyz",
            status = TransactionStatus.SUCCESS,
            parseResultType = "SUCCESS",
            reviewStatus = ReviewStatus.CONFIRMED,
            associatedTransactionId = 999L,
            ruleIdentifier = "SYNTHETIC_UPI_PUSH_RULE",
            explanation = "Confirmed entry"
        )

        val entity = domain.toEntity()

        assertThat(entity.id).isEqualTo(101L)
        assertThat(entity.direction).isEqualTo("DEBIT")
        assertThat(entity.amountInPaise).isEqualTo(30000L)
        assertThat(entity.partyName).isEqualTo("Bakery")
        assertThat(entity.paymentMode).isEqualTo("UPI")
        assertThat(entity.dedupToken).isEqualTo("hmac_token_xyz")
        assertThat(entity.status).isEqualTo("SUCCESS")
        assertThat(entity.reviewStatus).isEqualTo("CONFIRMED")
        assertThat(entity.associatedTransactionId).isEqualTo(999L)
    }

    @Test
    fun toDomain_handlesNullOptionalFieldsWithoutDefaulting() {
        val entity = NotificationInboxEntity(
            id = 5L,
            postTimestamp = 1732280000000L,
            sourcePackage = null,
            direction = null,
            amountInPaise = null,
            partyName = null,
            paymentMode = null,
            dedupToken = null,
            status = "UNKNOWN",
            parseResultType = "AMBIGUOUS",
            explanation = "Ambiguous"
        )

        val domain = entity.toDomain()

        assertThat(domain.direction).isNull()
        assertThat(domain.amountInPaise).isNull()
        assertThat(domain.partyName).isNull()
        assertThat(domain.paymentMode).isNull()
        assertThat(domain.dedupToken).isNull()
        assertThat(domain.status).isEqualTo(TransactionStatus.UNKNOWN)
    }
}
