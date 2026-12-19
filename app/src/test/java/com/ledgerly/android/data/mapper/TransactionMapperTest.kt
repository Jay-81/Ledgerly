package com.ledgerly.android.data.mapper

import com.google.common.truth.Truth.assertThat
import com.ledgerly.android.core.database.entity.TransactionEntity
import com.ledgerly.android.domain.model.PaymentMode
import com.ledgerly.android.domain.model.Transaction
import com.ledgerly.android.domain.model.TransactionType
import org.junit.Test

class TransactionMapperTest {

    @Test
    fun toDomain_mapsAllFieldsCorrectly() {
        val entity = TransactionEntity(
            id = 42L,
            amountInPaise = 250000L,
            type = "CREDIT",
            paymentMode = "UPI",
            partyName = "Kavitha",
            note = "Provisions",
            timestamp = 1700000000000L,
            syncStatus = "LOCAL_ONLY"
        )

        val domain = entity.toDomain()

        assertThat(domain.id).isEqualTo(42L)
        assertThat(domain.amountInPaise).isEqualTo(250000L)
        assertThat(domain.type).isEqualTo(TransactionType.CREDIT)
        assertThat(domain.paymentMode).isEqualTo(PaymentMode.UPI)
        assertThat(domain.partyName).isEqualTo("Kavitha")
        assertThat(domain.note).isEqualTo("Provisions")
        assertThat(domain.timestamp).isEqualTo(1700000000000L)
    }

    @Test
    fun toEntity_mapsAllFieldsCorrectly() {
        val domain = Transaction(
            id = 10L,
            amountInPaise = 50000L,
            type = TransactionType.DEBIT,
            paymentMode = PaymentMode.CASH,
            partyName = "Vendor",
            note = "Milk delivery",
            timestamp = 1700000005000L
        )

        val entity = domain.toEntity()

        assertThat(entity.id).isEqualTo(10L)
        assertThat(entity.amountInPaise).isEqualTo(50000L)
        assertThat(entity.type).isEqualTo("DEBIT")
        assertThat(entity.paymentMode).isEqualTo("CASH")
        assertThat(entity.partyName).isEqualTo("Vendor")
        assertThat(entity.note).isEqualTo("Milk delivery")
        assertThat(entity.syncStatus).isEqualTo("LOCAL_ONLY")
    }

    @Test
    fun toDomain_unknownTypeFallback_defaultsGracefully() {
        val entity = TransactionEntity(
            id = 1L,
            amountInPaise = 1000L,
            type = "UNKNOWN_TYPE",
            paymentMode = "UNKNOWN_MODE",
            partyName = "Test",
            note = "",
            timestamp = 1000L
        )

        val domain = entity.toDomain()
        assertThat(domain.type).isEqualTo(TransactionType.CREDIT)
        assertThat(domain.paymentMode).isEqualTo(PaymentMode.CASH)
    }
}
