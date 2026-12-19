package com.ledgerly.android.data.mapper

import com.ledgerly.android.core.database.entity.TransactionEntity
import com.ledgerly.android.domain.model.PaymentMode
import com.ledgerly.android.domain.model.Transaction
import com.ledgerly.android.domain.model.TransactionType

fun TransactionEntity.toDomain(): Transaction {
    return Transaction(
        id = id,
        amountInPaise = amountInPaise,
        type = try {
            TransactionType.valueOf(type)
        } catch (e: Exception) {
            TransactionType.CREDIT
        },
        paymentMode = try {
            PaymentMode.valueOf(paymentMode)
        } catch (e: Exception) {
            PaymentMode.CASH
        },
        partyName = partyName,
        note = note,
        timestamp = timestamp
    )
}

fun Transaction.toEntity(): TransactionEntity {
    return TransactionEntity(
        id = id,
        amountInPaise = amountInPaise,
        type = type.name,
        paymentMode = paymentMode.name,
        partyName = partyName,
        note = note,
        timestamp = timestamp,
        syncStatus = "LOCAL_ONLY"
    )
}
