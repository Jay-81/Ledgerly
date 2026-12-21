package com.ledgerly.android.data.repository

import androidx.room.withTransaction
import com.ledgerly.android.core.database.AppDatabase
import com.ledgerly.android.core.database.dao.NotificationInboxDao
import com.ledgerly.android.core.database.dao.TransactionDao
import com.ledgerly.android.core.database.entity.NotificationInboxEntity
import com.ledgerly.android.core.database.entity.TransactionEntity
import com.ledgerly.android.core.parser.dedup.DedupTokenProvider
import com.ledgerly.android.core.parser.dedup.DuplicateDetector
import com.ledgerly.android.core.parser.model.AmbiguityReason
import com.ledgerly.android.core.parser.model.NotificationPayload
import com.ledgerly.android.core.parser.model.ParsedPaymentMode
import com.ledgerly.android.core.parser.model.ParsedTransaction
import com.ledgerly.android.core.parser.model.ParserResult
import com.ledgerly.android.core.parser.model.SettlementEvidence
import com.ledgerly.android.core.parser.model.TransactionDirection
import com.ledgerly.android.core.parser.model.TransactionStatus
import com.ledgerly.android.core.parser.pipeline.TokenizerAndSanitizer
import com.ledgerly.android.data.mapper.toDomain
import com.ledgerly.android.domain.model.NotificationInboxItem
import com.ledgerly.android.domain.model.PaymentMode
import com.ledgerly.android.domain.model.ReviewStatus
import com.ledgerly.android.domain.model.TransactionType
import com.ledgerly.android.domain.repository.NotificationInboxRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class NotificationInboxRepositoryImpl @Inject constructor(
    private val database: AppDatabase,
    private val inboxDao: NotificationInboxDao,
    private val transactionDao: TransactionDao,
    private val dedupTokenProvider: DedupTokenProvider
) : NotificationInboxRepository {

    override fun getPendingReviewItems(): Flow<List<NotificationInboxItem>> {
        return inboxDao.getPendingReviewItems().map { list ->
            list.map { entity -> enrichWithDuplicateMetadata(entity) }
        }
    }

    override fun getAllInboxItems(): Flow<List<NotificationInboxItem>> {
        return inboxDao.getAllInboxItems().map { list ->
            list.map { entity -> enrichWithDuplicateMetadata(entity) }
        }
    }

    override suspend fun getInboxItemById(id: Long): NotificationInboxItem? {
        val entity = inboxDao.getInboxItemById(id) ?: return null
        return enrichWithDuplicateMetadata(entity)
    }

    override suspend fun recordParserResult(result: ParserResult): Long? {
        return when (result) {
            is ParserResult.NonTransactional,
            is ParserResult.Unrecognized -> {
                // Privacy Invariant: Non-transactional (OTPs, promos, balance checks) and
                // unrecognized messages (including personal messages) are NEVER persisted.
                null
            }

            is ParserResult.Success -> {
                val txn = result.transaction
                val dedupToken = dedupTokenProvider.computeToken(txn.referenceId)

                // Keyed Reference Token Deduplication & Collision Handling
                if (dedupToken != null) {
                    val existingWithToken = inboxDao.getInboxItemsByDedupToken(dedupToken)
                    val exactMatch = existingWithToken.firstOrNull { existing ->
                        existing.amountInPaise == txn.amountInPaise &&
                            existing.direction.equals(txn.direction.name, ignoreCase = true)
                    }
                    if (exactMatch != null) {
                        return exactMatch.id
                    }
                }

                // Sliding Window Fingerprint Check (using keyed token, never raw referenceId)
                val windowStart = txn.timestamp - 180_000L
                val windowEnd = txn.timestamp + 180_000L
                val recentEntities = inboxDao.getItemsInTimeWindow(windowStart, windowEnd)
                val recentTxns = recentEntities.mapNotNull { it.toParsedTransactionOrNull() }
                val txnForDedup = txn.copy(
                    referenceId = dedupToken,
                    rawPayload = NotificationPayload(
                        title = "",
                        text = "",
                        subText = null,
                        postTimestamp = txn.timestamp,
                        sourcePackage = txn.sourceApp
                    )
                )

                val dedupResult = DuplicateDetector.evaluate(txnForDedup, recentTxns)
                val safePartyName = txn.partyName
                    ?.let { TokenizerAndSanitizer.redactSensitiveData(it).trim() }
                    ?.takeIf { it.isNotEmpty() }

                val safeExplanation = if (dedupResult.isDuplicate) {
                    "Parsed by ${txn.ruleIdentifier} | Suspected duplicate: ${dedupResult.matchingStrategy}"
                } else {
                    "Parsed by ${txn.ruleIdentifier}"
                }

                val entity = NotificationInboxEntity(
                    postTimestamp = txn.timestamp,
                    sourcePackage = txn.sourceApp,
                    direction = txn.direction.name,
                    amountInPaise = txn.amountInPaise,
                    currency = txn.currency,
                    partyName = safePartyName,
                    paymentMode = txn.paymentMode?.name,
                    dedupToken = dedupToken,
                    status = txn.status.name,
                    parseResultType = "SUCCESS",
                    reviewStatus = ReviewStatus.PENDING_REVIEW.name,
                    ruleIdentifier = txn.ruleIdentifier,
                    settlementEvidence = txn.settlementEvidence.name,
                    explanation = safeExplanation
                )

                inboxDao.insertInboxItem(entity)
            }

            is ParserResult.Ambiguous -> {
                val payload = result.rawPayload
                val primaryCandidate = result.extractedCandidates.firstOrNull()
                val dedupToken = dedupTokenProvider.computeToken(primaryCandidate?.candidateReference)
                val (mappedStatus, mappedEvidence) = when (result.reason) {
                    AmbiguityReason.FAILED_TRANSACTION ->
                        TransactionStatus.FAILED.name to SettlementEvidence.FAILED_SETTLEMENT.name
                    AmbiguityReason.PENDING_TRANSACTION ->
                        TransactionStatus.PENDING.name to SettlementEvidence.PENDING_SETTLEMENT.name
                    AmbiguityReason.REVERSAL_OR_REFUND ->
                        TransactionStatus.UNKNOWN.name to SettlementEvidence.INSUFFICIENT_EVIDENCE.name
                    else ->
                        TransactionStatus.UNKNOWN.name to SettlementEvidence.INSUFFICIENT_EVIDENCE.name
                }

                val entity = NotificationInboxEntity(
                    postTimestamp = payload.postTimestamp,
                    sourcePackage = payload.sourcePackage,
                    direction = primaryCandidate?.possibleDirection?.name,
                    amountInPaise = primaryCandidate?.possibleAmountInPaise,
                    currency = "INR",
                    partyName = null,
                    paymentMode = null,
                    dedupToken = dedupToken,
                    status = mappedStatus,
                    parseResultType = "AMBIGUOUS",
                    reviewStatus = ReviewStatus.PENDING_REVIEW.name,
                    ruleIdentifier = result.reason.name,
                    settlementEvidence = mappedEvidence,
                    explanation = "Ambiguous: ${result.reason}"
                )

                inboxDao.insertInboxItem(entity)
            }
        }
    }

    override suspend fun confirmTransaction(
        inboxId: Long,
        customPartyName: String?,
        customNote: String?,
        customPaymentMode: PaymentMode?
    ): Long {
        val entity = inboxDao.getInboxItemById(inboxId)
            ?: throw IllegalArgumentException("Inbox item with id $inboxId not found.")

        // Strict Review Status Precondition
        if (entity.reviewStatus != ReviewStatus.PENDING_REVIEW.name) {
            throw IllegalStateException("Cannot confirm inbox item $inboxId with review status '${entity.reviewStatus}'. Only PENDING_REVIEW items can be confirmed.")
        }

        // Strict Financial Safety Precondition 1: Parser Outcome must be unambiguous SUCCESS
        if (entity.parseResultType != "SUCCESS") {
            throw IllegalStateException("Cannot confirm inbox item $inboxId with parse outcome '${entity.parseResultType}'. Only unambiguous SUCCESS items are eligible.")
        }

        // Strict Financial Safety Precondition 2: Settlement Status must be explicitly SUCCESS
        if (entity.status != TransactionStatus.SUCCESS.name) {
            throw IllegalStateException("Cannot promote transaction with settlement status '${entity.status}'. Only SUCCESS transactions may enter the authoritative ledger.")
        }

        // Strict Financial Safety Precondition 3: Explicit EXPLICIT_SETTLED Settlement Evidence (null is rejected)
        if (entity.settlementEvidence != SettlementEvidence.EXPLICIT_SETTLED.name) {
            throw IllegalStateException("Cannot confirm transaction with settlement evidence '${entity.settlementEvidence}'. Explicit EXPLICIT_SETTLED evidence is required.")
        }

        // Strict Financial Safety Precondition 4: Direction must be non-null and explicit
        val directionStr = entity.direction
            ?: throw IllegalStateException("Cannot confirm transaction with indeterminate direction.")

        val direction = try {
            TransactionDirection.valueOf(directionStr)
        } catch (e: Exception) {
            throw IllegalStateException("Invalid direction value: $directionStr")
        }

        // Strict Financial Safety Precondition 5: Amount must be non-null and > 0
        val amount = entity.amountInPaise
            ?: throw IllegalStateException("Cannot confirm transaction with missing amount.")

        if (amount <= 0) {
            throw IllegalStateException("Cannot confirm transaction with zero or negative amount.")
        }

        // Strict Financial Safety Precondition 6: Payment mode must be known or explicitly selected by merchant
        val paymentMode = customPaymentMode ?: mapParsedPaymentMode(entity.paymentMode)
            ?: throw IllegalStateException(
                "Cannot confirm transaction with unknown or unspecified payment mode '${entity.paymentMode}'. Explicit merchant payment mode selection is required."
            )

        val type = if (direction == TransactionDirection.CREDIT) TransactionType.CREDIT else TransactionType.DEBIT

        val finalPartyName = customPartyName ?: entity.partyName ?: ""
        val finalNote = customNote ?: "Imported from ${entity.sourcePackage ?: "notification"}"

        val transactionEntity = TransactionEntity(
            amountInPaise = amount,
            type = type.name,
            paymentMode = paymentMode.name,
            partyName = finalPartyName,
            note = finalNote,
            timestamp = entity.postTimestamp,
            syncStatus = "LOCAL_ONLY"
        )

        // Atomic Database Transaction with Concurrency Protection (SEC-02 & SEC-03)
        return database.withTransaction {
            // Atomic conditional claim ensures only 1 concurrent caller transitions the row.
            // Leaves associated_transaction_id = NULL until the ledger row is inserted (FK-safe).
            val rowsAffected = inboxDao.markConfirmedAtomic(id = inboxId)
            if (rowsAffected == 0) {
                throw IllegalStateException("Failed to confirm inbox item $inboxId: item is not in PENDING_REVIEW status or was modified concurrently.")
            }

            // Insert into authoritative transactions table and retrieve generated ID
            val newTxnId = transactionDao.insertTransaction(transactionEntity)

            // Link the real generated transaction ID to the inbox item
            inboxDao.updateReviewStatus(
                id = inboxId,
                reviewStatus = ReviewStatus.CONFIRMED.name,
                associatedTransactionId = newTxnId
            )

            newTxnId
        }
    }

    override suspend fun dismissInboxItem(inboxId: Long) {
        val entity = inboxDao.getInboxItemById(inboxId)
        if (entity != null && entity.reviewStatus == ReviewStatus.CONFIRMED.name) {
            throw IllegalStateException("Cannot dismiss an inbox item that has already been confirmed as an authoritative transaction.")
        }

        inboxDao.updateReviewStatus(
            id = inboxId,
            reviewStatus = ReviewStatus.DISMISSED.name,
            associatedTransactionId = null
        )
    }

    override suspend fun pruneResolvedItems(retentionDays: Int): Int {
        require(retentionDays >= 0) { "Retention days must be non-negative" }
        val cutoffEpoch = System.currentTimeMillis() - (retentionDays * 24L * 60L * 60L * 1000L)
        return inboxDao.pruneResolvedInboxItems(cutoffEpoch)
    }

    private fun mapParsedPaymentMode(rawMode: String?): PaymentMode? {
        val parsed = rawMode?.let {
            try {
                ParsedPaymentMode.valueOf(it)
            } catch (_: Exception) {
                null
            }
        } ?: return null

        return when (parsed) {
            ParsedPaymentMode.UPI -> PaymentMode.UPI
            ParsedPaymentMode.BANK_TRANSFER,
            ParsedPaymentMode.DEBIT_CARD,
            ParsedPaymentMode.CREDIT_CARD,
            ParsedPaymentMode.NET_BANKING -> PaymentMode.BANK
            ParsedPaymentMode.WALLET -> null // Requires explicit merchant selection
        }
    }

    private suspend fun enrichWithDuplicateMetadata(entity: NotificationInboxEntity): NotificationInboxItem {
        val base = entity.toDomain()
        val parsedTxn = entity.toParsedTransactionOrNull() ?: return base

        val windowStart = entity.postTimestamp - 180_000L
        val windowEnd = entity.postTimestamp + 180_000L
        val otherTxns = inboxDao.getItemsInTimeWindow(windowStart, windowEnd)
            .filter { it.id != entity.id }
            .mapNotNull { it.toParsedTransactionOrNull() }

        val dedupResult = DuplicateDetector.evaluate(parsedTxn, otherTxns)
        return if (dedupResult.isDuplicate) {
            base.copy(
                duplicateConfidence = dedupResult.confidence,
                duplicateStrategy = dedupResult.matchingStrategy
            )
        } else {
            base
        }
    }

    private fun NotificationInboxEntity.toParsedTransactionOrNull(): ParsedTransaction? {
        val dir = direction?.let {
            try {
                TransactionDirection.valueOf(it)
            } catch (e: Exception) {
                null
            }
        } ?: return null

        val amt = amountInPaise ?: return null
        if (amt <= 0) return null

        val stat = try {
            TransactionStatus.valueOf(status)
        } catch (e: Exception) {
            TransactionStatus.UNKNOWN
        }

        val mode = paymentMode?.let {
            try {
                ParsedPaymentMode.valueOf(it)
            } catch (e: Exception) {
                null
            }
        }

        val evidence = settlementEvidence?.let {
            try {
                SettlementEvidence.valueOf(it)
            } catch (_: Exception) {
                SettlementEvidence.INSUFFICIENT_EVIDENCE
            }
        } ?: SettlementEvidence.INSUFFICIENT_EVIDENCE

        val raw = NotificationPayload(
            title = "",
            text = "",
            postTimestamp = postTimestamp,
            sourcePackage = sourcePackage
        )

        return ParsedTransaction(
            direction = dir,
            amountInPaise = amt,
            currency = currency,
            partyName = partyName,
            paymentMode = mode,
            referenceId = dedupToken,
            timestamp = postTimestamp,
            status = stat,
            sourceApp = sourcePackage,
            rawPayload = raw,
            ruleIdentifier = ruleIdentifier ?: "STORED",
            settlementEvidence = evidence
        )
    }
}
