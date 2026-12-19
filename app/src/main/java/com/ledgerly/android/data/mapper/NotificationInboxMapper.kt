package com.ledgerly.android.data.mapper

import com.ledgerly.android.core.database.entity.NotificationInboxEntity
import com.ledgerly.android.core.parser.model.ParsedPaymentMode
import com.ledgerly.android.core.parser.model.TransactionDirection
import com.ledgerly.android.core.parser.model.TransactionStatus
import com.ledgerly.android.domain.model.NotificationInboxItem
import com.ledgerly.android.domain.model.ReviewStatus

fun NotificationInboxEntity.toDomain(): NotificationInboxItem {
    return NotificationInboxItem(
        id = id,
        postTimestamp = postTimestamp,
        sourcePackage = sourcePackage,
        direction = direction?.let {
            try {
                TransactionDirection.valueOf(it)
            } catch (e: Exception) {
                null
            }
        },
        amountInPaise = amountInPaise,
        currency = currency,
        partyName = partyName,
        paymentMode = paymentMode?.let {
            try {
                ParsedPaymentMode.valueOf(it)
            } catch (e: Exception) {
                null
            }
        },
        dedupToken = dedupToken,
        status = try {
            TransactionStatus.valueOf(status)
        } catch (e: Exception) {
            TransactionStatus.UNKNOWN
        },
        parseResultType = parseResultType,
        reviewStatus = try {
            ReviewStatus.valueOf(reviewStatus)
        } catch (e: Exception) {
            ReviewStatus.PENDING_REVIEW
        },
        associatedTransactionId = associatedTransactionId,
        ruleIdentifier = ruleIdentifier,
        settlementEvidence = settlementEvidence,
        explanation = explanation,
        createdAt = createdAt
    )
}

fun NotificationInboxItem.toEntity(): NotificationInboxEntity {
    return NotificationInboxEntity(
        id = id,
        postTimestamp = postTimestamp,
        sourcePackage = sourcePackage,
        direction = direction?.name,
        amountInPaise = amountInPaise,
        currency = currency,
        partyName = partyName,
        paymentMode = paymentMode?.name,
        dedupToken = dedupToken,
        status = status.name,
        parseResultType = parseResultType,
        reviewStatus = reviewStatus.name,
        associatedTransactionId = associatedTransactionId,
        ruleIdentifier = ruleIdentifier,
        settlementEvidence = settlementEvidence,
        explanation = explanation,
        createdAt = createdAt
    )
}
