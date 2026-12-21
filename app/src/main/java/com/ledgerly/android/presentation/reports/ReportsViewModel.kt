package com.ledgerly.android.presentation.reports

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ledgerly.android.core.reports.PdfReportGenerator
import com.ledgerly.android.core.reports.PdfReportLabels
import com.ledgerly.android.core.reports.ReportAggregator
import com.ledgerly.android.core.reports.ReportPeriodCalculator
import com.ledgerly.android.domain.model.FinancialReport
import com.ledgerly.android.domain.model.ReportPeriodRange
import com.ledgerly.android.domain.model.ReportPeriodType
import com.ledgerly.android.domain.repository.TransactionRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

data class PeriodSelectionState(
    val type: ReportPeriodType = ReportPeriodType.DAILY,
    val anchorTimeMs: Long = System.currentTimeMillis(),
    val customStartMs: Long = System.currentTimeMillis(),
    val customEndMs: Long = System.currentTimeMillis()
) {
    fun toRange(): ReportPeriodRange = ReportPeriodCalculator.calculateRange(
        type = type,
        anchorTimeMs = anchorTimeMs,
        customStartMs = customStartMs,
        customEndMs = customEndMs
    )
}

data class ReportsUiState(
    val isLoading: Boolean = true,
    val selection: PeriodSelectionState = PeriodSelectionState(),
    val report: FinancialReport = FinancialReport(period = PeriodSelectionState().toRange()),
    val isExportingPdf: Boolean = false
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class ReportsViewModel @Inject constructor(
    private val transactionRepository: TransactionRepository,
    private val pdfReportGenerator: PdfReportGenerator
) : ViewModel() {

    private val selectionFlow = MutableStateFlow(PeriodSelectionState())
    private val exportingFlow = MutableStateFlow(false)

    val uiState: StateFlow<ReportsUiState> = selectionFlow
        .flatMapLatest { selection ->
            val range = selection.toRange()
            transactionRepository.getTransactionsInRange(range.startInclusiveMs, range.endExclusiveMs)
                .map { transactions ->
                    val report = ReportAggregator.aggregate(range, transactions)
                    ReportsUiState(
                        isLoading = false,
                        selection = selection,
                        report = report,
                        isExportingPdf = exportingFlow.value
                    )
                }
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = ReportsUiState()
        )

    fun selectPeriodType(type: ReportPeriodType) {
        selectionFlow.update { it.copy(type = type) }
    }

    fun stepPeriod(delta: Int) {
        selectionFlow.update { current ->
            val nextAnchor = ReportPeriodCalculator.stepAnchor(
                type = current.type,
                currentAnchorMs = current.anchorTimeMs,
                delta = delta
            )
            current.copy(anchorTimeMs = nextAnchor)
        }
    }

    fun setCustomStartDate(startMs: Long) {
        selectionFlow.update { current ->
            current.copy(
                type = ReportPeriodType.CUSTOM,
                customStartMs = startMs
            )
        }
    }

    fun setCustomEndDate(endMs: Long) {
        selectionFlow.update { current ->
            current.copy(
                type = ReportPeriodType.CUSTOM,
                customEndMs = endMs
            )
        }
    }

    fun exportPdf(
        labels: PdfReportLabels,
        onUriReady: (Uri) -> Unit,
        onError: () -> Unit
    ) {
        if (exportingFlow.value) return
        val currentReport = uiState.value.report
        exportingFlow.value = true
        viewModelScope.launch {
            try {
                val uri = withContext(Dispatchers.IO) {
                    pdfReportGenerator.generateAndGetUri(currentReport, labels)
                }
                onUriReady(uri)
            } catch (_: Exception) {
                onError()
            } finally {
                exportingFlow.value = false
            }
        }
    }
}
