package com.ledgerly.android.presentation.settings

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ledgerly.android.core.backup.BackupFormat
import com.ledgerly.android.core.localization.AppLanguage
import com.ledgerly.android.core.notification.NotificationListenerStateHolder
import com.ledgerly.android.core.notification.NotificationPermissionHelper
import com.ledgerly.android.domain.model.AppThemeMode
import com.ledgerly.android.domain.repository.BackupExportResult
import com.ledgerly.android.domain.repository.BackupFailureReason
import com.ledgerly.android.domain.repository.BackupRepository
import com.ledgerly.android.domain.repository.BackupRestoreResult
import com.ledgerly.android.domain.repository.NotificationInboxRepository
import com.ledgerly.android.domain.repository.RestoreMode
import com.ledgerly.android.domain.repository.UserPreferencesRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.util.Arrays
import javax.inject.Inject

sealed interface BackupOperationState {
    data object Idle : BackupOperationState
    data object InProgress : BackupOperationState
    data class ExportSuccess(val transactionCount: Int, val inboxCount: Int) : BackupOperationState
    data class RestoreSuccess(
        val restoredTransactions: Int,
        val skippedDuplicates: Int,
        val restoredInboxItems: Int
    ) : BackupOperationState
    data class Error(val reason: BackupFailureReason) : BackupOperationState
    data object FileIoError : BackupOperationState
}

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val userPreferencesRepository: UserPreferencesRepository,
    listenerStateHolder: NotificationListenerStateHolder,
    notificationInboxRepository: NotificationInboxRepository,
    private val backupRepository: BackupRepository
) : ViewModel() {

    val themeMode: StateFlow<AppThemeMode> = userPreferencesRepository.themeMode
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = AppThemeMode.SYSTEM
        )

    val selectedLanguage: StateFlow<AppLanguage> = userPreferencesRepository.selectedLanguage
        .map { code -> AppLanguage.fromCode(code) }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = AppLanguage.DEFAULT
        )

    val pendingInboxCount: StateFlow<Int> = notificationInboxRepository.getPendingReviewItems()
        .map { it.size }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = 0
        )

    val isListenerConnected: StateFlow<Boolean> = listenerStateHolder.isConnected

    private val _isNotificationAccessGranted = MutableStateFlow(false)
    val isNotificationAccessGranted: StateFlow<Boolean> = _isNotificationAccessGranted.asStateFlow()

    private val _backupState = MutableStateFlow<BackupOperationState>(BackupOperationState.Idle)
    val backupState: StateFlow<BackupOperationState> = _backupState.asStateFlow()

    fun refreshNotificationAccess(context: Context) {
        _isNotificationAccessGranted.value =
            NotificationPermissionHelper.isNotificationAccessGranted(context)
    }

    fun setThemeMode(mode: AppThemeMode) {
        viewModelScope.launch {
            userPreferencesRepository.setThemeMode(mode)
        }
    }

    fun exportBackup(uri: Uri, password: CharArray, contentResolver: ContentResolver) {
        viewModelScope.launch {
            _backupState.value = BackupOperationState.InProgress
            try {
                val result = withContext(Dispatchers.IO) {
                    when (val exportResult = backupRepository.createEncryptedBackup(password)) {
                        is BackupExportResult.Failure -> BackupOperationState.Error(exportResult.reason)
                        is BackupExportResult.Success -> {
                            val wrote = runCatching {
                                contentResolver.openOutputStream(uri)?.use { out ->
                                    out.write(exportResult.encryptedBytes)
                                    out.flush()
                                } ?: throw IllegalStateException("Cannot open output stream")
                            }.isSuccess
                            if (wrote) {
                                BackupOperationState.ExportSuccess(
                                    transactionCount = exportResult.transactionCount,
                                    inboxCount = exportResult.inboxCount
                                )
                            } else {
                                BackupOperationState.FileIoError
                            }
                        }
                    }
                }
                _backupState.value = result
            } finally {
                Arrays.fill(password, '\u0000')
            }
        }
    }

    fun restoreBackup(
        uri: Uri,
        password: CharArray,
        mode: RestoreMode,
        contentResolver: ContentResolver
    ) {
        viewModelScope.launch {
            _backupState.value = BackupOperationState.InProgress
            try {
                val result = withContext(Dispatchers.IO) {
                    val bytes = readBoundedBytes(contentResolver, uri)
                        ?: return@withContext BackupOperationState.FileIoError

                    when (val restoreResult = backupRepository.restoreEncryptedBackup(bytes, password, mode)) {
                        is BackupRestoreResult.Failure -> BackupOperationState.Error(restoreResult.reason)
                        is BackupRestoreResult.Success -> BackupOperationState.RestoreSuccess(
                            restoredTransactions = restoreResult.restoredTransactions,
                            skippedDuplicates = restoreResult.skippedDuplicateTransactions,
                            restoredInboxItems = restoreResult.restoredInboxItems
                        )
                    }
                }
                _backupState.value = result
            } finally {
                Arrays.fill(password, '\u0000')
            }
        }
    }

    fun clearBackupState() {
        _backupState.value = BackupOperationState.Idle
    }

    private fun readBoundedBytes(contentResolver: ContentResolver, uri: Uri): ByteArray? {
        return runCatching {
            contentResolver.openInputStream(uri)?.use { input ->
                val buffer = ByteArray(8192)
                val out = ByteArrayOutputStream()
                var total = 0
                while (true) {
                    val read = input.read(buffer)
                    if (read == -1) break
                    total += read
                    if (total > BackupFormat.MAX_BACKUP_FILE_BYTES + 1) {
                        return@runCatching out.toByteArray() // Will fail size validation cleanly
                    }
                    out.write(buffer, 0, read)
                }
                out.toByteArray()
            }
        }.getOrNull()
    }
}
