package com.ledgerly.android.core.notification

import com.ledgerly.android.core.parser.NotificationNormalizationEngine
import com.ledgerly.android.core.parser.model.AmbiguityReason
import com.ledgerly.android.core.parser.model.CandidateTransaction
import com.ledgerly.android.core.parser.model.NotificationPayload
import com.ledgerly.android.core.parser.model.ParsedTransaction
import com.ledgerly.android.core.parser.model.ParserResult
import com.ledgerly.android.core.parser.model.TransactionStatus
import com.ledgerly.android.core.parser.sms.BankSmsContext
import com.ledgerly.android.core.parser.sms.BankSmsGrammarRegistry
import com.ledgerly.android.core.parser.sms.BankSmsParseResult
import com.ledgerly.android.core.parser.sms.NonSettledKind
import com.ledgerly.android.domain.repository.NotificationInboxRepository
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Coordinates safe, offline ingestion of captured notifications into the Notification Inbox.
 *
 * Responsibilities:
 * 1. Enforce source application package allowlist filtering.
 * 2. Suppress repeated OS notification deliveries without suppressing distinct transactions.
 * 3. Invoke the deterministic [NotificationNormalizationEngine].
 * 4. Discard non-transactional outcomes without database persistence.
 * 5. Stage eligible results in [NotificationInboxRepository] (which applies redaction and
 *    financial duplicate detection; never writes to the authoritative ledger).
 *
 * Privacy invariant: Never logs raw notification content, OTPs, PINs, or account/card details.
 */
@Singleton
class NotificationCaptureCoordinator @Inject constructor(
    private val sourceFilter: NotificationSourceFilter,
    private val deliveryDeduplicator: NotificationDeliveryDeduplicator,
    private val normalizationEngine: NotificationNormalizationEngine,
    private val inboxRepository: NotificationInboxRepository,
    private val bankSmsGrammarRegistry: BankSmsGrammarRegistry
) {

    constructor(
        sourceFilter: NotificationSourceFilter,
        deliveryDeduplicator: NotificationDeliveryDeduplicator,
        normalizationEngine: NotificationNormalizationEngine,
        inboxRepository: NotificationInboxRepository
    ) : this(
        sourceFilter = sourceFilter,
        deliveryDeduplicator = deliveryDeduplicator,
        normalizationEngine = normalizationEngine,
        inboxRepository = inboxRepository,
        bankSmsGrammarRegistry = BankSmsGrammarRegistry()
    )

    /**
     * Evaluates an extracted [NotificationPayload] and stages eligible results in the inbox.
     *
     * @return The inserted/matched inbox row ID if staged, or `null` if ignored, non-transactional,
     *         suppressed as a repeated delivery, or if storage was safely skipped on error.
     */
    suspend fun processNotification(
        deliveryKey: String?,
        payload: NotificationPayload
    ): Long? {
        if (!sourceFilter.isSupported(payload.sourcePackage)) {
            return null
        }

        return ingestValidatedPayload(deliveryKey, payload)
    }

    /**
     * Evaluates a [NotificationPayload] produced from an allowlisted bank SMS sender
     * and stages eligible results in the inbox using the exact same normalization,
     * privacy-discard, deduplication, and confirmation pipeline as app notifications.
     */
    suspend fun processVerifiedSms(
        deliveryKey: String?,
        payload: NotificationPayload,
        bankContext: BankSmsContext? = null
    ): Long? {
        val source = payload.sourcePackage ?: return null
        if (!source.startsWith("sms:bank:")) {
            return null
        }

        if (bankContext != null) {
            if (payload.title.isBlank() && payload.text.isBlank()) {
                return null
            }
            if (!deliveryDeduplicator.shouldProcess(deliveryKey, payload)) {
                return null
            }
            return try {
                val parserResult = when (val smsResult = bankSmsGrammarRegistry.parse(payload.text, bankContext)) {
                    is BankSmsParseResult.NonTransactional,
                    BankSmsParseResult.Unrecognized -> return null

                    is BankSmsParseResult.NonSettled -> {
                        val mappedReason = when (smsResult.kind) {
                            NonSettledKind.FAILED -> AmbiguityReason.FAILED_TRANSACTION
                            NonSettledKind.PENDING -> AmbiguityReason.PENDING_TRANSACTION
                            NonSettledKind.REVERSAL_OR_REFUND -> AmbiguityReason.REVERSAL_OR_REFUND
                        }
                        val candidates = if (smsResult.direction != null || smsResult.amountMinorUnits != null) {
                            listOf(
                                CandidateTransaction(
                                    possibleDirection = smsResult.direction,
                                    possibleAmountInPaise = smsResult.amountMinorUnits,
                                    candidateReference = null
                                )
                            )
                        } else {
                            emptyList()
                        }
                        ParserResult.Ambiguous(
                            reason = mappedReason,
                            rawPayload = payload,
                            extractedCandidates = candidates,
                            explanation = "Non-settled bank SMS (${smsResult.kind.name}): ${smsResult.reason}"
                        )
                    }

                    is BankSmsParseResult.Ambiguous -> ParserResult.Ambiguous(
                        reason = if (smsResult.reason.contains("CONTRADICTORY", ignoreCase = true) ||
                            smsResult.reason.contains("COMBINED", ignoreCase = true)
                        ) {
                            AmbiguityReason.CONTRADICTORY_DIRECTION_KEYWORDS
                        } else {
                            AmbiguityReason.SUSPICIOUS_WORD_ORDER
                        },
                        rawPayload = payload,
                        explanation = "Ambiguous bank SMS: ${smsResult.reason}"
                    )

                    is BankSmsParseResult.Transaction -> {
                        val candidate = smsResult.candidate
                        val explanationNote = if (candidate.transactionDate != null && candidate.transactionTime == null) {
                            "Parsed by ${candidate.grammarId} (bank date: ${candidate.transactionDate}, time not stated)"
                        } else {
                            "Parsed by ${candidate.grammarId}"
                        }
                        ParserResult.Success(
                            transaction = ParsedTransaction(
                                direction = candidate.direction,
                                amountInPaise = candidate.amountMinorUnits,
                                currency = candidate.currencyCode,
                                partyName = candidate.counterparty,
                                paymentMode = candidate.paymentChannel?.toParsedPaymentMode(),
                                referenceId = candidate.referenceId,
                                // Use explicit bank date+time when present; otherwise retain receipt time
                                // without inventing midnight (00:00).
                                timestamp = candidate.transactionTimestampMillis
                                    ?: candidate.receiptTimestampMillis,
                                status = TransactionStatus.SUCCESS,
                                sourceApp = bankContext.sourceId,
                                rawPayload = payload,
                                ruleIdentifier = candidate.grammarId,
                                settlementEvidence = candidate.settlementEvidence
                            ),
                            explanation = explanationNote
                        )
                    }
                }
                inboxRepository.recordParserResult(parserResult)
            } catch (_: Exception) {
                null
            }
        }

        return ingestValidatedPayload(deliveryKey, payload)
    }

    private suspend fun ingestValidatedPayload(
        deliveryKey: String?,
        payload: NotificationPayload
    ): Long? {
        if (payload.title.isBlank() && payload.text.isBlank()) {
            return null
        }

        if (!deliveryDeduplicator.shouldProcess(deliveryKey, payload)) {
            return null
        }

        return try {
            val parserResult = normalizationEngine.parse(payload)
            if (parserResult is ParserResult.NonTransactional ||
                parserResult is ParserResult.Unrecognized
            ) {
                // Privacy invariant: Non-transactional and unrecognized messages are never persisted
                return null
            }
            inboxRepository.recordParserResult(parserResult)
        } catch (_: Exception) {
            // Fail-safe: never crash the listener or receiver if DB or dependencies fail
            null
        }
    }
}
