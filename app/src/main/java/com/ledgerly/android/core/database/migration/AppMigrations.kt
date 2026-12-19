package com.ledgerly.android.core.database.migration

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * Migration from Database Version 1 to Version 2.
 *
 * Invariant: Preserves 100% of existing Phase 1 records in the `transactions` table.
 * Creates the `notification_inbox` staging table, reference index, timestamp index, and foreign key index.
 */
val MIGRATION_1_2 = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("""
            CREATE TABLE IF NOT EXISTS `notification_inbox` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `raw_title` TEXT NOT NULL,
                `raw_text` TEXT NOT NULL,
                `post_timestamp` INTEGER NOT NULL,
                `source_package` TEXT,
                `direction` TEXT,
                `amount_in_paise` INTEGER,
                `currency` TEXT NOT NULL DEFAULT 'INR',
                `party_name` TEXT,
                `payment_mode` TEXT,
                `reference_id` TEXT,
                `status` TEXT NOT NULL,
                `parse_result_type` TEXT NOT NULL,
                `review_status` TEXT NOT NULL DEFAULT 'PENDING_REVIEW',
                `associated_transaction_id` INTEGER,
                `rule_identifier` TEXT,
                `settlement_evidence` TEXT,
                `explanation` TEXT NOT NULL,
                `created_at` INTEGER NOT NULL,
                FOREIGN KEY(`associated_transaction_id`) REFERENCES `transactions`(`id`) ON UPDATE NO ACTION ON DELETE SET NULL
            )
        """.trimIndent())

        db.execSQL("""
            CREATE INDEX IF NOT EXISTS `index_notification_inbox_reference_id`
            ON `notification_inbox` (`reference_id`)
        """.trimIndent())

        db.execSQL("""
            CREATE INDEX IF NOT EXISTS `index_notification_inbox_post_timestamp`
            ON `notification_inbox` (`post_timestamp`)
        """.trimIndent())

        db.execSQL("""
            CREATE INDEX IF NOT EXISTS `index_notification_inbox_associated_transaction_id`
            ON `notification_inbox` (`associated_transaction_id`)
        """.trimIndent())
    }
}

/**
 * Migration from Database Version 2 to Version 3 (Privacy Remediation).
 *
 * Invariants:
 * - Preserves 100% of existing records in `transactions`.
 * - Removes `raw_title`, `raw_text`, and `reference_id` columns from `notification_inbox`.
 * - Adds `dedup_token` (nullable keyed HMAC-SHA256 token) with index.
 * - Drops any previously persisted `UNRECOGNIZED` rows; preserves valid structured inbox rows
 *   and their foreign-key links to `transactions(id)`.
 */
val MIGRATION_2_3 = object : Migration(2, 3) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("""
            CREATE TABLE IF NOT EXISTS `notification_inbox_new` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `post_timestamp` INTEGER NOT NULL,
                `source_package` TEXT,
                `direction` TEXT,
                `amount_in_paise` INTEGER,
                `currency` TEXT NOT NULL DEFAULT 'INR',
                `party_name` TEXT,
                `payment_mode` TEXT,
                `dedup_token` TEXT,
                `status` TEXT NOT NULL,
                `parse_result_type` TEXT NOT NULL,
                `review_status` TEXT NOT NULL DEFAULT 'PENDING_REVIEW',
                `associated_transaction_id` INTEGER,
                `rule_identifier` TEXT,
                `settlement_evidence` TEXT,
                `explanation` TEXT NOT NULL,
                `created_at` INTEGER NOT NULL,
                FOREIGN KEY(`associated_transaction_id`) REFERENCES `transactions`(`id`) ON UPDATE NO ACTION ON DELETE SET NULL
            )
        """.trimIndent())

        db.execSQL("""
            INSERT INTO `notification_inbox_new` (
                `id`, `post_timestamp`, `source_package`, `direction`,
                `amount_in_paise`, `currency`, `party_name`, `payment_mode`,
                `dedup_token`, `status`, `parse_result_type`, `review_status`,
                `associated_transaction_id`, `rule_identifier`, `settlement_evidence`,
                `explanation`, `created_at`
            )
            SELECT
                `id`, `post_timestamp`, `source_package`, `direction`,
                `amount_in_paise`, `currency`, `party_name`, `payment_mode`,
                NULL, `status`, `parse_result_type`, `review_status`,
                `associated_transaction_id`, `rule_identifier`, `settlement_evidence`,
                CASE
                    WHEN `explanation` LIKE '%reference ID%' THEN 'Suspected duplicate detected'
                    ELSE `explanation`
                END,
                `created_at`
            FROM `notification_inbox`
            WHERE `parse_result_type` != 'UNRECOGNIZED'
        """.trimIndent())

        db.execSQL("DROP TABLE `notification_inbox`")
        db.execSQL("ALTER TABLE `notification_inbox_new` RENAME TO `notification_inbox`")

        db.execSQL("""
            CREATE INDEX IF NOT EXISTS `index_notification_inbox_dedup_token`
            ON `notification_inbox` (`dedup_token`)
        """.trimIndent())

        db.execSQL("""
            CREATE INDEX IF NOT EXISTS `index_notification_inbox_post_timestamp`
            ON `notification_inbox` (`post_timestamp`)
        """.trimIndent())

        db.execSQL("""
            CREATE INDEX IF NOT EXISTS `index_notification_inbox_associated_transaction_id`
            ON `notification_inbox` (`associated_transaction_id`)
        """.trimIndent())
    }
}
