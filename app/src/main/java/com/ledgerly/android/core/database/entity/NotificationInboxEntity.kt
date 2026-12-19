package com.ledgerly.android.core.database.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Entity representing a privacy-minimized notification in the staging inbox.
 *
 * Privacy & Financial Safety Invariants:
 * - Never stores raw notification title, raw notification body, OTPs, account numbers,
 *   or original transaction reference IDs.
 * - Stores only structured parsed fields and an optional keyed, non-reversible HMAC token
 *   (`dedup_token`) for duplicate detection.
 * - Rows in this table do NOT affect the merchant's authoritative ledger or dashboard balance
 *   until explicitly confirmed and migrated into the [TransactionEntity] table.
 */
@Entity(
    tableName = "notification_inbox",
    foreignKeys = [
        ForeignKey(
            entity = TransactionEntity::class,
            parentColumns = ["id"],
            childColumns = ["associated_transaction_id"],
            onDelete = ForeignKey.SET_NULL
        )
    ],
    indices = [
        Index(value = ["dedup_token"]),
        Index(value = ["post_timestamp"]),
        Index(value = ["associated_transaction_id"])
    ]
)
data class NotificationInboxEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,

    @ColumnInfo(name = "post_timestamp")
    val postTimestamp: Long,

    @ColumnInfo(name = "source_package")
    val sourcePackage: String?,

    @ColumnInfo(name = "direction")
    val direction: String?, // "CREDIT", "DEBIT", or null if indeterminate

    @ColumnInfo(name = "amount_in_paise")
    val amountInPaise: Long?, // Nullable for ambiguous payloads

    @ColumnInfo(name = "currency")
    val currency: String = "INR",

    @ColumnInfo(name = "party_name")
    val partyName: String?,

    @ColumnInfo(name = "payment_mode")
    val paymentMode: String?, // "UPI", "BANK_TRANSFER", etc.

    @ColumnInfo(name = "dedup_token")
    val dedupToken: String? = null,

    @ColumnInfo(name = "status")
    val status: String, // "SUCCESS", "PENDING", "FAILED", "UNKNOWN"

    @ColumnInfo(name = "parse_result_type")
    val parseResultType: String, // "SUCCESS", "AMBIGUOUS"

    @ColumnInfo(name = "review_status")
    val reviewStatus: String = "PENDING_REVIEW", // "PENDING_REVIEW", "CONFIRMED", "DISMISSED"

    @ColumnInfo(name = "associated_transaction_id")
    val associatedTransactionId: Long? = null,

    @ColumnInfo(name = "rule_identifier")
    val ruleIdentifier: String? = null,

    @ColumnInfo(name = "settlement_evidence")
    val settlementEvidence: String? = null, // "EXPLICIT_SETTLED", "PENDING_SETTLEMENT", etc.

    @ColumnInfo(name = "explanation")
    val explanation: String,

    @ColumnInfo(name = "created_at")
    val createdAt: Long = System.currentTimeMillis()
)
