package com.ledgerly.android.core.database.migration

import androidx.sqlite.db.SupportSQLiteDatabase
import com.google.common.truth.Truth.assertThat
import io.mockk.every
import io.mockk.mockk
import org.junit.Test
import java.sql.Connection
import java.sql.DriverManager

class AppDatabaseMigrationTest {

    @Test
    fun migration_contractProperties() {
        assertThat(MIGRATION_1_2.startVersion).isEqualTo(1)
        assertThat(MIGRATION_1_2.endVersion).isEqualTo(2)
        assertThat(MIGRATION_2_3.startVersion).isEqualTo(2)
        assertThat(MIGRATION_2_3.endVersion).isEqualTo(3)
    }

    /**
     * Real SQLite migration test (v1 -> v2 -> v3) using in-memory SQLite JDBC engine.
     * Verifies:
     * 1. Existing Phase 1 transactions survive v1 -> v2 -> v3 with 100% data integrity.
     * 2. v2 -> v3 drops `raw_title`, `raw_text`, and `reference_id` columns.
     * 3. v2 -> v3 drops previously persisted `UNRECOGNIZED` rows while preserving valid inbox rows.
     * 4. `dedup_token` column and index are created; foreign key ON DELETE SET NULL remains intact.
     */
    @Test
    fun migration_1_to_2_to_3_realSqliteEngine_preservesTransactionsAndScrubsSensitiveColumns() {
        val connection: Connection = DriverManager.getConnection("jdbc:sqlite::memory:")
        val statement = connection.createStatement()

        try {
            statement.execute("PRAGMA foreign_keys = ON;")

            // Step 1: Create Phase 1 database schema (Version 1)
            statement.execute("""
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
            """.trimIndent())

            // Step 2: Insert representative Phase 1 records
            statement.execute("""
                INSERT INTO `transactions` (`id`, `amount_in_paise`, `type`, `payment_mode`, `party_name`, `note`, `timestamp`, `sync_status`)
                VALUES (1, 50000, 'CREDIT', 'CASH', 'Ramesh Kumar', 'Morning grocery', 1732280000000, 'LOCAL_ONLY');
            """.trimIndent())
            statement.execute("""
                INSERT INTO `transactions` (`id`, `amount_in_paise`, `type`, `payment_mode`, `party_name`, `note`, `timestamp`, `sync_status`)
                VALUES (2, 25000, 'DEBIT', 'UPI', 'Dairy Supplier', 'Milk crate', 1732280010000, 'LOCAL_ONLY');
            """.trimIndent())

            // Step 3: Execute MIGRATION_1_2
            val sqliteAdapter = mockk<SupportSQLiteDatabase>(relaxed = true)
            every { sqliteAdapter.execSQL(any()) } answers {
                val sql = firstArg<String>()
                connection.createStatement().use { it.execute(sql) }
            }
            MIGRATION_1_2.migrate(sqliteAdapter)

            // Seed v2 notification_inbox rows (one CONFIRMED, one UNRECOGNIZED)
            statement.execute("""
                INSERT INTO `notification_inbox` (
                    `raw_title`, `raw_text`, `post_timestamp`, `source_package`, `direction`, `amount_in_paise`,
                    `currency`, `party_name`, `payment_mode`, `reference_id`, `status`,
                    `parse_result_type`, `review_status`, `associated_transaction_id`,
                    `settlement_evidence`, `explanation`, `created_at`
                ) VALUES (
                    'Payment received', 'Rs 500 received', 1732280000000, 'com.phonepe.app', 'CREDIT', 50000,
                    'INR', 'Ramesh Kumar', 'UPI', 'UTR998877', 'SUCCESS',
                    'SUCCESS', 'CONFIRMED', 1,
                    'EXPLICIT_SETTLED', 'Confirmed item', 1732280000000
                );
            """.trimIndent())
            statement.execute("""
                INSERT INTO `notification_inbox` (
                    `raw_title`, `raw_text`, `post_timestamp`, `source_package`, `direction`, `amount_in_paise`,
                    `currency`, `party_name`, `payment_mode`, `reference_id`, `status`,
                    `parse_result_type`, `review_status`, `associated_transaction_id`,
                    `settlement_evidence`, `explanation`, `created_at`
                ) VALUES (
                    'Personal chat', 'Hey see you soon', 1732280005000, 'com.phonepe.app', NULL, NULL,
                    'INR', NULL, NULL, NULL, 'UNKNOWN',
                    'UNRECOGNIZED', 'PENDING_REVIEW', NULL,
                    'INSUFFICIENT_EVIDENCE', 'Unrecognized', 1732280005000
                );
            """.trimIndent())

            // Step 4: Execute MIGRATION_2_3
            MIGRATION_2_3.migrate(sqliteAdapter)

            // Verify existing transactions in `transactions` are 100% preserved
            val txnRs = statement.executeQuery("SELECT COUNT(*), SUM(amount_in_paise) FROM `transactions`;")
            assertThat(txnRs.next()).isTrue()
            assertThat(txnRs.getInt(1)).isEqualTo(2)
            assertThat(txnRs.getLong(2)).isEqualTo(75000L)
            txnRs.close()

            val row2Rs = statement.executeQuery("SELECT amount_in_paise, type, payment_mode, party_name, note FROM `transactions` WHERE id = 2;")
            assertThat(row2Rs.next()).isTrue()
            assertThat(row2Rs.getLong("amount_in_paise")).isEqualTo(25000L)
            assertThat(row2Rs.getString("type")).isEqualTo("DEBIT")
            assertThat(row2Rs.getString("payment_mode")).isEqualTo("UPI")
            assertThat(row2Rs.getString("party_name")).isEqualTo("Dairy Supplier")
            assertThat(row2Rs.getString("note")).isEqualTo("Milk crate")
            row2Rs.close()

            // Verify v3 columns: sensitive columns removed, dedup_token added
            val columns = mutableListOf<String>()
            val columnRs = statement.executeQuery("PRAGMA table_info(notification_inbox);")
            while (columnRs.next()) {
                columns.add(columnRs.getString("name"))
            }
            columnRs.close()

            assertThat(columns).doesNotContain("raw_title")
            assertThat(columns).doesNotContain("raw_text")
            assertThat(columns).doesNotContain("reference_id")
            assertThat(columns).containsAtLeast(
                "id", "post_timestamp", "source_package",
                "direction", "amount_in_paise", "currency", "party_name", "payment_mode",
                "dedup_token", "status", "parse_result_type", "review_status",
                "associated_transaction_id", "rule_identifier", "settlement_evidence",
                "explanation", "created_at"
            )

            // Verify v3 indexes
            val indexes = mutableListOf<String>()
            val indexRs = statement.executeQuery("PRAGMA index_list(notification_inbox);")
            while (indexRs.next()) {
                indexes.add(indexRs.getString("name"))
            }
            indexRs.close()
            assertThat(indexes).contains("index_notification_inbox_dedup_token")
            assertThat(indexes).contains("index_notification_inbox_post_timestamp")
            assertThat(indexes).contains("index_notification_inbox_associated_transaction_id")

            // Verify UNRECOGNIZED row was dropped, valid CONFIRMED row survived with FK
            val inboxCountRs = statement.executeQuery("SELECT COUNT(*), associated_transaction_id FROM notification_inbox;")
            assertThat(inboxCountRs.next()).isTrue()
            assertThat(inboxCountRs.getInt(1)).isEqualTo(1)
            assertThat(inboxCountRs.getLong(2)).isEqualTo(1L)
            inboxCountRs.close()

            // Verify ON DELETE SET NULL foreign key constraint still works
            statement.execute("DELETE FROM `transactions` WHERE id = 1;")
            val nullFkRs = statement.executeQuery("SELECT associated_transaction_id FROM notification_inbox;")
            assertThat(nullFkRs.next()).isTrue()
            assertThat(nullFkRs.getObject("associated_transaction_id")).isNull()
            nullFkRs.close()
        } finally {
            statement.close()
            connection.close()
        }
    }
}
