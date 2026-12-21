package com.ledgerly.android.presentation.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.ledgerly.android.R
import com.ledgerly.android.core.backup.BackupFormat
import com.ledgerly.android.core.designsystem.LedgerlyTheme
import com.ledgerly.android.domain.repository.BackupFailureReason
import com.ledgerly.android.domain.repository.RestoreMode

@Composable
fun BackupRestoreSectionCard(
    backupState: BackupOperationState,
    onCreateBackupClick: () -> Unit,
    onRestoreBackupClick: () -> Unit,
    onDismissStatus: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = stringResource(R.string.backup_section_title),
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.primary
            )
            Text(
                text = stringResource(R.string.backup_section_subtitle),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = onCreateBackupClick,
                    enabled = backupState !is BackupOperationState.InProgress,
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = 48.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Upload,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(text = stringResource(R.string.backup_create_action))
                }

                OutlinedButton(
                    onClick = onRestoreBackupClick,
                    enabled = backupState !is BackupOperationState.InProgress,
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = 48.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Download,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(text = stringResource(R.string.backup_restore_action))
                }
            }

            when (backupState) {
                BackupOperationState.Idle -> Unit
                BackupOperationState.InProgress -> {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                        Text(
                            text = stringResource(R.string.backup_in_progress),
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
                is BackupOperationState.ExportSuccess -> {
                    BackupStatusBanner(
                        text = stringResource(
                            R.string.backup_export_success,
                            backupState.transactionCount
                        ),
                        isError = false,
                        onDismiss = onDismissStatus
                    )
                }
                is BackupOperationState.RestoreSuccess -> {
                    BackupStatusBanner(
                        text = stringResource(
                            R.string.backup_restore_success,
                            backupState.restoredTransactions,
                            backupState.skippedDuplicates
                        ),
                        isError = false,
                        onDismiss = onDismissStatus
                    )
                }
                BackupOperationState.FileIoError -> {
                    BackupStatusBanner(
                        text = stringResource(R.string.backup_error_file_io),
                        isError = true,
                        onDismiss = onDismissStatus
                    )
                }
                is BackupOperationState.Error -> {
                    BackupStatusBanner(
                        text = backupFailureMessage(backupState.reason),
                        isError = true,
                        onDismiss = onDismissStatus
                    )
                }
            }
        }
    }
}

@Composable
private fun BackupStatusBanner(
    text: String,
    isError: Boolean,
    onDismiss: () -> Unit
) {
    val bg = if (isError) MaterialTheme.colorScheme.errorContainer else LedgerlyTheme.colors.incomeContainer
    val fg = if (isError) MaterialTheme.colorScheme.onErrorContainer else LedgerlyTheme.colors.income

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = bg)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = text,
                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                color = fg,
                modifier = Modifier.weight(1f)
            )
            TextButton(onClick = onDismiss) {
                Text(text = stringResource(R.string.backup_dismiss), color = fg)
            }
        }
    }
}

@Composable
fun CreateBackupPasswordDialog(
    onDismiss: () -> Unit,
    onConfirm: (CharArray) -> Unit
) {
    var password by remember { mutableStateOf("") }
    var confirmPassword by remember { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }

    val tooShort = password.isNotEmpty() && password.length < BackupFormat.MIN_PASSWORD_LENGTH
    val mismatch = confirmPassword.isNotEmpty() && password != confirmPassword
    val isValid = password.length >= BackupFormat.MIN_PASSWORD_LENGTH && password == confirmPassword

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = stringResource(R.string.backup_password_dialog_title),
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold)
            )
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = stringResource(R.string.backup_password_dialog_hint, BackupFormat.MIN_PASSWORD_LENGTH),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text(stringResource(R.string.backup_password_label)) },
                    singleLine = true,
                    isError = tooShort,
                    visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    trailingIcon = {
                        IconButton(onClick = { showPassword = !showPassword }) {
                            Icon(
                                imageVector = if (showPassword) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                contentDescription = null
                            )
                        }
                    },
                    supportingText = if (tooShort) {
                        { Text(stringResource(R.string.backup_error_password_too_short, BackupFormat.MIN_PASSWORD_LENGTH)) }
                    } else null,
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = confirmPassword,
                    onValueChange = { confirmPassword = it },
                    label = { Text(stringResource(R.string.backup_confirm_password_label)) },
                    singleLine = true,
                    isError = mismatch,
                    visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    supportingText = if (mismatch) {
                        { Text(stringResource(R.string.backup_error_password_mismatch)) }
                    } else null,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val chars = password.toCharArray()
                    password = ""
                    confirmPassword = ""
                    onConfirm(chars)
                },
                enabled = isValid
            ) {
                Text(stringResource(R.string.backup_choose_location))
            }
        },
        dismissButton = {
            TextButton(onClick = {
                password = ""
                confirmPassword = ""
                onDismiss()
            }) {
                Text(stringResource(R.string.cancel))
            }
        }
    )
}

@Composable
fun RestoreBackupDialog(
    onDismiss: () -> Unit,
    onConfirm: (password: CharArray, mode: RestoreMode) -> Unit
) {
    var password by remember { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }
    var selectedMode by remember { mutableStateOf(RestoreMode.MERGE) }
    var replaceConfirmed by remember { mutableStateOf(false) }

    val canSubmit = password.isNotEmpty() &&
        (selectedMode == RestoreMode.MERGE || replaceConfirmed)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = stringResource(R.string.backup_restore_dialog_title),
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold)
            )
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text(stringResource(R.string.backup_password_label)) },
                    singleLine = true,
                    visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    trailingIcon = {
                        IconButton(onClick = { showPassword = !showPassword }) {
                            Icon(
                                imageVector = if (showPassword) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                contentDescription = null
                            )
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                )

                Text(
                    text = stringResource(R.string.backup_restore_mode_label),
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold)
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            selectedMode = RestoreMode.MERGE
                            replaceConfirmed = false
                        }
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    RadioButton(
                        selected = selectedMode == RestoreMode.MERGE,
                        onClick = {
                            selectedMode = RestoreMode.MERGE
                            replaceConfirmed = false
                        }
                    )
                    Column {
                        Text(
                            text = stringResource(R.string.backup_mode_merge_title),
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium)
                        )
                        Text(
                            text = stringResource(R.string.backup_mode_merge_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { selectedMode = RestoreMode.REPLACE }
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    RadioButton(
                        selected = selectedMode == RestoreMode.REPLACE,
                        onClick = { selectedMode = RestoreMode.REPLACE }
                    )
                    Column {
                        Text(
                            text = stringResource(R.string.backup_mode_replace_title),
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium)
                        )
                        Text(
                            text = stringResource(R.string.backup_mode_replace_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                if (selectedMode == RestoreMode.REPLACE) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { replaceConfirmed = !replaceConfirmed }
                            .padding(top = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(
                            checked = replaceConfirmed,
                            onCheckedChange = { replaceConfirmed = it }
                        )
                        Text(
                            text = stringResource(R.string.backup_mode_replace_confirm),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val chars = password.toCharArray()
                    password = ""
                    onConfirm(chars, selectedMode)
                },
                enabled = canSubmit
            ) {
                Text(stringResource(R.string.backup_restore_action))
            }
        },
        dismissButton = {
            TextButton(onClick = {
                password = ""
                onDismiss()
            }) {
                Text(stringResource(R.string.cancel))
            }
        }
    )
}

@Composable
private fun backupFailureMessage(reason: BackupFailureReason): String {
    return when (reason) {
        BackupFailureReason.EMPTY_PASSWORD -> stringResource(R.string.backup_error_empty_password)
        BackupFailureReason.PASSWORD_TOO_SHORT ->
            stringResource(R.string.backup_error_password_too_short, BackupFormat.MIN_PASSWORD_LENGTH)
        BackupFailureReason.INVALID_OR_CORRUPTED_FILE -> stringResource(R.string.backup_error_invalid_file)
        BackupFailureReason.WRONG_PASSWORD_OR_TAMPERED -> stringResource(R.string.backup_error_wrong_password)
        BackupFailureReason.INCOMPATIBLE_VERSION -> stringResource(R.string.backup_error_incompatible_version)
        BackupFailureReason.DATABASE_RESTORE_FAILED -> stringResource(R.string.backup_error_db_failed)
        BackupFailureReason.PREFERENCES_RESTORE_FAILED -> stringResource(R.string.backup_error_prefs_failed)
    }
}
