package com.ledgerly.android.presentation.ledger

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Assessment
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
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
import androidx.hilt.navigation.compose.hiltViewModel
import com.ledgerly.android.R
import com.ledgerly.android.core.designsystem.LedgerlyTheme
import com.ledgerly.android.core.designsystem.components.LedgerlyButton
import com.ledgerly.android.core.designsystem.components.LedgerlyEmptyState
import com.ledgerly.android.domain.model.Transaction
import com.ledgerly.android.domain.model.TransactionType
import com.ledgerly.android.presentation.ledger.components.AddTransactionDialog
import com.ledgerly.android.presentation.ledger.components.DailyDateHeader
import com.ledgerly.android.presentation.ledger.components.DailySummaryStrip
import com.ledgerly.android.presentation.ledger.components.LedgerCalendarDialog
import com.ledgerly.android.presentation.ledger.components.TransactionDetailSheet
import com.ledgerly.android.presentation.ledger.components.TransactionItemRow

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LedgerScreen(
    onNavigateToLanguageSelection: () -> Unit,
    onNavigateToInbox: () -> Unit,
    onNavigateToReports: () -> Unit = {},
    viewModel: LedgerViewModel = hiltViewModel()
) {
    val selectedDateStartMs by viewModel.selectedDateStartMs.collectAsState()
    val visibleMonthAnchorMs by viewModel.visibleMonthAnchorMs.collectAsState()
    val isTodaySelected by viewModel.isTodaySelected.collectAsState()
    val dailyTransactions by viewModel.dailyTransactions.collectAsState()
    val dailySummary by viewModel.dailySummary.collectAsState()
    val daysWithTransactions by viewModel.daysWithTransactionsInVisibleMonth.collectAsState()
    val ext = LedgerlyTheme.colors

    var activeDialogType by remember { mutableStateOf<TransactionType?>(null) }
    var selectedTransactionForDetail by remember { mutableStateOf<Transaction?>(null) }
    var editingTransaction by remember { mutableStateOf<Transaction?>(null) }
    var showCalendarDialog by remember { mutableStateOf(false) }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = stringResource(R.string.app_name),
                            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .clip(MaterialTheme.shapes.extraSmall)
                                .background(ext.incomeContainer)
                                .padding(horizontal = 8.dp, vertical = 3.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(ext.income)
                            )
                            Spacer(modifier = Modifier.width(5.dp))
                            Text(
                                text = stringResource(R.string.offline_badge),
                                style = MaterialTheme.typography.labelMedium,
                                color = ext.onIncomeContainer
                            )
                        }
                    }
                },
                actions = {
                    IconButton(
                        onClick = {
                            viewModel.setVisibleCalendarMonth(selectedDateStartMs)
                            showCalendarDialog = true
                        }
                    ) {
                        Icon(
                            imageVector = Icons.Default.CalendarMonth,
                            contentDescription = stringResource(R.string.daily_open_calendar),
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                    IconButton(onClick = onNavigateToReports) {
                        Icon(
                            imageVector = Icons.Default.Assessment,
                            contentDescription = stringResource(R.string.reports_title),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                )
            )
        },
        bottomBar = {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surface)
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                LedgerlyButton(
                    onClick = { activeDialogType = TransactionType.CREDIT },
                    modifier = Modifier.weight(1f),
                    containerColor = ext.income,
                    contentColor = ext.onIncome
                ) {
                    Text(
                        text = stringResource(R.string.cash_in),
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        maxLines = 2
                    )
                }

                LedgerlyButton(
                    onClick = { activeDialogType = TransactionType.DEBIT },
                    modifier = Modifier.weight(1f),
                    containerColor = ext.expense,
                    contentColor = ext.onExpense
                ) {
                    Text(
                        text = stringResource(R.string.cash_out),
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        maxLines = 2
                    )
                }
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 16.dp)
        ) {
            Spacer(modifier = Modifier.height(4.dp))

            DailyDateHeader(
                selectedDateStartMs = selectedDateStartMs,
                isTodaySelected = isTodaySelected,
                onPreviousDay = { viewModel.stepDay(-1) },
                onNextDay = { viewModel.stepDay(1) },
                onOpenCalendar = {
                    viewModel.setVisibleCalendarMonth(selectedDateStartMs)
                    showCalendarDialog = true
                },
                onJumpToToday = { viewModel.selectToday() }
            )

            Spacer(modifier = Modifier.height(10.dp))

            DailySummaryStrip(summary = dailySummary)

            Spacer(modifier = Modifier.height(14.dp))

            if (dailyTransactions.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentAlignment = Alignment.Center
                ) {
                    LedgerlyEmptyState(
                        icon = Icons.AutoMirrored.Filled.MenuBook,
                        title = stringResource(R.string.daily_empty_title),
                        subtitle = stringResource(R.string.daily_empty_subtitle)
                    )
                }
            } else {
                Text(
                    text = stringResource(R.string.daily_register_header, dailyTransactions.size),
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 8.dp)
                )

                LazyColumn(
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(bottom = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(
                        items = dailyTransactions,
                        key = { it.id }
                    ) { transaction ->
                        TransactionItemRow(
                            transaction = transaction,
                            showTimeOnly = true,
                            onClick = { selectedTransactionForDetail = transaction }
                        )
                    }
                }
            }
        }
    }

    if (showCalendarDialog) {
        LedgerCalendarDialog(
            selectedDateStartMs = selectedDateStartMs,
            visibleMonthAnchorMs = visibleMonthAnchorMs,
            daysWithTransactions = daysWithTransactions,
            onPreviousMonth = { viewModel.stepVisibleCalendarMonth(-1) },
            onNextMonth = { viewModel.stepVisibleCalendarMonth(1) },
            onSelectDate = { viewModel.selectDate(it) },
            onJumpToToday = { viewModel.selectToday() },
            onDismiss = { showCalendarDialog = false }
        )
    }

    selectedTransactionForDetail?.let { detailTx ->
        TransactionDetailSheet(
            transaction = detailTx,
            onDismiss = { selectedTransactionForDetail = null },
            onEdit = {
                selectedTransactionForDetail = null
                editingTransaction = detailTx
            },
            onDelete = {
                viewModel.deleteTransaction(detailTx)
                selectedTransactionForDetail = null
            }
        )
    }

    activeDialogType?.let { type ->
        val defaultTimestamp = remember(selectedDateStartMs, type) {
            viewModel.defaultTimestampForSelectedDate()
        }
        AddTransactionDialog(
            initialType = type,
            initialTimestampMillis = defaultTimestamp,
            onDismiss = { activeDialogType = null },
            onSave = { amountText, txType, party, note, mode, timestampMs ->
                viewModel.recordTransactionFromInput(amountText, txType, party, note, mode, timestampMs)
                activeDialogType = null
            }
        )
    }

    editingTransaction?.let { existing ->
        AddTransactionDialog(
            initialType = existing.type,
            existingTransaction = existing,
            onDismiss = { editingTransaction = null },
            onSave = { amountText, txType, party, note, mode, timestampMs ->
                viewModel.updateTransactionFromInput(existing, amountText, txType, party, note, mode, timestampMs)
                editingTransaction = null
            }
        )
    }
}
