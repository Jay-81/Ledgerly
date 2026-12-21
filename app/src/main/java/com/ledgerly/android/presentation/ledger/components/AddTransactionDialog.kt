package com.ledgerly.android.presentation.ledger.components

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.text.format.DateFormat
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccessTime
import androidx.compose.material.icons.filled.CalendarToday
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.ledgerly.android.R
import com.ledgerly.android.core.designsystem.LedgerlyTheme
import com.ledgerly.android.core.designsystem.components.LedgerlyButton
import com.ledgerly.android.domain.model.PaymentMode
import com.ledgerly.android.domain.model.Transaction
import com.ledgerly.android.domain.model.TransactionType
import com.ledgerly.android.presentation.ledger.LedgerViewModel
import java.math.BigDecimal
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AddTransactionDialog(
    initialType: TransactionType,
    existingTransaction: Transaction? = null,
    initialTimestampMillis: Long = System.currentTimeMillis(),
    onDismiss: () -> Unit,
    onSave: (amountText: String, type: TransactionType, party: String, note: String, mode: PaymentMode, timestampMillis: Long) -> Unit
) {
    val ext = LedgerlyTheme.colors
    val context = LocalContext.current
    val initialAmount = remember(existingTransaction) {
        existingTransaction?.let {
            BigDecimal(it.amountInPaise).movePointLeft(2).stripTrailingZeros().toPlainString()
        }.orEmpty()
    }

    var selectedType by remember(existingTransaction, initialType) {
        mutableStateOf(existingTransaction?.type ?: initialType)
    }
    var amountText by remember(existingTransaction) { mutableStateOf(initialAmount) }
    var partyName by remember(existingTransaction) { mutableStateOf(existingTransaction?.partyName.orEmpty()) }
    var note by remember(existingTransaction) { mutableStateOf(existingTransaction?.note.orEmpty()) }
    var selectedMode by remember(existingTransaction) {
        mutableStateOf(existingTransaction?.paymentMode ?: PaymentMode.CASH)
    }
    var selectedTimestampMs by remember(existingTransaction, initialTimestampMillis) {
        mutableStateOf(existingTransaction?.timestamp ?: initialTimestampMillis)
    }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    val invalidAmountError = stringResource(R.string.error_invalid_amount)

    val isCredit = selectedType == TransactionType.CREDIT
    val accentColor = if (isCredit) ext.income else ext.expense
    val titleText = when {
        existingTransaction != null -> stringResource(R.string.transaction_edit_title)
        isCredit -> stringResource(R.string.add_transaction_title_in)
        else -> stringResource(R.string.add_transaction_title_out)
    }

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
                .imePadding()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = titleText,
                style = MaterialTheme.typography.headlineMedium,
                color = accentColor
            )

            // Allow switching direction cleanly when creating or editing
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    selected = selectedType == TransactionType.CREDIT,
                    onClick = { selectedType = TransactionType.CREDIT },
                    label = { Text(stringResource(R.string.cash_in), style = MaterialTheme.typography.labelLarge) },
                    modifier = Modifier.weight(1f).defaultMinSize(minHeight = 48.dp),
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = ext.incomeContainer,
                        selectedLabelColor = ext.income
                    )
                )
                FilterChip(
                    selected = selectedType == TransactionType.DEBIT,
                    onClick = { selectedType = TransactionType.DEBIT },
                    label = { Text(stringResource(R.string.cash_out), style = MaterialTheme.typography.labelLarge) },
                    modifier = Modifier.weight(1f).defaultMinSize(minHeight = 48.dp),
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = ext.expenseContainer,
                        selectedLabelColor = ext.expense
                    )
                )
            }

            OutlinedTextField(
                value = amountText,
                onValueChange = { input ->
                    val filtered = sanitizeDecimalAmountInput(input)
                    if (filtered != null) {
                        amountText = filtered
                        errorMessage = null
                    }
                },
                label = { Text(stringResource(R.string.amount_label)) },
                placeholder = { Text(stringResource(R.string.amount_hint)) },
                prefix = { Text("₹ ", style = MaterialTheme.typography.headlineMedium) },
                textStyle = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Decimal,
                    imeAction = ImeAction.Next
                ),
                isError = errorMessage != null,
                supportingText = errorMessage?.let { { Text(it) } },
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.small,
                singleLine = true
            )

            OutlinedTextField(
                value = partyName,
                onValueChange = { partyName = it },
                label = {
                    Text(
                        stringResource(
                            if (isCredit) R.string.party_name_customer_label
                            else R.string.party_name_supplier_label
                        )
                    )
                },
                placeholder = { Text(stringResource(R.string.party_name_hint)) },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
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

            Text(
                text = stringResource(R.string.transaction_detail_date),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )

            val dateFormatter = remember { SimpleDateFormat("dd MMM yyyy", Locale.getDefault()) }
            val timeFormatter = remember { SimpleDateFormat("hh:mm a", Locale.getDefault()) }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = {
                        val cal = Calendar.getInstance().apply { timeInMillis = selectedTimestampMs }
                        DatePickerDialog(
                            context,
                            { _, year, month, day ->
                                val updated = Calendar.getInstance().apply {
                                    timeInMillis = selectedTimestampMs
                                    set(Calendar.YEAR, year)
                                    set(Calendar.MONTH, month)
                                    set(Calendar.DAY_OF_MONTH, day)
                                }
                                selectedTimestampMs = updated.timeInMillis
                            },
                            cal.get(Calendar.YEAR),
                            cal.get(Calendar.MONTH),
                            cal.get(Calendar.DAY_OF_MONTH)
                        ).show()
                    },
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier.weight(1f).defaultMinSize(minHeight = 48.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.CalendarToday,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(text = dateFormatter.format(Date(selectedTimestampMs)))
                }

                OutlinedButton(
                    onClick = {
                        val cal = Calendar.getInstance().apply { timeInMillis = selectedTimestampMs }
                        TimePickerDialog(
                            context,
                            { _, hourOfDay, minute ->
                                val updated = Calendar.getInstance().apply {
                                    timeInMillis = selectedTimestampMs
                                    set(Calendar.HOUR_OF_DAY, hourOfDay)
                                    set(Calendar.MINUTE, minute)
                                    set(Calendar.SECOND, 0)
                                    set(Calendar.MILLISECOND, 0)
                                }
                                selectedTimestampMs = updated.timeInMillis
                            },
                            cal.get(Calendar.HOUR_OF_DAY),
                            cal.get(Calendar.MINUTE),
                            DateFormat.is24HourFormat(context)
                        ).show()
                    },
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier.weight(1f).defaultMinSize(minHeight = 48.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.AccessTime,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(text = timeFormatter.format(Date(selectedTimestampMs)))
                }
            }

            Text(
                text = stringResource(R.string.payment_mode_label),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )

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

            Spacer(modifier = Modifier.height(4.dp))

            LedgerlyButton(
                onClick = {
                    val paise = LedgerViewModel.parseRupeesToPaise(amountText)
                    if (paise == null) {
                        errorMessage = invalidAmountError
                    } else {
                        onSave(amountText, selectedType, partyName, note, selectedMode, selectedTimestampMs)
                    }
                },
                containerColor = accentColor,
                contentColor = if (isCredit) ext.onIncome else ext.onExpense
            ) {
                Text(
                    text = stringResource(R.string.save_transaction),
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                )
            }

            OutlinedButton(
                onClick = onDismiss,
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

private fun sanitizeDecimalAmountInput(input: String): String? {
    if (input.isEmpty()) return ""
    var seenDot = false
    var decimals = 0
    val sb = StringBuilder(input.length)
    for (ch in input) {
        when {
            ch.isDigit() -> {
                if (seenDot) {
                    if (decimals >= 2) return null
                    decimals++
                }
                sb.append(ch)
            }
            ch == '.' && !seenDot -> {
                seenDot = true
                if (sb.isEmpty()) sb.append('0')
                sb.append('.')
            }
            else -> return null
        }
    }
    return sb.toString()
}
