package com.ledgerly.android.core.database.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.ledgerly.android.core.database.entity.NotificationInboxEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface NotificationInboxDao {

    @Query("SELECT * FROM notification_inbox ORDER BY post_timestamp DESC")
    fun getAllInboxItems(): Flow<List<NotificationInboxEntity>>

    @Query("SELECT * FROM notification_inbox WHERE review_status = 'PENDING_REVIEW' ORDER BY post_timestamp DESC")
    fun getPendingReviewItems(): Flow<List<NotificationInboxEntity>>

    @Query("SELECT * FROM notification_inbox WHERE id = :id LIMIT 1")
    suspend fun getInboxItemById(id: Long): NotificationInboxEntity?

    @Query("SELECT * FROM notification_inbox WHERE dedup_token = :dedupToken")
    suspend fun getInboxItemsByDedupToken(dedupToken: String): List<NotificationInboxEntity>

    @Query("SELECT * FROM notification_inbox WHERE post_timestamp BETWEEN :startTime AND :endTime ORDER BY post_timestamp DESC")
    suspend fun getItemsInTimeWindow(startTime: Long, endTime: Long): List<NotificationInboxEntity>

    @Query("SELECT * FROM notification_inbox ORDER BY post_timestamp DESC")
    suspend fun getAllInboxItemsSnapshot(): List<NotificationInboxEntity>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertInboxItem(item: NotificationInboxEntity): Long

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertInboxItemAbortOnConflict(item: NotificationInboxEntity): Long

    @Query("DELETE FROM notification_inbox")
    suspend fun deleteAllInboxItems()

    @Update
    suspend fun updateInboxItem(item: NotificationInboxEntity)

    @Query("UPDATE notification_inbox SET review_status = :reviewStatus, associated_transaction_id = :associatedTransactionId WHERE id = :id")
    suspend fun updateReviewStatus(id: Long, reviewStatus: String, associatedTransactionId: Long?)

    /**
     * Atomic conditional update for concurrency safety.
     * Claims an inbox item by transitioning from PENDING_REVIEW to CONFIRMED
     * with associated_transaction_id = NULL (foreign-key safe before transaction insertion).
     * Returns 1 if successfully transitioned, or 0 if item was already modified or not in PENDING_REVIEW.
     */
    @Query("UPDATE notification_inbox SET review_status = 'CONFIRMED', associated_transaction_id = NULL WHERE id = :id AND review_status = 'PENDING_REVIEW'")
    suspend fun markConfirmedAtomic(id: Long): Int

    /**
     * Pruning retention policy:
     * Deletes resolved (CONFIRMED or DISMISSED) inbox items older than cutoffEpoch.
     * Invariant: Never deletes PENDING_REVIEW items and never touches authoritative transactions.
     */
    @Query("DELETE FROM notification_inbox WHERE (review_status = 'CONFIRMED' OR review_status = 'DISMISSED') AND post_timestamp < :cutoffEpoch")
    suspend fun pruneResolvedInboxItems(cutoffEpoch: Long): Int

    @Delete
    suspend fun deleteInboxItem(item: NotificationInboxEntity)
}
