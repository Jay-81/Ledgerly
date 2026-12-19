package com.ledgerly.android.presentation.inbox.components

import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.ledgerly.android.R
import com.ledgerly.android.core.designsystem.ExpenseRed
import com.ledgerly.android.core.designsystem.IncomeGreen
import com.ledgerly.android.core.designsystem.PrimaryBlue
import com.ledgerly.android.core.designsystem.components.LedgerlyButton
import com.ledgerly.android.core.localization.Formatters
import com.ledgerly.android.core.parser.dedup.DuplicateMatchConfidence
import com.ledgerly.android.core.parser.model.TransactionDirection
import com.ledgerly.android.domain.model.PaymentMode
import com.ledgerly.android.presentation.inbox.InboxItemUiModel

private val DialogWarningBg = Color(0xFFFFF4D6)
private val DialogWarningFg = Color(0xFF5C3D00)

@Composable
fun ConfirmInboxItemDialog(
    uiModel: InboxItemUiModel,
    isProcessing: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (partyName: String?, note: String?, paymentMode: PaymentMode?) -> Unit
) {
    val item = uiModel.item
    var partyName by remember(item.id) { mutableStateOf(item.partyName.orEmpty()) }
    var note by remember(item.id) { mutableStateOf("") }
    // Never preselect an unverified payment mode when mappedPaymentMode is null
    var selectedMode by remember(item.id) { mutableStateOf(uiModel.mappedPaymentMode) }

    val isCredit = item.direction == TransactionDirection.CREDIT
    val accentColor = if (isCredit) IncomeGreen else ExpenseRed
    val canSubmit = !isProcessing && selectedMode != null

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = stringResource(R.string.inbox_confirm_dialog_title),
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )

                // Clear direction and amount display
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (isCredit) {
                            stringResource(R.string.inbox_direction_received)
                        } else {
                            stringResource(R.string.inbox_direction_paid)
                        },
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = accentColor
                    )

                    item.amountInPaise?.let { paise ->
                        Text(
                            text = Formatters.formatPaiseToInr(paise),
                            style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                            color = accentColor
                        )
                    }
                }

                if (uiModel.isSuspectedDuplicate) {
                    val warningRes = when (item.duplicateConfidence) {
                        DuplicateMatchConfidence.SUSPECTED_CROSS_CHANNEL -> R.string.inbox_duplicate_warning_cross_channel
                        DuplicateMatchConfidence.SUSPECTED_FINGERPRINT -> R.string.inbox_duplicate_warning_fingerprint
                        DuplicateMatchConfidence.HIGH_CONFIDENCE_EXACT -> R.string.inbox_duplicate_warning_exact
                        DuplicateMatchConfidence.NONE -> null
                    }
                    warningRes?.let { resId ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(DialogWarningBg)
                                .padding(10.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            Icon(
                                imageVector = Icons.Default.Warning,
                                contentDescription = null,
                                tint = DialogWarningFg,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = stringResource(resId),
                                style = MaterialTheme.typography.bodyMedium,
                                color = DialogWarningFg
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = partyName,
                    onValueChange = { partyName = it },
                    label = { Text(stringResource(R.string.party_name_label)) },
                    placeholder = { Text(stringResource(R.string.party_name_hint)) },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    singleLine = true
                )

                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    label = { Text(stringResource(R.string.note_label)) },
                    placeholder = { Text(stringResource(R.string.note_hint)) },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    singleLine = true
                )

                // Payment Mode Selection
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = if (uiModel.requiresExplicitPaymentModeSelection) {
                            stringResource(R.string.inbox_confirm_payment_mode_required)
                        } else {
                            stringResource(R.string.payment_mode_label)
                        },
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = if (uiModel.requiresExplicitPaymentModeSelection && selectedMode == null) {
                            ExpenseRed
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        }
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        PaymentMode.entries.forEach { mode ->
                            val labelRes = when (mode) {
                                PaymentMode.CASH -> R.string.payment_mode_cash
                                PaymentMode.UPI -> R.string.payment_mode_upi
                                PaymentMode.BANK -> R.string.payment_mode_bank
                            }
                            FilterChip(
                                selected = selectedMode == mode,
                                onClick = { selectedMode = mode },
                                label = { Text(stringResource(labelRes)) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = PrimaryBlue.copy(alpha = 0.15f),
                                    selectedLabelColor = PrimaryBlue
                                ),
                                modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(4.dp))

                LedgerlyButton(
                    onClick = { onConfirm(partyName, note, selectedMode) },
                    enabled = canSubmit,
                    containerColor = accentColor
                ) {
                    Text(
                        text = stringResource(R.string.inbox_confirm_button),
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                    )
                }

                OutlinedButton(
                    onClick = onDismiss,
                    enabled = !isProcessing,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp)
                ) {
                    Text(
                        text = stringResource(R.string.cancel),
                        style = MaterialTheme.typography.titleMedium
                    )
                }
            }
        }
    }
}
