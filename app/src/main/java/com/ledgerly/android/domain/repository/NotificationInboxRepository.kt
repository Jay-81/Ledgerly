package com.ledgerly.android.domain.repository

import com.ledgerly.android.core.parser.model.ParserResult
import com.ledgerly.android.domain.model.NotificationInboxItem
import com.ledgerly.android.domain.model.PaymentMode
import kotlinx.coroutines.flow.Flow

/**
 * Repository interface for managing the notification review inbox.
 *
 * Invariant: Unconfirmed inbox items never affect ledger totals.
 * Only explicit confirmation promotes an inbox item to the authoritative transactions table.
 */
interface NotificationInboxRepository {

    /** Emits all pending review notifications ordered by timestamp descending */
    fun getPendingReviewItems(): Flow<List<NotificationInboxItem>>

    /** Emits all inbox items including confirmed and dismissed */
    fun getAllInboxItems(): Flow<List<NotificationInboxItem>>

    /** Retrieves a single inbox item by ID */
    suspend fun getInboxItemById(id: Long): NotificationInboxItem?

    /**
     * Records a normalization engine ParserResult into the staging inbox.
     * NonTransactional results are discarded immediately (returns null).
     * Returns the generated inbox ID, or existing ID if high-confidence duplicate matched.
     */
    suspend fun recordParserResult(result: ParserResult): Long?

    /**
     * Explicitly confirms an inbox item, creating an authoritative entry in the `transactions` table.
     *
     * Financial Safety Invariants:
     * - Only unambiguous SUCCESS parser outcomes with confirmed settlement evidence may be confirmed.
     * - Rejects FAILED, PENDING, UNKNOWN, AMBIGUOUS and UNRECOGNIZED items.
     * - Rejects indeterminate direction or amount <= 0.
     * - Atomic execution inside a database transaction with concurrency protection.
     *
     * Returns the newly generated transaction ID.
     */
    suspend fun confirmTransaction(
        inboxId: Long,
        customPartyName: String? = null,
        customNote: String? = null,
        customPaymentMode: PaymentMode? = null
    ): Long

    /** Dismisses an inbox item without creating a ledger transaction */
    suspend fun dismissInboxItem(inboxId: Long)

    /**
     * Pruning retention policy:
     * Deletes resolved (CONFIRMED or DISMISSED) inbox items older than retentionDays.
     * Invariant: Never deletes PENDING_REVIEW items and never touches authoritative transactions.
     * Returns count of pruned records.
     */
    suspend fun pruneResolvedItems(retentionDays: Int = 30): Int
}
