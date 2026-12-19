package com.ledgerly.android.presentation.ledger.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.ledgerly.android.R
import com.ledgerly.android.core.designsystem.ExpenseRed
import com.ledgerly.android.core.designsystem.IncomeGreen
import com.ledgerly.android.core.designsystem.components.LedgerlyButton
import com.ledgerly.android.domain.model.PaymentMode
import com.ledgerly.android.domain.model.TransactionType

@Composable
fun AddTransactionDialog(
    initialType: TransactionType,
    onDismiss: () -> Unit,
    onSave: (amount: Double, type: TransactionType, party: String, note: String, mode: PaymentMode) -> Unit
) {
    var amountText by remember { mutableStateOf("") }
    var partyName by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    var selectedMode by remember { mutableStateOf(PaymentMode.CASH) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    val invalidAmountError = stringResource(R.string.error_invalid_amount)

    val isCredit = initialType == TransactionType.CREDIT
    val titleText = if (isCredit) {
        stringResource(R.string.add_transaction_title_in)
    } else {
        stringResource(R.string.add_transaction_title_out)
    }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp)
            ) {
                Text(
                    text = titleText,
                    style = MaterialTheme.typography.headlineMedium,
                    color = if (isCredit) IncomeGreen else ExpenseRed
                )

                Spacer(modifier = Modifier.height(16.dp))

                // Amount input
                OutlinedTextField(
                    value = amountText,
                    onValueChange = {
                        amountText = it
                        errorMessage = null
                    },
                    label = { Text(stringResource(R.string.amount_label)) },
                    placeholder = { Text(stringResource(R.string.amount_hint)) },
                    textStyle = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    isError = errorMessage != null,
                    supportingText = errorMessage?.let { { Text(it) } },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    singleLine = true
                )

                Spacer(modifier = Modifier.height(12.dp))

                // Party name input
                OutlinedTextField(
                    value = partyName,
                    onValueChange = { partyName = it },
                    label = { Text(stringResource(R.string.party_name_label)) },
                    placeholder = { Text(stringResource(R.string.party_name_hint)) },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    singleLine = true
                )

                Spacer(modifier = Modifier.height(12.dp))

                // Note input
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    label = { Text(stringResource(R.string.note_label)) },
                    placeholder = { Text(stringResource(R.string.note_hint)) },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    maxLines = 2
                )

                Spacer(modifier = Modifier.height(16.dp))

                // Payment Mode Selection (large touch targets)
                Text(
                    text = stringResource(R.string.payment_mode_label),
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Spacer(modifier = Modifier.height(8.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    PaymentMode.entries.forEach { mode ->
                        val isSelected = mode == selectedMode
                        val label = when (mode) {
                            PaymentMode.CASH -> stringResource(R.string.payment_mode_cash)
                            PaymentMode.UPI -> stringResource(R.string.payment_mode_upi)
                            PaymentMode.BANK -> stringResource(R.string.payment_mode_bank)
                        }

                        FilterChip(
                            selected = isSelected,
                            onClick = { selectedMode = mode },
                            label = {
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.bodyLarge.copy(
                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal
                                    )
                                )
                            },
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                            shape = RoundedCornerShape(8.dp),
                            colors = FilterChipDefaults.filterChipColors()
                        )
                    }
                }

                Spacer(modifier = Modifier.height(24.dp))

                // Action buttons
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    OutlinedButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = 56.dp),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.cancel),
                            style = MaterialTheme.typography.titleMedium
                        )
                    }

                    LedgerlyButton(
                        onClick = {
                            val amount = amountText.toDoubleOrNull()
                            if (amount == null || amount <= 0.0) {
                                errorMessage = invalidAmountError
                                return@LedgerlyButton
                            }
                            onSave(amount, initialType, partyName, note, selectedMode)
                        },
                        modifier = Modifier.weight(1f),
                        containerColor = if (isCredit) IncomeGreen else ExpenseRed
                    ) {
                        Text(
                            text = stringResource(R.string.save_transaction),
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                        )
                    }
                }
            }
        }
    }
}
