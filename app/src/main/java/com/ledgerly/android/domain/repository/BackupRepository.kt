package com.ledgerly.android.domain.repository

enum class RestoreMode {
    MERGE,
    REPLACE
}

enum class BackupFailureReason {
    EMPTY_PASSWORD,
    PASSWORD_TOO_SHORT,
    INVALID_OR_CORRUPTED_FILE,
    WRONG_PASSWORD_OR_TAMPERED,
    INCOMPATIBLE_VERSION,
    DATABASE_RESTORE_FAILED,
    PREFERENCES_RESTORE_FAILED
}

sealed interface BackupExportResult {
    data class Success(
        val encryptedBytes: ByteArray,
        val transactionCount: Int,
        val inboxCount: Int
    ) : BackupExportResult

    data class Failure(val reason: BackupFailureReason) : BackupExportResult
}

sealed interface BackupRestoreResult {
    data class Success(
        val restoredTransactions: Int,
        val skippedDuplicateTransactions: Int,
        val restoredInboxItems: Int,
        val skippedDuplicateInboxItems: Int
    ) : BackupRestoreResult

    data class Failure(val reason: BackupFailureReason) : BackupRestoreResult
}

interface BackupRepository {
    suspend fun createEncryptedBackup(password: CharArray): BackupExportResult
    suspend fun restoreEncryptedBackup(
        encryptedBytes: ByteArray,
        password: CharArray,
        mode: RestoreMode
    ): BackupRestoreResult
}
