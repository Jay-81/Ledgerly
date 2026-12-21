package com.ledgerly.android.data.repository

import androidx.room.withTransaction
import androidx.sqlite.db.SupportSQLiteDatabase
import com.google.common.truth.Truth.assertThat
import com.ledgerly.android.core.database.AppDatabase
import com.ledgerly.android.core.database.dao.NotificationInboxDao
import com.ledgerly.android.core.database.dao.TransactionDao
import com.ledgerly.android.core.database.entity.NotificationInboxEntity
import com.ledgerly.android.core.database.entity.TransactionEntity
import com.ledgerly.android.core.database.migration.MIGRATION_1_2
import com.ledgerly.android.core.database.migration.MIGRATION_2_3
import com.ledgerly.android.core.parser.dedup.TestDedupTokenProvider
import com.ledgerly.android.domain.model.PaymentMode
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.junit.After
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import java.sql.Connection
import java.sql.DriverManager
import java.sql.SQLException
import java.sql.Statement

/**
 * Genuine SQLite integration tests with `PRAGMA foreign_keys = ON` and real SQLite transactions
 * on the v3 privacy-remediated schema (`MIGRATION_1_2` -> `MIGRATION_2_3`).
 */
class RealSqliteConfirmationIntegrationTest {

    private lateinit var connection: Connection
    private lateinit var database: AppDatabase
    private lateinit var inboxDao: SqliteNotificationInboxDao
    private lateinit var transactionDao: SqliteTransactionDao
    private lateinit var repository: NotificationInboxRepositoryImpl
    private val tokenProvider = TestDedupTokenProvider()
    private val txMutex = Mutex()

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
                );
                """.trimIndent()
            )
        }

        val sqliteAdapter = mockk<SupportSQLiteDatabase>(relaxed = true)
        every { sqliteAdapter.execSQL(any()) } answers {
            val sql = firstArg<String>()
            connection.createStatement().use { it.execute(sql) }
        }
        MIGRATION_1_2.migrate(sqliteAdapter)
        MIGRATION_2_3.migrate(sqliteAdapter)

        mockkStatic("androidx.room.RoomDatabaseKt")
        database = mockk(relaxed = true)
        coEvery { database.withTransaction(any<suspend () -> Any>()) } coAnswers {
            val block = secondArg<suspend () -> Any>()
            txMutex.withLock {
                connection.autoCommit = false
                try {
                    val result = block.invoke()
                    connection.commit()
                    result
                } catch (t: Throwable) {
                    connection.rollback()
                    throw t
                } finally {
                    connection.autoCommit = true
                }
            }
        }

        inboxDao = SqliteNotificationInboxDao(connection)
        transactionDao = SqliteTransactionDao(connection)
        repository = NotificationInboxRepositoryImpl(database, inboxDao, transactionDao, tokenProvider)
    }

    @After
    fun tearDown() {
        connection.close()
    }

    @Test
    fun successfulConfirmation_createsOneLedgerTransactionAndLinksInboxItem() = runBlocking {
        val inboxId = insertInboxRow(
            direction = "CREDIT",
            amountInPaise = 75000L,
            partyName = "Test Customer",
            paymentMode = "UPI",
            status = "SUCCESS",
            parseResultType = "SUCCESS",
            settlementEvidence = "EXPLICIT_SETTLED"
        )

        val txnId = repository.confirmTransaction(
            inboxId = inboxId,
            customPartyName = "Test Customer",
            customNote = "milk",
            customPaymentMode = PaymentMode.UPI
        )

        assertThat(txnId).isGreaterThan(0L)
        assertThat(countTransactions()).isEqualTo(1)

        val storedTxn = queryTransaction(txnId)
        assertThat(storedTxn).isNotNull()
        assertThat(storedTxn!!.amountInPaise).isEqualTo(75000L)
        assertThat(storedTxn.type).isEqualTo("CREDIT")
        assertThat(storedTxn.paymentMode).isEqualTo("UPI")
        assertThat(storedTxn.partyName).isEqualTo("Test Customer")
        assertThat(storedTxn.note).isEqualTo("milk")

        val updatedInbox = inboxDao.getInboxItemById(inboxId)!!
        assertThat(updatedInbox.reviewStatus).isEqualTo("CONFIRMED")
        assertThat(updatedInbox.associatedTransactionId).isEqualTo(txnId)
    }

    @Test
    fun invalidForeignKeyValue_isRejectedBySqlite() {
        val inboxId = runBlocking {
            insertInboxRow(
                direction = "CREDIT",
                amountInPaise = 10000L,
                partyName = "Ramesh",
                paymentMode = "UPI",
                status = "SUCCESS",
                parseResultType = "SUCCESS",
                settlementEvidence = "EXPLICIT_SETTLED"
            )
        }

        try {
            connection.prepareStatement(
                "UPDATE notification_inbox SET review_status = 'CONFIRMED', associated_transaction_id = ? WHERE id = ?"
            ).use { ps ->
                ps.setLong(1, -1L)
                ps.setLong(2, inboxId)
                ps.executeUpdate()
            }
            fail("Expected SQLException due to FOREIGN KEY constraint")
        } catch (ex: SQLException) {
            assertThat(ex.message).contains("FOREIGN KEY constraint failed")
        }
    }

    @Test
    fun failedTransactionInsertion_rollsBackInboxClaim() = runBlocking {
        val inboxId = insertInboxRow(
            direction = "CREDIT",
            amountInPaise = 50000L,
            partyName = "Suresh",
            paymentMode = "UPI",
            status = "SUCCESS",
            parseResultType = "SUCCESS",
            settlementEvidence = "EXPLICIT_SETTLED"
        )

        val failingTxnDao = object : TransactionDao by transactionDao {
            override suspend fun insertTransaction(transaction: TransactionEntity): Long {
                throw SQLException("Simulated insert failure")
            }
        }
        val failingRepo = NotificationInboxRepositoryImpl(database, inboxDao, failingTxnDao, tokenProvider)

        try {
            failingRepo.confirmTransaction(inboxId)
            fail("Expected SQLException")
        } catch (ex: SQLException) {
            assertThat(ex.message).contains("Simulated insert failure")
        }

        val inboxAfter = inboxDao.getInboxItemById(inboxId)!!
        assertThat(inboxAfter.reviewStatus).isEqualTo("PENDING_REVIEW")
        assertThat(inboxAfter.associatedTransactionId).isNull()
        assertThat(countTransactions()).isEqualTo(0)
    }

    @Test
    fun concurrentConfirmation_cannotCreateDuplicateTransactions() = runBlocking {
        val inboxId = insertInboxRow(
            direction = "CREDIT",
            amountInPaise = 75000L,
            partyName = "Test Customer",
            paymentMode = "UPI",
            status = "SUCCESS",
            parseResultType = "SUCCESS",
            settlementEvidence = "EXPLICIT_SETTLED"
        )

        val results = listOf(
            async(Dispatchers.IO) {
                runCatching { repository.confirmTransaction(inboxId) }
            },
            async(Dispatchers.IO) {
                runCatching { repository.confirmTransaction(inboxId) }
            }
        ).awaitAll()

        assertThat(results.count { it.isSuccess }).isEqualTo(1)
        assertThat(results.count { it.isFailure }).isEqualTo(1)
        assertThat(countTransactions()).isEqualTo(1)
    }

    @Test
    fun pendingFailedAndAmbiguousRecords_remainNonConfirmable() = runBlocking {
        val pendingId = insertInboxRow(
            direction = "DEBIT",
            amountInPaise = 40000L,
            partyName = "Vendor",
            paymentMode = "UPI",
            status = "PENDING",
            parseResultType = "SUCCESS",
            settlementEvidence = "PENDING_SETTLEMENT"
        )
        val failedId = insertInboxRow(
            direction = "DEBIT",
            amountInPaise = 25000L,
            partyName = "Vendor",
            paymentMode = "UPI",
            status = "FAILED",
            parseResultType = "SUCCESS",
            settlementEvidence = "FAILED_SETTLEMENT"
        )
        val ambiguousId = insertInboxRow(
            direction = null,
            amountInPaise = null,
            partyName = null,
            paymentMode = null,
            status = "UNKNOWN",
            parseResultType = "AMBIGUOUS",
            settlementEvidence = "INSUFFICIENT_EVIDENCE"
        )

        for (id in listOf(pendingId, failedId, ambiguousId)) {
            try {
                repository.confirmTransaction(id)
                fail("Expected IllegalStateException for non-confirmable inbox id $id")
            } catch (_: IllegalStateException) {
                // Expected rejection
            }
            val row = inboxDao.getInboxItemById(id)!!
            assertThat(row.reviewStatus).isEqualTo("PENDING_REVIEW")
            assertThat(row.associatedTransactionId).isNull()
        }

        assertThat(countTransactions()).isEqualTo(0)
    }

    private suspend fun insertInboxRow(
        direction: String?,
        amountInPaise: Long?,
        partyName: String?,
        paymentMode: String?,
        status: String,
        parseResultType: String,
        settlementEvidence: String?
    ): Long {
        return inboxDao.insertInboxItem(
            NotificationInboxEntity(
                postTimestamp = 1_732_600_000_000L,
                sourcePackage = "com.google.android.apps.nbu.paisa.user",
                direction = direction,
                amountInPaise = amountInPaise,
                currency = "INR",
                partyName = partyName,
                paymentMode = paymentMode,
                dedupToken = tokenProvider.computeToken("SYNTEST01"),
                status = status,
                parseResultType = parseResultType,
                reviewStatus = "PENDING_REVIEW",
                associatedTransactionId = null,
                ruleIdentifier = "SYNTHETIC_UPI_PUSH_RULE",
                settlementEvidence = settlementEvidence,
                explanation = "Parsed by SYNTHETIC_UPI_PUSH_RULE"
            )
        )
    }

    private fun countTransactions(): Int {
        connection.createStatement().use { stmt ->
            stmt.executeQuery("SELECT COUNT(*) FROM transactions").use { rs ->
                rs.next()
                return rs.getInt(1)
            }
        }
    }

    private fun queryTransaction(id: Long): TransactionEntity? {
        connection.prepareStatement("SELECT * FROM transactions WHERE id = ?").use { ps ->
            ps.setLong(1, id)
            ps.executeQuery().use { rs ->
                if (!rs.next()) return null
                return TransactionEntity(
                    id = rs.getLong("id"),
                    amountInPaise = rs.getLong("amount_in_paise"),
                    type = rs.getString("type"),
                    paymentMode = rs.getString("payment_mode"),
                    partyName = rs.getString("party_name"),
                    note = rs.getString("note"),
                    timestamp = rs.getLong("timestamp"),
                    syncStatus = rs.getString("sync_status")
                )
            }
        }
    }

    private class SqliteNotificationInboxDao(private val conn: Connection) : NotificationInboxDao {
        override fun getAllInboxItems(): Flow<List<NotificationInboxEntity>> = flowOf(emptyList())
        override fun getPendingReviewItems(): Flow<List<NotificationInboxEntity>> = flowOf(emptyList())

        override suspend fun getInboxItemById(id: Long): NotificationInboxEntity? {
            conn.prepareStatement("SELECT * FROM notification_inbox WHERE id = ? LIMIT 1").use { ps ->
                ps.setLong(1, id)
                ps.executeQuery().use { rs ->
                    if (!rs.next()) return null
                    val amtObj = rs.getObject("amount_in_paise")
                    val assocObj = rs.getObject("associated_transaction_id")
                    return NotificationInboxEntity(
                        id = rs.getLong("id"),
                        postTimestamp = rs.getLong("post_timestamp"),
                        sourcePackage = rs.getString("source_package"),
                        direction = rs.getString("direction"),
                        amountInPaise = (amtObj as? Number)?.toLong(),
                        currency = rs.getString("currency"),
                        partyName = rs.getString("party_name"),
                        paymentMode = rs.getString("payment_mode"),
                        dedupToken = rs.getString("dedup_token"),
                        status = rs.getString("status"),
                        parseResultType = rs.getString("parse_result_type"),
                        reviewStatus = rs.getString("review_status"),
                        associatedTransactionId = (assocObj as? Number)?.toLong(),
                        ruleIdentifier = rs.getString("rule_identifier"),
                        settlementEvidence = rs.getString("settlement_evidence"),
                        explanation = rs.getString("explanation"),
                        createdAt = rs.getLong("created_at")
                    )
                }
            }
        }

        override suspend fun getInboxItemsByDedupToken(dedupToken: String): List<NotificationInboxEntity> = emptyList()
        override suspend fun getItemsInTimeWindow(startTime: Long, endTime: Long): List<NotificationInboxEntity> = emptyList()

        override suspend fun insertInboxItem(item: NotificationInboxEntity): Long {
            val sql = """
                INSERT INTO notification_inbox (
                    post_timestamp, source_package, direction,
                    amount_in_paise, currency, party_name, payment_mode, dedup_token,
                    status, parse_result_type, review_status, associated_transaction_id,
                    rule_identifier, settlement_evidence, explanation, created_at
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
            """.trimIndent()
            conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS).use { ps ->
                ps.setLong(1, item.postTimestamp)
                ps.setString(2, item.sourcePackage)
                ps.setString(3, item.direction)
                if (item.amountInPaise != null) ps.setLong(4, item.amountInPaise) else ps.setNull(4, java.sql.Types.INTEGER)
                ps.setString(5, item.currency)
                ps.setString(6, item.partyName)
                ps.setString(7, item.paymentMode)
                ps.setString(8, item.dedupToken)
                ps.setString(9, item.status)
                ps.setString(10, item.parseResultType)
                ps.setString(11, item.reviewStatus)
                if (item.associatedTransactionId != null) ps.setLong(12, item.associatedTransactionId) else ps.setNull(12, java.sql.Types.INTEGER)
                ps.setString(13, item.ruleIdentifier)
                ps.setString(14, item.settlementEvidence)
                ps.setString(15, item.explanation)
                ps.setLong(16, item.createdAt)
                ps.executeUpdate()
                ps.generatedKeys.use { keys ->
                    keys.next()
                    return keys.getLong(1)
                }
            }
        }

        override suspend fun updateInboxItem(item: NotificationInboxEntity) {}

        override suspend fun updateReviewStatus(id: Long, reviewStatus: String, associatedTransactionId: Long?) {
            conn.prepareStatement(
                "UPDATE notification_inbox SET review_status = ?, associated_transaction_id = ? WHERE id = ?"
            ).use { ps ->
                ps.setString(1, reviewStatus)
                if (associatedTransactionId != null) ps.setLong(2, associatedTransactionId) else ps.setNull(2, java.sql.Types.INTEGER)
                ps.setLong(3, id)
                ps.executeUpdate()
            }
        }

        override suspend fun markConfirmedAtomic(id: Long): Int {
            conn.prepareStatement(
                "UPDATE notification_inbox SET review_status = 'CONFIRMED', associated_transaction_id = NULL WHERE id = ? AND review_status = 'PENDING_REVIEW'"
            ).use { ps ->
                ps.setLong(1, id)
                return ps.executeUpdate()
            }
        }

        override suspend fun pruneResolvedInboxItems(cutoffEpoch: Long): Int = 0
        override suspend fun deleteInboxItem(item: NotificationInboxEntity) {}
        override suspend fun getAllInboxItemsSnapshot(): List<NotificationInboxEntity> = emptyList()
        override suspend fun insertInboxItemAbortOnConflict(item: NotificationInboxEntity): Long = insertInboxItem(item)
        override suspend fun deleteAllInboxItems() {}
    }

    private class SqliteTransactionDao(private val conn: Connection) : TransactionDao {
        override fun getAllTransactions(): Flow<List<TransactionEntity>> = flowOf(emptyList())
        override fun getTransactionsInRange(startInclusiveMs: Long, endExclusiveMs: Long): Flow<List<TransactionEntity>> = flowOf(emptyList())
        override fun getTotalCreditPaise(): Flow<Long?> = flowOf(0L)
        override fun getTotalDebitPaise(): Flow<Long?> = flowOf(0L)

        override suspend fun insertTransaction(transaction: TransactionEntity): Long {
            val sql = """
                INSERT INTO transactions (
                    amount_in_paise, type, payment_mode, party_name, note, timestamp, sync_status
                ) VALUES (?, ?, ?, ?, ?, ?, ?)
            """.trimIndent()
            conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS).use { ps ->
                ps.setLong(1, transaction.amountInPaise)
                ps.setString(2, transaction.type)
                ps.setString(3, transaction.paymentMode)
                ps.setString(4, transaction.partyName)
                ps.setString(5, transaction.note)
                ps.setLong(6, transaction.timestamp)
                ps.setString(7, transaction.syncStatus)
                ps.executeUpdate()
                ps.generatedKeys.use { keys ->
                    keys.next()
                    return keys.getLong(1)
                }
            }
        }

        override suspend fun updateTransaction(transaction: TransactionEntity) {}

        override suspend fun deleteTransaction(transaction: TransactionEntity) {}

        override suspend fun getAllTransactionsSnapshot(): List<TransactionEntity> = emptyList()

        override suspend fun insertTransactionAbortOnConflict(transaction: TransactionEntity): Long = insertTransaction(transaction)

        override suspend fun deleteAllTransactions() {}
    }
}
