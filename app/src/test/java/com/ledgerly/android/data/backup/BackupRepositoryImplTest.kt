package com.ledgerly.android.data.backup

import androidx.room.withTransaction
import com.google.common.truth.Truth.assertThat
import com.ledgerly.android.core.backup.BackupCryptoManager
import com.ledgerly.android.core.backup.BackupFormat
import com.ledgerly.android.core.backup.BackupSerializer
import com.ledgerly.android.core.database.AppDatabase
import com.ledgerly.android.core.database.dao.NotificationInboxDao
import com.ledgerly.android.core.database.dao.TransactionDao
import com.ledgerly.android.core.database.entity.NotificationInboxEntity
import com.ledgerly.android.core.database.entity.TransactionEntity
import com.ledgerly.android.domain.model.AppThemeMode
import com.ledgerly.android.domain.repository.BackupExportResult
import com.ledgerly.android.domain.repository.BackupFailureReason
import com.ledgerly.android.domain.repository.BackupRestoreResult
import com.ledgerly.android.domain.repository.RestoreMode
import com.ledgerly.android.domain.repository.UserPreferencesRepository
import io.mockk.coEvery
import io.mockk.mockk
import io.mockk.mockkStatic
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Test
import java.sql.Connection
import java.sql.DriverManager
import java.sql.Statement

class BackupRepositoryImplTest {

    private lateinit var connection: Connection
    private lateinit var database: AppDatabase
    private lateinit var transactionDao: InMemorySqliteTransactionDao
    private lateinit var inboxDao: InMemorySqliteInboxDao
    private lateinit var prefsRepo: FakeUserPreferencesRepository
    private lateinit var repository: BackupRepositoryImpl

    @Before
    fun setup() {
        connection = DriverManager.getConnection("jdbc:sqlite::memory:")
        connection.createStatement().use { stmt ->
            stmt.execute("PRAGMA foreign_keys = ON;")
            stmt.execute(
                """
                CREATE TABLE `transactions` (
                    `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                    `amount_in_paise` INTEGER NOT NULL,
                    `type` TEXT NOT NULL,
                    `payment_mode` TEXT NOT NULL,
                    `party_name` TEXT NOT NULL,
                    `note` TEXT NOT NULL,
                    `timestamp` INTEGER NOT NULL,
                    `sync_status` TEXT NOT NULL
                )
                """.trimIndent()
            )
            stmt.execute(
                """
                CREATE TABLE `notification_inbox` (
                    `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                    `post_timestamp` INTEGER NOT NULL,
                    `source_package` TEXT,
                    `direction` TEXT,
                    `amount_in_paise` INTEGER,
                    `currency` TEXT NOT NULL,
                    `party_name` TEXT,
                    `payment_mode` TEXT,
                    `dedup_token` TEXT,
                    `status` TEXT NOT NULL,
                    `parse_result_type` TEXT NOT NULL,
                    `review_status` TEXT NOT NULL,
                    `associated_transaction_id` INTEGER,
                    `rule_identifier` TEXT,
                    `settlement_evidence` TEXT,
                    `explanation` TEXT NOT NULL,
                    `created_at` INTEGER NOT NULL,
                    FOREIGN KEY(`associated_transaction_id`) REFERENCES `transactions`(`id`) ON UPDATE NO ACTION ON DELETE SET NULL
                )
                """.trimIndent()
            )
        }

        transactionDao = InMemorySqliteTransactionDao(connection)
        inboxDao = InMemorySqliteInboxDao(connection)
        prefsRepo = FakeUserPreferencesRepository()

        database = mockk(relaxed = true)
        mockkStatic("androidx.room.RoomDatabaseKt")
        coEvery { database.withTransaction(any<suspend () -> Any>()) } coAnswers {
            val block = secondArg<suspend () -> Any>()
            connection.autoCommit = false
            try {
                val res = block.invoke()
                connection.commit()
                res
            } catch (t: Throwable) {
                runCatching { connection.rollback() }
                throw t
            } finally {
                runCatching { connection.autoCommit = true }
            }
        }

        repository = BackupRepositoryImpl(
            appDatabase = database,
            transactionDao = transactionDao,
            notificationInboxDao = inboxDao,
            userPreferencesRepository = prefsRepo,
            cryptoManager = BackupCryptoManager(),
            serializer = BackupSerializer()
        )
    }

    @After
    fun teardown() {
        connection.close()
    }

    @Test
    fun mergeRestore_preservesOldIdToExistingIdMappingForSkippedDuplicatesAndFkIntegrity() = runBlocking {
        // Backup created with tx id=10 and inbox item id=5 referencing associated_transaction_id=10
        val backupTxId = transactionDao.insertTransactionAbortOnConflict(
            TransactionEntity(
                id = 10L,
                amountInPaise = 75_000L,
                type = "CREDIT",
                paymentMode = "UPI",
                partyName = "Raja",
                note = "milk",
                timestamp = 1_797_800_000_000L
            )
        )
        inboxDao.insertInboxItemAbortOnConflict(
            NotificationInboxEntity(
                id = 5L,
                postTimestamp = 1_797_800_000_000L,
                sourcePackage = "sms:bank:indian_bank",
                direction = "CREDIT",
                amountInPaise = 75_000L,
                partyName = "Raja",
                paymentMode = "UPI",
                dedupToken = "tok-10",
                status = "SUCCESS",
                parseResultType = "SUCCESS",
                reviewStatus = "CONFIRMED",
                associatedTransactionId = backupTxId,
                explanation = "Settled"
            )
        )

        val export = repository.createEncryptedBackup("pass1234".toCharArray()) as BackupExportResult.Success

        // Wipe and re-insert the SAME transaction under a DIFFERENT local id=99, without the inbox item
        inboxDao.deleteAllInboxItems()
        transactionDao.deleteAllTransactions()
        val localTxId = transactionDao.insertTransactionAbortOnConflict(
            TransactionEntity(
                id = 99L,
                amountInPaise = 75_000L,
                type = "CREDIT",
                paymentMode = "UPI",
                partyName = "Raja",
                note = "milk",
                timestamp = 1_797_800_000_000L
            )
        )
        assertThat(localTxId).isEqualTo(99L)

        val restore = repository.restoreEncryptedBackup(
            export.encryptedBytes,
            "pass1234".toCharArray(),
            RestoreMode.MERGE
        ) as BackupRestoreResult.Success

        assertThat(restore.restoredTransactions).isEqualTo(0)
        assertThat(restore.skippedDuplicateTransactions).isEqualTo(1)
        assertThat(restore.restoredInboxItems).isEqualTo(1)

        val restoredInbox = inboxDao.getAllInboxItemsSnapshot().single()
        assertThat(restoredInbox.associatedTransactionId).isEqualTo(99L)
    }

    @Test
    fun mergeRestore_withIdCollisionOnDifferentTransaction_remapsIdAndPreservesTimestamp() = runBlocking {
        transactionDao.insertTransactionAbortOnConflict(
            TransactionEntity(
                id = 1L,
                amountInPaise = 50_000L,
                type = "CREDIT",
                paymentMode = "CASH",
                partyName = "BackupCustomer",
                note = "rice",
                timestamp = 1_700_000_000_000L
            )
        )
        val export = repository.createEncryptedBackup("pass1234".toCharArray()) as BackupExportResult.Success

        // Local DB has a DIFFERENT transaction at id=1
        transactionDao.deleteAllTransactions()
        transactionDao.insertTransactionAbortOnConflict(
            TransactionEntity(
                id = 1L,
                amountInPaise = 10_000L,
                type = "DEBIT",
                paymentMode = "CASH",
                partyName = "LocalSupplier",
                note = "tea",
                timestamp = 1_750_000_000_000L
            )
        )

        val restore = repository.restoreEncryptedBackup(
            export.encryptedBytes,
            "pass1234".toCharArray(),
            RestoreMode.MERGE
        ) as BackupRestoreResult.Success

        assertThat(restore.restoredTransactions).isEqualTo(1)
        val all = transactionDao.getAllTransactionsSnapshot()
        assertThat(all).hasSize(2)
        assertThat(all.any { it.partyName == "LocalSupplier" && it.id == 1L }).isTrue()
        assertThat(all.any { it.partyName == "BackupCustomer" && it.timestamp == 1_700_000_000_000L && it.id != 1L }).isTrue()
    }

    @Test
    fun replaceRestore_invalidOrWrongPassword_neverDeletesExistingData() = runBlocking {
        transactionDao.insertTransactionAbortOnConflict(
            TransactionEntity(
                id = 1L,
                amountInPaise = 25_000L,
                type = "CREDIT",
                paymentMode = "CASH",
                partyName = "ExistingMerchant",
                note = "keep-me",
                timestamp = 1_797_800_000_000L
            )
        )
        val export = repository.createEncryptedBackup("pass1234".toCharArray()) as BackupExportResult.Success

        val wrongPass = repository.restoreEncryptedBackup(
            export.encryptedBytes,
            "wrongpass".toCharArray(),
            RestoreMode.REPLACE
        )
        assertThat(wrongPass).isEqualTo(
            BackupRestoreResult.Failure(BackupFailureReason.WRONG_PASSWORD_OR_TAMPERED)
        )
        assertThat(transactionDao.getAllTransactionsSnapshot()).hasSize(1)

        val badFile = repository.restoreEncryptedBackup(
            "corrupted".toByteArray(),
            "pass1234".toCharArray(),
            RestoreMode.REPLACE
        )
        assertThat(badFile).isEqualTo(
            BackupRestoreResult.Failure(BackupFailureReason.INVALID_OR_CORRUPTED_FILE)
        )
        assertThat(transactionDao.getAllTransactionsSnapshot()).hasSize(1)
    }

    @Test
    fun replaceRestore_midTransactionFailure_rollsBackAndPreservesExistingData() = runBlocking {
        transactionDao.insertTransactionAbortOnConflict(
            TransactionEntity(
                id = 1L,
                amountInPaise = 90_000L,
                type = "CREDIT",
                paymentMode = "CASH",
                partyName = "OriginalData",
                note = "must-survive",
                timestamp = 1_797_800_000_000L
            )
        )
        val export = repository.createEncryptedBackup("pass1234".toCharArray()) as BackupExportResult.Success

        // Inject a failing inbox DAO inside a new repo instance
        val failingInboxDao = object : NotificationInboxDao by inboxDao {
            override suspend fun insertInboxItemAbortOnConflict(item: NotificationInboxEntity): Long {
                throw IllegalStateException("Simulated disk write failure")
            }
        }
        // Add an inbox item so insertInboxItemAbortOnConflict is triggered
        inboxDao.insertInboxItemAbortOnConflict(
            NotificationInboxEntity(
                id = 1L,
                postTimestamp = 1_797_800_000_000L,
                sourcePackage = "pkg",
                direction = "CREDIT",
                amountInPaise = 90_000L,
                partyName = "OriginalData",
                paymentMode = "UPI",
                status = "SUCCESS",
                parseResultType = "SUCCESS",
                reviewStatus = "CONFIRMED",
                associatedTransactionId = 1L,
                explanation = "Settled"
            )
        )
        val exportWithInbox = repository.createEncryptedBackup("pass1234".toCharArray()) as BackupExportResult.Success

        val failingRepo = BackupRepositoryImpl(
            appDatabase = database,
            transactionDao = transactionDao,
            notificationInboxDao = failingInboxDao,
            userPreferencesRepository = prefsRepo,
            cryptoManager = BackupCryptoManager(),
            serializer = BackupSerializer()
        )

        val result = failingRepo.restoreEncryptedBackup(
            exportWithInbox.encryptedBytes,
            "pass1234".toCharArray(),
            RestoreMode.REPLACE
        )
        assertThat(result).isEqualTo(
            BackupRestoreResult.Failure(BackupFailureReason.DATABASE_RESTORE_FAILED)
        )

        // Original transaction & inbox item must still exist due to SQLite rollback
        val survivingTx = transactionDao.getAllTransactionsSnapshot()
        assertThat(survivingTx).hasSize(1)
        assertThat(survivingTx.single().partyName).isEqualTo("OriginalData")
        assertThat(inboxDao.getAllInboxItemsSnapshot()).hasSize(1)
    }

    @Test
    fun preferencesRestoreFailure_doesNotReportSuccess() = runBlocking {
        transactionDao.insertTransactionAbortOnConflict(
            TransactionEntity(
                id = 1L,
                amountInPaise = 10_000L,
                type = "CREDIT",
                paymentMode = "CASH",
                partyName = "Test",
                note = "n",
                timestamp = 1_797_800_000_000L
            )
        )
        val export = repository.createEncryptedBackup("pass1234".toCharArray()) as BackupExportResult.Success
        prefsRepo.failOnSet = true

        val result = repository.restoreEncryptedBackup(
            export.encryptedBytes,
            "pass1234".toCharArray(),
            RestoreMode.MERGE
        )
        assertThat(result).isEqualTo(
            BackupRestoreResult.Failure(BackupFailureReason.PREFERENCES_RESTORE_FAILED)
        )
    }

    @Test
    fun stressTest_2500MultilingualTransactionsWithLargeNotes_roundTripAndMerge() = runBlocking {
        for (i in 1..2500) {
            transactionDao.insertTransactionAbortOnConflict(
                TransactionEntity(
                    id = i.toLong(),
                    amountInPaise = (i * 100L),
                    type = if (i % 2 == 0) "CREDIT" else "DEBIT",
                    paymentMode = when (i % 3) {
                        0 -> "CASH"
                        1 -> "UPI"
                        else -> "BANK"
                    },
                    partyName = "व्यापारी-$i-தமிழ்-తెలుగు",
                    note = "Large note #$i — ಕನ್ನಡ മലയാളം ".repeat(10),
                    timestamp = 1_790_000_000_000L + i * 60_000L
                )
            )
        }

        val export = repository.createEncryptedBackup("stress-pass-99".toCharArray()) as BackupExportResult.Success
        assertThat(export.transactionCount).isEqualTo(2500)
        assertThat(export.encryptedBytes.size).isLessThan(BackupFormat.MAX_BACKUP_FILE_BYTES)

        // Merge back onto same DB -> all 2500 skipped as duplicates
        val mergeResult = repository.restoreEncryptedBackup(
            export.encryptedBytes,
            "stress-pass-99".toCharArray(),
            RestoreMode.MERGE
        ) as BackupRestoreResult.Success
        assertThat(mergeResult.restoredTransactions).isEqualTo(0)
        assertThat(mergeResult.skippedDuplicateTransactions).isEqualTo(2500)

        // Replace onto clean DB -> all 2500 restored with exact IDs and timestamps
        transactionDao.deleteAllTransactions()
        val replaceResult = repository.restoreEncryptedBackup(
            export.encryptedBytes,
            "stress-pass-99".toCharArray(),
            RestoreMode.REPLACE
        ) as BackupRestoreResult.Success
        assertThat(replaceResult.restoredTransactions).isEqualTo(2500)
        assertThat(transactionDao.getAllTransactionsSnapshot()).hasSize(2500)
    }

    private class FakeUserPreferencesRepository : UserPreferencesRepository {
        private val lang = MutableStateFlow("en")
        private val onboarded = MutableStateFlow(true)
        private val sms = MutableStateFlow(false)
        private val theme = MutableStateFlow(AppThemeMode.SYSTEM)
        var failOnSet = false

        override val selectedLanguage: Flow<String> = lang
        override val isOnboardingCompleted: Flow<Boolean> = onboarded
        override val isBankSmsCaptureEnabled: Flow<Boolean> = sms
        override val themeMode: Flow<AppThemeMode> = theme

        override suspend fun setLanguage(languageCode: String) {
            if (failOnSet) throw IllegalStateException("DataStore write error")
            lang.value = languageCode
        }

        override suspend fun setOnboardingCompleted(completed: Boolean) {
            if (failOnSet) throw IllegalStateException("DataStore write error")
            onboarded.value = completed
        }

        override suspend fun setBankSmsCaptureEnabled(enabled: Boolean) {
            if (failOnSet) throw IllegalStateException("DataStore write error")
            sms.value = enabled
        }

        override suspend fun setThemeMode(mode: AppThemeMode) {
            if (failOnSet) throw IllegalStateException("DataStore write error")
            theme.value = mode
        }
    }

    private class InMemorySqliteTransactionDao(private val connection: Connection) : TransactionDao {
        override fun getAllTransactions(): Flow<List<TransactionEntity>> = throw UnsupportedOperationException()
        override fun getTransactionsInRange(startInclusiveMs: Long, endExclusiveMs: Long): Flow<List<TransactionEntity>> = throw UnsupportedOperationException()
        override fun getTotalCreditPaise(): Flow<Long?> = throw UnsupportedOperationException()
        override fun getTotalDebitPaise(): Flow<Long?> = throw UnsupportedOperationException()
        override suspend fun insertTransaction(transaction: TransactionEntity): Long = insertTransactionAbortOnConflict(transaction)
        override suspend fun updateTransaction(transaction: TransactionEntity) = throw UnsupportedOperationException()
        override suspend fun deleteTransaction(transaction: TransactionEntity) = throw UnsupportedOperationException()

        override suspend fun getAllTransactionsSnapshot(): List<TransactionEntity> {
            val list = mutableListOf<TransactionEntity>()
            connection.createStatement().use { stmt ->
                stmt.executeQuery("SELECT id, amount_in_paise, type, payment_mode, party_name, note, timestamp, sync_status FROM transactions ORDER BY timestamp DESC").use { rs ->
                    while (rs.next()) {
                        list.add(
                            TransactionEntity(
                                id = rs.getLong(1),
                                amountInPaise = rs.getLong(2),
                                type = rs.getString(3),
                                paymentMode = rs.getString(4),
                                partyName = rs.getString(5),
                                note = rs.getString(6),
                                timestamp = rs.getLong(7),
                                syncStatus = rs.getString(8)
                            )
                        )
                    }
                }
            }
            return list
        }

        override suspend fun insertTransactionAbortOnConflict(transaction: TransactionEntity): Long {
            val sql = if (transaction.id > 0L) {
                "INSERT INTO transactions (id, amount_in_paise, type, payment_mode, party_name, note, timestamp, sync_status) VALUES (?, ?, ?, ?, ?, ?, ?, ?)"
            } else {
                "INSERT INTO transactions (amount_in_paise, type, payment_mode, party_name, note, timestamp, sync_status) VALUES (?, ?, ?, ?, ?, ?, ?)"
            }
            connection.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS).use { ps ->
                var idx = 1
                if (transaction.id > 0L) ps.setLong(idx++, transaction.id)
                ps.setLong(idx++, transaction.amountInPaise)
                ps.setString(idx++, transaction.type)
                ps.setString(idx++, transaction.paymentMode)
                ps.setString(idx++, transaction.partyName)
                ps.setString(idx++, transaction.note)
                ps.setLong(idx++, transaction.timestamp)
                ps.setString(idx, transaction.syncStatus)
                ps.executeUpdate()
                if (transaction.id > 0L) return transaction.id
                ps.generatedKeys.use { keys ->
                    keys.next()
                    return keys.getLong(1)
                }
            }
        }

        override suspend fun deleteAllTransactions() {
            connection.createStatement().use { it.execute("DELETE FROM transactions") }
        }
    }

    private class InMemorySqliteInboxDao(private val connection: Connection) : NotificationInboxDao {
        override fun getAllInboxItems(): Flow<List<NotificationInboxEntity>> = throw UnsupportedOperationException()
        override fun getPendingReviewItems(): Flow<List<NotificationInboxEntity>> = throw UnsupportedOperationException()
        override suspend fun getInboxItemById(id: Long): NotificationInboxEntity? = throw UnsupportedOperationException()
        override suspend fun getInboxItemsByDedupToken(dedupToken: String): List<NotificationInboxEntity> = throw UnsupportedOperationException()
        override suspend fun getItemsInTimeWindow(startTime: Long, endTime: Long): List<NotificationInboxEntity> = throw UnsupportedOperationException()
        override suspend fun insertInboxItem(item: NotificationInboxEntity): Long = insertInboxItemAbortOnConflict(item)
        override suspend fun updateInboxItem(item: NotificationInboxEntity) = throw UnsupportedOperationException()
        override suspend fun updateReviewStatus(id: Long, reviewStatus: String, associatedTransactionId: Long?) = throw UnsupportedOperationException()
        override suspend fun markConfirmedAtomic(id: Long): Int = throw UnsupportedOperationException()
        override suspend fun pruneResolvedInboxItems(cutoffEpoch: Long): Int = throw UnsupportedOperationException()
        override suspend fun deleteInboxItem(item: NotificationInboxEntity) = throw UnsupportedOperationException()

        override suspend fun getAllInboxItemsSnapshot(): List<NotificationInboxEntity> {
            val list = mutableListOf<NotificationInboxEntity>()
            connection.createStatement().use { stmt ->
                stmt.executeQuery(
                    "SELECT id, post_timestamp, source_package, direction, amount_in_paise, currency, party_name, payment_mode, dedup_token, status, parse_result_type, review_status, associated_transaction_id, rule_identifier, settlement_evidence, explanation, created_at FROM notification_inbox ORDER BY post_timestamp DESC"
                ).use { rs ->
                    while (rs.next()) {
                        val amtObj = rs.getObject(5)
                        val assocObj = rs.getObject(13)
                        list.add(
                            NotificationInboxEntity(
                                id = rs.getLong(1),
                                postTimestamp = rs.getLong(2),
                                sourcePackage = rs.getString(3),
                                direction = rs.getString(4),
                                amountInPaise = (amtObj as? Number)?.toLong(),
                                currency = rs.getString(6),
                                partyName = rs.getString(7),
                                paymentMode = rs.getString(8),
                                dedupToken = rs.getString(9),
                                status = rs.getString(10),
                                parseResultType = rs.getString(11),
                                reviewStatus = rs.getString(12),
                                associatedTransactionId = (assocObj as? Number)?.toLong(),
                                ruleIdentifier = rs.getString(14),
                                settlementEvidence = rs.getString(15),
                                explanation = rs.getString(16),
                                createdAt = rs.getLong(17)
                            )
                        )
                    }
                }
            }
            return list
        }

        override suspend fun insertInboxItemAbortOnConflict(item: NotificationInboxEntity): Long {
            val sql = if (item.id > 0L) {
                "INSERT INTO notification_inbox (id, post_timestamp, source_package, direction, amount_in_paise, currency, party_name, payment_mode, dedup_token, status, parse_result_type, review_status, associated_transaction_id, rule_identifier, settlement_evidence, explanation, created_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)"
            } else {
                "INSERT INTO notification_inbox (post_timestamp, source_package, direction, amount_in_paise, currency, party_name, payment_mode, dedup_token, status, parse_result_type, review_status, associated_transaction_id, rule_identifier, settlement_evidence, explanation, created_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)"
            }
            connection.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS).use { ps ->
                var idx = 1
                if (item.id > 0L) ps.setLong(idx++, item.id)
                ps.setLong(idx++, item.postTimestamp)
                ps.setString(idx++, item.sourcePackage)
                ps.setString(idx++, item.direction)
                if (item.amountInPaise != null) ps.setLong(idx++, item.amountInPaise) else ps.setNull(idx++, java.sql.Types.INTEGER)
                ps.setString(idx++, item.currency)
                ps.setString(idx++, item.partyName)
                ps.setString(idx++, item.paymentMode)
                ps.setString(idx++, item.dedupToken)
                ps.setString(idx++, item.status)
                ps.setString(idx++, item.parseResultType)
                ps.setString(idx++, item.reviewStatus)
                if (item.associatedTransactionId != null) ps.setLong(idx++, item.associatedTransactionId) else ps.setNull(idx++, java.sql.Types.INTEGER)
                ps.setString(idx++, item.ruleIdentifier)
                ps.setString(idx++, item.settlementEvidence)
                ps.setString(idx++, item.explanation)
                ps.setLong(idx, item.createdAt)
                ps.executeUpdate()
                if (item.id > 0L) return item.id
                ps.generatedKeys.use { keys ->
                    keys.next()
                    return keys.getLong(1)
                }
            }
        }

        override suspend fun deleteAllInboxItems() {
            connection.createStatement().use { it.execute("DELETE FROM notification_inbox") }
        }
    }
}
