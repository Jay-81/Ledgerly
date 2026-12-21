package com.ledgerly.android.core.backup

data class BackupPayload(
    val formatVersion: Int,
    val schemaVersion: Int,
    val exportedAtEpochMs: Long,
    val appVersionName: String,
    val preferences: BackupPreferences,
    val transactions: List<BackupTransaction>,
    val notificationInbox: List<BackupNotificationInboxItem>
)

data class BackupPreferences(
    val selectedLanguage: String,
    val onboardingCompleted: Boolean,
    val bankSmsCaptureEnabled: Boolean,
    val themeMode: String
)

data class BackupTransaction(
    val id: Long,
    val amountInPaise: Long,
    val type: String,
    val paymentMode: String,
    val partyName: String,
    val note: String,
    val timestamp: Long,
    val syncStatus: String
)

data class BackupNotificationInboxItem(
    val id: Long,
    val postTimestamp: Long,
    val sourcePackage: String?,
    val direction: String?,
    val amountInPaise: Long?,
    val currency: String,
    val partyName: String?,
    val paymentMode: String?,
    val dedupToken: String?,
    val status: String,
    val parseResultType: String,
    val reviewStatus: String,
    val associatedTransactionId: Long?,
    val ruleIdentifier: String?,
    val settlementEvidence: String?,
    val explanation: String,
    val createdAt: Long
)
