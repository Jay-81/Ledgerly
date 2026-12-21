package com.ledgerly.android.presentation.reports

import android.app.DatePickerDialog
import android.content.Intent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.CalendarToday
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.ledgerly.android.R
import com.ledgerly.android.core.designsystem.LedgerlyTheme
import com.ledgerly.android.core.designsystem.components.LedgerlyButton
import com.ledgerly.android.core.designsystem.components.LedgerlyEmptyState
import com.ledgerly.android.core.localization.Formatters
import com.ledgerly.android.core.reports.PdfReportLabels
import com.ledgerly.android.domain.model.FinancialReport
import com.ledgerly.android.domain.model.ReportPeriodType
import com.ledgerly.android.presentation.ledger.components.TransactionItemRow
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ReportsScreen(
    onNavigateBack: () -> Unit,
    viewModel: ReportsViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsState()
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    val pdfLabels = PdfReportLabels(
        brandTitle = stringResource(R.string.app_name),
        documentTitle = stringResource(R.string.reports_pdf_statement_title),
        periodPrefix = stringResource(R.string.reports_pdf_period),
        dateRangePrefix = stringResource(R.string.reports_pdf_date_range),
        generatedPrefix = stringResource(R.string.reports_pdf_generated),
        summaryTitle = stringResource(R.string.reports_summary_title),
        moneyReceivedLabel = stringResource(R.string.reports_money_received),
        moneySpentLabel = stringResource(R.string.reports_money_spent),
        differenceLabel = stringResource(R.string.reports_difference),
        totalEntriesLabel = stringResource(R.string.reports_entries_label),
        ledgerDisclaimer = stringResource(R.string.reports_ledger_disclaimer),
        registerTitle = stringResource(R.string.reports_register_title),
        colDate = stringResource(R.string.reports_pdf_col_date),
        colTime = stringResource(R.string.reports_pdf_col_time),
        colName = stringResource(R.string.reports_pdf_col_name),
        colReason = stringResource(R.string.reports_pdf_col_reason),
        colDirection = stringResource(R.string.reports_pdf_col_type),
        colMethod = stringResource(R.string.payment_mode_label),
        colAmount = stringResource(R.string.amount_label),
        directionCashIn = stringResource(R.string.reports_dir_cash_in),
        directionCashOut = stringResource(R.string.reports_dir_cash_out),
        modeCash = stringResource(R.string.payment_mode_cash),
        modeUpi = stringResource(R.string.payment_mode_upi),
        modeBank = stringResource(R.string.payment_mode_bank),
        noEntriesText = stringResource(R.string.reports_empty_subtitle),
        pagePrefix = stringResource(R.string.reports_pdf_page)
    )
    val shareChooserTitle = stringResource(R.string.reports_share_chooser_title)
    val pdfErrorMsg = stringResource(R.string.reports_pdf_error)

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = stringResource(R.string.reports_title_simple),
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold)
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.inbox_navigate_back)
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                )
            )
        }
    ) { innerPadding ->
        if (uiState.isLoading) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator()
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // 1. Period Options: Daily, Weekly, Monthly, Yearly, Custom
                item {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val periods = listOf(
                            ReportPeriodType.DAILY to R.string.reports_period_daily,
                            ReportPeriodType.WEEKLY to R.string.reports_period_weekly,
                            ReportPeriodType.MONTHLY to R.string.reports_period_monthly,
                            ReportPeriodType.YEARLY to R.string.reports_period_yearly,
                            ReportPeriodType.CUSTOM to R.string.reports_period_custom
                        )
                        periods.forEach { (type, labelRes) ->
                            FilterChip(
                                selected = uiState.selection.type == type,
                                onClick = { viewModel.selectPeriodType(type) },
                                label = {
                                    Text(
                                        text = stringResource(labelRes),
                                        style = MaterialTheme.typography.labelLarge
                                    )
                                },
                                modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                    selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            )
                        }
                    }
                }

                // 2. Period Stepper or Custom From/To Pickers
                item {
                    if (uiState.selection.type == ReportPeriodType.CUSTOM) {
                        CustomDateRangeBar(
                            startMs = uiState.selection.customStartMs,
                            endMs = uiState.selection.customEndMs,
                            onStartSelected = { viewModel.setCustomStartDate(it) },
                            onEndSelected = { viewModel.setCustomEndDate(it) }
                        )
                    } else {
                        PeriodStepperBar(
                            label = uiState.report.period.label,
                            onPrevious = { viewModel.stepPeriod(-1) },
                            onNext = { viewModel.stepPeriod(1) }
                        )
                    }
                }

                // 3. Simple Merchant Summary (Money Received, Money Spent, Difference)
                item {
                    SimpleStatementSummaryCard(report = uiState.report)
                }

                // 4. Primary Action: Export PDF
                item {
                    LedgerlyButton(
                        onClick = {
                            viewModel.exportPdf(
                                labels = pdfLabels,
                                onUriReady = { uri ->
                                    val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                        type = "application/pdf"
                                        putExtra(Intent.EXTRA_STREAM, uri)
                                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                    }
                                    context.startActivity(Intent.createChooser(shareIntent, shareChooserTitle))
                                },
                                onError = {
                                    scope.launch { snackbarHostState.showSnackbar(pdfErrorMsg) }
                                }
                            )
                        },
                        enabled = !uiState.isExportingPdf,
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    ) {
                        Icon(imageVector = Icons.Default.PictureAsPdf, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.reports_export_pdf),
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                        )
                    }
                }

                // 5. Chronological Entries Included in Statement
                item {
                    Text(
                        text = stringResource(R.string.reports_register_title),
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                if (uiState.report.transactions.isEmpty()) {
                    item {
                        LedgerlyEmptyState(
                            icon = Icons.AutoMirrored.Filled.MenuBook,
                            title = stringResource(R.string.reports_empty_title),
                            subtitle = stringResource(R.string.reports_empty_subtitle)
                        )
                    }
                } else {
                    items(
                        items = uiState.report.transactions,
                        key = { it.id }
                    ) { tx ->
                        TransactionItemRow(transaction = tx)
                    }
                }
            }
        }
    }
}

@Composable
private fun PeriodStepperBar(
    label: String,
    onPrevious: () -> Unit,
    onNext: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            IconButton(
                onClick = onPrevious,
                modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                    contentDescription = stringResource(R.string.reports_previous_period)
                )
            }
            Text(
                text = label,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
                modifier = Modifier.weight(1f)
            )
            IconButton(
                onClick = onNext,
                modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = stringResource(R.string.reports_next_period)
                )
            }
        }
    }
}

@Composable
private fun CustomDateRangeBar(
    startMs: Long,
    endMs: Long,
    onStartSelected: (Long) -> Unit,
    onEndSelected: (Long) -> Unit
) {
    val context = LocalContext.current
    val fmt = remember { SimpleDateFormat("dd MMM yyyy", Locale.getDefault()) }

    fun showDatePicker(initialMs: Long, onPicked: (Long) -> Unit) {
        val cal = Calendar.getInstance().apply { timeInMillis = initialMs }
        DatePickerDialog(
            context,
            { _, year, month, day ->
                val picked = Calendar.getInstance().apply {
                    set(year, month, day, 0, 0, 0)
                    set(Calendar.MILLISECOND, 0)
                }
                onPicked(picked.timeInMillis)
            },
            cal.get(Calendar.YEAR),
            cal.get(Calendar.MONTH),
            cal.get(Calendar.DAY_OF_MONTH)
        ).show()
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        OutlinedButton(
            onClick = { showDatePicker(startMs, onStartSelected) },
            shape = MaterialTheme.shapes.small,
            modifier = Modifier.weight(1f).defaultMinSize(minHeight = 48.dp)
        ) {
            Icon(imageVector = Icons.Default.CalendarToday, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = "${stringResource(R.string.reports_from_label)}: ${fmt.format(Date(minOf(startMs, endMs)))}",
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        OutlinedButton(
            onClick = { showDatePicker(endMs, onEndSelected) },
            shape = MaterialTheme.shapes.small,
            modifier = Modifier.weight(1f).defaultMinSize(minHeight = 48.dp)
        ) {
            Icon(imageVector = Icons.Default.CalendarToday, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = "${stringResource(R.string.reports_to_label)}: ${fmt.format(Date(maxOf(startMs, endMs)))}",
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun SimpleStatementSummaryCard(report: FinancialReport) {
    val ext = LedgerlyTheme.colors
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = ext.heroCardBg),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.reports_difference),
                    style = MaterialTheme.typography.titleMedium,
                    color = ext.heroCardSubtleFg
                )
                Text(
                    text = stringResource(R.string.reports_entries_count, report.transactionCount),
                    style = MaterialTheme.typography.labelMedium,
                    color = ext.heroCardSubtleFg
                )
            }
            Spacer(modifier = Modifier.height(6.dp))
            val isNegative = report.netBalancePaise < 0
            Text(
                text = Formatters.formatPaiseToInr(report.netBalancePaise),
                style = MaterialTheme.typography.displaySmall,
                color = if (isNegative) ext.expense else ext.income
            )
            Spacer(modifier = Modifier.height(14.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(MaterialTheme.shapes.medium)
                        .background(ext.incomeContainer)
                        .padding(12.dp)
                ) {
                    Column {
                        Text(
                            text = stringResource(R.string.reports_money_received),
                            style = MaterialTheme.typography.bodyMedium,
                            color = ext.onIncomeContainer
                        )
                        Text(
                            text = "+ " + Formatters.formatPaiseToInr(report.totalCreditPaise),
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = ext.income
                        )
                    }
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(MaterialTheme.shapes.medium)
                        .background(ext.expenseContainer)
                        .padding(12.dp)
                ) {
                    Column {
                        Text(
                            text = stringResource(R.string.reports_money_spent),
                            style = MaterialTheme.typography.bodyMedium,
                            color = ext.onExpenseContainer
                        )
                        Text(
                            text = "- " + Formatters.formatPaiseToInr(report.totalDebitPaise),
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = ext.expense
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = stringResource(R.string.reports_ledger_disclaimer),
                style = MaterialTheme.typography.bodyMedium,
                color = ext.heroCardSubtleFg
            )
        }
    }
}
