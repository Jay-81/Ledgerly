package com.ledgerly.android.data.backup

import androidx.room.withTransaction
import com.ledgerly.android.BuildConfig
import com.ledgerly.android.core.backup.BackupCryptoException
import com.ledgerly.android.core.backup.BackupCryptoManager
import com.ledgerly.android.core.backup.BackupFormat
import com.ledgerly.android.core.backup.BackupNotificationInboxItem
import com.ledgerly.android.core.backup.BackupPayload
import com.ledgerly.android.core.backup.BackupPreferences
import com.ledgerly.android.core.backup.BackupSerializationException
import com.ledgerly.android.core.backup.BackupSerializer
import com.ledgerly.android.core.backup.BackupTransaction
import com.ledgerly.android.core.database.AppDatabase
import com.ledgerly.android.core.database.dao.NotificationInboxDao
import com.ledgerly.android.core.database.dao.TransactionDao
import com.ledgerly.android.core.database.entity.NotificationInboxEntity
import com.ledgerly.android.core.database.entity.TransactionEntity
import com.ledgerly.android.domain.model.AppThemeMode
import com.ledgerly.android.domain.repository.BackupExportResult
import com.ledgerly.android.domain.repository.BackupFailureReason
import com.ledgerly.android.domain.repository.BackupRepository
import com.ledgerly.android.domain.repository.BackupRestoreResult
import com.ledgerly.android.domain.repository.RestoreMode
import com.ledgerly.android.domain.repository.UserPreferencesRepository
import kotlinx.coroutines.flow.first
import java.util.Arrays
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class BackupRepositoryImpl @Inject constructor(
    private val appDatabase: AppDatabase,
    private val transactionDao: TransactionDao,
    private val notificationInboxDao: NotificationInboxDao,
    private val userPreferencesRepository: UserPreferencesRepository,
    private val cryptoManager: BackupCryptoManager,
    private val serializer: BackupSerializer
) : BackupRepository {

    override suspend fun createEncryptedBackup(password: CharArray): BackupExportResult {
        if (password.isEmpty()) {
            return BackupExportResult.Failure(BackupFailureReason.EMPTY_PASSWORD)
        }
        if (password.size < BackupFormat.MIN_PASSWORD_LENGTH) {
            Arrays.fill(password, '\u0000')
            return BackupExportResult.Failure(BackupFailureReason.PASSWORD_TOO_SHORT)
        }

        return try {
            val transactions = transactionDao.getAllTransactionsSnapshot().map { it.toBackup() }
            val inboxItems = notificationInboxDao.getAllInboxItemsSnapshot().map { it.toBackup() }
            val preferences = BackupPreferences(
                selectedLanguage = userPreferencesRepository.selectedLanguage.first(),
                onboardingCompleted = userPreferencesRepository.isOnboardingCompleted.first(),
                bankSmsCaptureEnabled = userPreferencesRepository.isBankSmsCaptureEnabled.first(),
                themeMode = userPreferencesRepository.themeMode.first().name
            )

            val payload = BackupPayload(
                formatVersion = BackupFormat.CURRENT_FORMAT_VERSION,
                schemaVersion = BackupFormat.SUPPORTED_DB_SCHEMA_VERSION,
                exportedAtEpochMs = System.currentTimeMillis(),
                appVersionName = BuildConfig.VERSION_NAME,
                preferences = preferences,
                transactions = transactions,
                notificationInbox = inboxItems
            )

            val plaintext = serializer.serialize(payload)
            val encrypted = cryptoManager.encrypt(plaintext, password)
            BackupExportResult.Success(
                encryptedBytes = encrypted,
                transactionCount = transactions.size,
                inboxCount = inboxItems.size
            )
        } catch (e: BackupCryptoException.EmptyPassword) {
            BackupExportResult.Failure(BackupFailureReason.EMPTY_PASSWORD)
        } catch (e: Exception) {
            BackupExportResult.Failure(BackupFailureReason.INVALID_OR_CORRUPTED_FILE)
        } finally {
            Arrays.fill(password, '\u0000')
        }
    }

    override suspend fun restoreEncryptedBackup(
        encryptedBytes: ByteArray,
        password: CharArray,
        mode: RestoreMode
    ): BackupRestoreResult {
        if (password.isEmpty()) {
            return BackupRestoreResult.Failure(BackupFailureReason.EMPTY_PASSWORD)
        }

        val payload: BackupPayload = try {
            val plaintext = cryptoManager.decrypt(encryptedBytes, password)
            serializer.deserialize(plaintext)
        } catch (e: BackupCryptoException.EmptyPassword) {
            return BackupRestoreResult.Failure(BackupFailureReason.EMPTY_PASSWORD)
        } catch (e: BackupCryptoException.UnsupportedVersion) {
            return BackupRestoreResult.Failure(BackupFailureReason.INCOMPATIBLE_VERSION)
        } catch (e: BackupCryptoException.AuthenticationFailed) {
            return BackupRestoreResult.Failure(BackupFailureReason.WRONG_PASSWORD_OR_TAMPERED)
        } catch (e: BackupCryptoException.InvalidFormat) {
            return BackupRestoreResult.Failure(BackupFailureReason.INVALID_OR_CORRUPTED_FILE)
        } catch (e: BackupSerializationException) {
            val reason = if (e.message?.contains("version", ignoreCase = true) == true) {
                BackupFailureReason.INCOMPATIBLE_VERSION
            } else {
                BackupFailureReason.INVALID_OR_CORRUPTED_FILE
            }
            return BackupRestoreResult.Failure(reason)
        } finally {
            Arrays.fill(password, '\u0000')
        }

        var restoredTransactions = 0
        var skippedDuplicateTransactions = 0
        var restoredInboxItems = 0
        var skippedDuplicateInboxItems = 0

        try {
            appDatabase.withTransaction {
                when (mode) {
                    RestoreMode.REPLACE -> {
                        notificationInboxDao.deleteAllInboxItems()
                        transactionDao.deleteAllTransactions()

                        payload.transactions.forEach { tx ->
                            transactionDao.insertTransactionAbortOnConflict(tx.toEntity(tx.id))
                            restoredTransactions++
                        }
                        payload.notificationInbox.forEach { item ->
                            notificationInboxDao.insertInboxItemAbortOnConflict(
                                item.toEntity(item.id, item.associatedTransactionId)
                            )
                            restoredInboxItems++
                        }
                    }

                    RestoreMode.MERGE -> {
                        val existingTransactions = transactionDao.getAllTransactionsSnapshot()
                        val existingInbox = notificationInboxDao.getAllInboxItemsSnapshot()

                        val usedTxIds = existingTransactions.map { it.id }.toMutableSet()
                        val existingTxBySignature = existingTransactions.associateBy { it.signature() }.toMutableMap()
                        val txIdMap = mutableMapOf<Long, Long>()

                        for (backupTx in payload.transactions) {
                            val sig = backupTx.signature()
                            val existingMatch = existingTxBySignature[sig]
                            if (existingMatch != null) {
                                // Preserve old-ID-to-existing-ID mapping even when skipped as duplicate.
                                txIdMap[backupTx.id] = existingMatch.id
                                skippedDuplicateTransactions++
                            } else {
                                val targetId = if (backupTx.id > 0L && backupTx.id !in usedTxIds) backupTx.id else 0L
                                val insertedId = transactionDao.insertTransactionAbortOnConflict(
                                    backupTx.toEntity(targetId)
                                )
                                usedTxIds.add(insertedId)
                                val insertedEntity = backupTx.toEntity(insertedId)
                                existingTxBySignature[sig] = insertedEntity
                                txIdMap[backupTx.id] = insertedId
                                restoredTransactions++
                            }
                        }

                        val usedInboxIds = existingInbox.map { it.id }.toMutableSet()
                        val existingDedupTokens = existingInbox.mapNotNull { it.dedupToken }.toMutableSet()
                        val existingInboxSignatures = existingInbox.map { it.signature() }.toMutableSet()

                        for (backupItem in payload.notificationInbox) {
                            val token = backupItem.dedupToken
                            val sig = backupItem.signature()
                            val isDuplicate = (token != null && token in existingDedupTokens) ||
                                (sig in existingInboxSignatures)

                            if (isDuplicate) {
                                skippedDuplicateInboxItems++
                                continue
                            }

                            val remappedAssociatedTxId = backupItem.associatedTransactionId?.let { oldAssocId ->
                                txIdMap[oldAssocId] ?: oldAssocId.takeIf { it in usedTxIds }
                            }
                            val targetId = if (backupItem.id > 0L && backupItem.id !in usedInboxIds) {
                                backupItem.id
                            } else {
                                0L
                            }
                            val insertedId = notificationInboxDao.insertInboxItemAbortOnConflict(
                                backupItem.toEntity(targetId, remappedAssociatedTxId)
                            )
                            usedInboxIds.add(insertedId)
                            if (token != null) existingDedupTokens.add(token)
                            existingInboxSignatures.add(sig)
                            restoredInboxItems++
                        }
                    }
                }
            }
        } catch (e: Exception) {
            return BackupRestoreResult.Failure(BackupFailureReason.DATABASE_RESTORE_FAILED)
        }

        val previousPrefs = try {
            BackupPreferences(
                selectedLanguage = userPreferencesRepository.selectedLanguage.first(),
                onboardingCompleted = userPreferencesRepository.isOnboardingCompleted.first(),
                bankSmsCaptureEnabled = userPreferencesRepository.isBankSmsCaptureEnabled.first(),
                themeMode = userPreferencesRepository.themeMode.first().name
            )
        } catch (e: Exception) {
            return BackupRestoreResult.Failure(BackupFailureReason.PREFERENCES_RESTORE_FAILED)
        }

        return try {
            userPreferencesRepository.setLanguage(payload.preferences.selectedLanguage)
            userPreferencesRepository.setOnboardingCompleted(payload.preferences.onboardingCompleted)
            userPreferencesRepository.setThemeMode(AppThemeMode.fromStored(payload.preferences.themeMode))
            if (BuildConfig.SMS_CAPTURE_SUPPORTED) {
                userPreferencesRepository.setBankSmsCaptureEnabled(payload.preferences.bankSmsCaptureEnabled)
            }
            BackupRestoreResult.Success(
                restoredTransactions = restoredTransactions,
                skippedDuplicateTransactions = skippedDuplicateTransactions,
                restoredInboxItems = restoredInboxItems,
                skippedDuplicateInboxItems = skippedDuplicateInboxItems
            )
        } catch (e: Exception) {
            runCatching {
                userPreferencesRepository.setLanguage(previousPrefs.selectedLanguage)
                userPreferencesRepository.setOnboardingCompleted(previousPrefs.onboardingCompleted)
                userPreferencesRepository.setThemeMode(AppThemeMode.fromStored(previousPrefs.themeMode))
                if (BuildConfig.SMS_CAPTURE_SUPPORTED) {
                    userPreferencesRepository.setBankSmsCaptureEnabled(previousPrefs.bankSmsCaptureEnabled)
                }
            }
            BackupRestoreResult.Failure(BackupFailureReason.PREFERENCES_RESTORE_FAILED)
        }
    }

    private data class TxSignature(
        val timestamp: Long,
        val amountInPaise: Long,
        val type: String,
        val paymentMode: String,
        val partyName: String,
        val note: String
    )

    private data class InboxSignature(
        val postTimestamp: Long,
        val amountInPaise: Long?,
        val direction: String?,
        val sourcePackage: String?
    )

    private fun TransactionEntity.signature() = TxSignature(
        timestamp = timestamp,
        amountInPaise = amountInPaise,
        type = type,
        paymentMode = paymentMode,
        partyName = partyName,
        note = note
    )

    private fun BackupTransaction.signature() = TxSignature(
        timestamp = timestamp,
        amountInPaise = amountInPaise,
        type = type,
        paymentMode = paymentMode,
        partyName = partyName,
        note = note
    )

    private fun NotificationInboxEntity.signature() = InboxSignature(
        postTimestamp = postTimestamp,
        amountInPaise = amountInPaise,
        direction = direction,
        sourcePackage = sourcePackage
    )

    private fun BackupNotificationInboxItem.signature() = InboxSignature(
        postTimestamp = postTimestamp,
        amountInPaise = amountInPaise,
        direction = direction,
        sourcePackage = sourcePackage
    )

    private fun TransactionEntity.toBackup() = BackupTransaction(
        id = id,
        amountInPaise = amountInPaise,
        type = type,
        paymentMode = paymentMode,
        partyName = partyName,
        note = note,
        timestamp = timestamp,
        syncStatus = syncStatus
    )

    private fun BackupTransaction.toEntity(targetId: Long) = TransactionEntity(
        id = targetId,
        amountInPaise = amountInPaise,
        type = type,
        paymentMode = paymentMode,
        partyName = partyName,
        note = note,
        timestamp = timestamp,
        syncStatus = syncStatus
    )

    private fun NotificationInboxEntity.toBackup() = BackupNotificationInboxItem(
        id = id,
        postTimestamp = postTimestamp,
        sourcePackage = sourcePackage,
        direction = direction,
        amountInPaise = amountInPaise,
        currency = currency,
        partyName = partyName,
        paymentMode = paymentMode,
        dedupToken = dedupToken,
        status = status,
        parseResultType = parseResultType,
        reviewStatus = reviewStatus,
        associatedTransactionId = associatedTransactionId,
        ruleIdentifier = ruleIdentifier,
        settlementEvidence = settlementEvidence,
        explanation = explanation,
        createdAt = createdAt
    )

    private fun BackupNotificationInboxItem.toEntity(
        targetId: Long,
        remappedTransactionId: Long?
    ) = NotificationInboxEntity(
        id = targetId,
        postTimestamp = postTimestamp,
        sourcePackage = sourcePackage,
        direction = direction,
        amountInPaise = amountInPaise,
        currency = currency,
        partyName = partyName,
        paymentMode = paymentMode,
        dedupToken = dedupToken,
        status = status,
        parseResultType = parseResultType,
        reviewStatus = reviewStatus,
        associatedTransactionId = remappedTransactionId,
        ruleIdentifier = ruleIdentifier,
        settlementEvidence = settlementEvidence,
        explanation = explanation,
        createdAt = createdAt
    )
}
