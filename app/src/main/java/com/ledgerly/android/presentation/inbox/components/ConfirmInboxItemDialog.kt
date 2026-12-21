package com.ledgerly.android.presentation.inbox.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.ledgerly.android.R
import com.ledgerly.android.core.designsystem.LedgerlyTheme
import com.ledgerly.android.core.designsystem.components.LedgerlyButton
import com.ledgerly.android.core.localization.Formatters
import com.ledgerly.android.core.parser.dedup.DuplicateMatchConfidence
import com.ledgerly.android.core.parser.model.TransactionDirection
import com.ledgerly.android.domain.model.PaymentMode
import com.ledgerly.android.presentation.inbox.InboxItemUiModel

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ConfirmInboxItemDialog(
    uiModel: InboxItemUiModel,
    isProcessing: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (partyName: String?, note: String?, paymentMode: PaymentMode?) -> Unit
) {
    val ext = LedgerlyTheme.colors
    val item = uiModel.item
    var partyName by remember(item.id) { mutableStateOf(item.partyName.orEmpty()) }
    var note by remember(item.id) { mutableStateOf("") }
    // Never preselect an unverified payment mode when mappedPaymentMode is null
    var selectedMode by remember(item.id) { mutableStateOf(uiModel.mappedPaymentMode) }

    val isCredit = item.direction == TransactionDirection.CREDIT
    val accentColor = if (isCredit) ext.income else ext.expense
    val containerColor = if (isCredit) ext.incomeContainer else ext.expenseContainer
    val canSubmit = !isProcessing && selectedMode != null
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
        shape = MaterialTheme.shapes.large
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = stringResource(R.string.inbox_confirm_dialog_title),
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onSurface
            )

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(MaterialTheme.shapes.medium)
                    .background(containerColor)
                    .padding(14.dp)
            ) {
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
                            .clip(MaterialTheme.shapes.small)
                            .background(ext.warningContainer)
                            .padding(12.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Icon(
                            imageVector = Icons.Default.Warning,
                            contentDescription = null,
                            tint = ext.onWarningContainer,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = stringResource(resId),
                            style = MaterialTheme.typography.bodyMedium,
                            color = ext.onWarningContainer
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
                shape = MaterialTheme.shapes.small,
                singleLine = true
            )

            OutlinedTextField(
                value = note,
                onValueChange = { note = it },
                label = { Text(stringResource(R.string.note_label)) },
                placeholder = { Text(stringResource(R.string.note_hint)) },
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.small,
                singleLine = true
            )

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = stringResource(R.string.payment_mode_label),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )

                if (uiModel.requiresExplicitPaymentModeSelection && selectedMode == null) {
                    Text(
                        text = stringResource(R.string.inbox_confirm_payment_mode_required),
                        style = MaterialTheme.typography.bodyMedium,
                        color = ext.expense
                    )
                }

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    PaymentMode.entries.forEach { mode ->
                        val label = when (mode) {
                            PaymentMode.CASH -> stringResource(R.string.payment_mode_cash)
                            PaymentMode.UPI -> stringResource(R.string.payment_mode_upi)
                            PaymentMode.BANK -> stringResource(R.string.payment_mode_bank)
                        }
                        FilterChip(
                            selected = selectedMode == mode,
                            onClick = { selectedMode = mode },
                            label = { Text(label, style = MaterialTheme.typography.labelLarge) },
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(4.dp))

            LedgerlyButton(
                onClick = {
                    onConfirm(
                        partyName.trim().takeIf { it.isNotEmpty() },
                        note.trim().takeIf { it.isNotEmpty() },
                        selectedMode
                    )
                },
                enabled = canSubmit,
                containerColor = accentColor,
                contentColor = if (isCredit) ext.onIncome else ext.onExpense
            ) {
                Text(
                    text = stringResource(R.string.inbox_confirm_button),
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                )
            }

            OutlinedButton(
                onClick = onDismiss,
                enabled = !isProcessing,
                shape = MaterialTheme.shapes.medium,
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
