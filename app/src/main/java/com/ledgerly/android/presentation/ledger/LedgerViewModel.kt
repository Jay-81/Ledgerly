package com.ledgerly.android.presentation.ledger

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ledgerly.android.core.reports.ReportPeriodCalculator
import com.ledgerly.android.domain.model.LedgerSummary
import com.ledgerly.android.domain.model.PaymentMode
import com.ledgerly.android.domain.model.ReportPeriodType
import com.ledgerly.android.domain.model.Transaction
import com.ledgerly.android.domain.model.TransactionType
import com.ledgerly.android.domain.repository.NotificationInboxRepository
import com.ledgerly.android.domain.repository.TransactionRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.math.BigDecimal
import java.math.RoundingMode
import java.util.Calendar
import java.util.TimeZone
import javax.inject.Inject

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class LedgerViewModel @Inject constructor(
    private val transactionRepository: TransactionRepository,
    notificationInboxRepository: NotificationInboxRepository
) : ViewModel() {

    private val _selectedDateStartMs = MutableStateFlow(todayStartMs())
    val selectedDateStartMs: StateFlow<Long> = _selectedDateStartMs.asStateFlow()

    private val _visibleMonthAnchorMs = MutableStateFlow(todayStartMs())
    val visibleMonthAnchorMs: StateFlow<Long> = _visibleMonthAnchorMs.asStateFlow()

    val isTodaySelected: StateFlow<Boolean> = _selectedDateStartMs
        .map { selected -> selected >= todayStartMs() }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = true
        )

    val pendingInboxCount: StateFlow<Int> = notificationInboxRepository.getPendingReviewItems()
        .map { it.size }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = 0
        )

    val dailyTransactions: StateFlow<List<Transaction>> = _selectedDateStartMs
        .flatMapLatest { dateStartMs ->
            val range = ReportPeriodCalculator.calculateRange(
                type = ReportPeriodType.DAILY,
                anchorTimeMs = dateStartMs
            )
            transactionRepository.getTransactionsInRange(range.startInclusiveMs, range.endExclusiveMs)
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

    val dailySummary: StateFlow<LedgerSummary> = dailyTransactions
        .map { txns ->
            var credit = 0L
            var debit = 0L
            for (tx in txns) {
                if (tx.type == TransactionType.CREDIT) credit += tx.amountInPaise
                else debit += tx.amountInPaise
            }
            LedgerSummary(
                totalCreditPaise = credit,
                totalDebitPaise = debit,
                netBalancePaise = credit - debit
            )
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = LedgerSummary()
        )

    // Reactive set of day-of-month integers (1..31) that have at least one transaction
    // in the currently displayed calendar month.
    val daysWithTransactionsInVisibleMonth: StateFlow<Set<Int>> = _visibleMonthAnchorMs
        .flatMapLatest { monthAnchorMs ->
            val range = ReportPeriodCalculator.calculateRange(
                type = ReportPeriodType.MONTHLY,
                anchorTimeMs = monthAnchorMs
            )
            transactionRepository.getTransactionsInRange(range.startInclusiveMs, range.endExclusiveMs)
                .map { txns ->
                    val cal = Calendar.getInstance()
                    txns.map { tx ->
                        cal.timeInMillis = tx.timestamp
                        cal.get(Calendar.DAY_OF_MONTH)
                    }.toSet()
                }
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptySet()
        )

    val transactions: StateFlow<List<Transaction>> = dailyTransactions
    val ledgerSummary: StateFlow<LedgerSummary> = dailySummary

    fun selectToday() {
        val today = todayStartMs()
        _selectedDateStartMs.value = today
        _visibleMonthAnchorMs.value = today
    }

    fun stepDay(delta: Int) {
        val today = todayStartMs()
        val candidate = ReportPeriodCalculator.stepAnchor(
            type = ReportPeriodType.DAILY,
            currentAnchorMs = _selectedDateStartMs.value,
            delta = delta
        )
        val clamped = minOf(candidate, today)
        _selectedDateStartMs.value = clamped
        _visibleMonthAnchorMs.value = clamped
    }

    fun selectDate(dateMs: Long) {
        val today = todayStartMs()
        val normalized = ReportPeriodCalculator.startOfDay(dateMs).timeInMillis
        val clamped = minOf(normalized, today)
        _selectedDateStartMs.value = clamped
        _visibleMonthAnchorMs.value = clamped
    }

    fun setVisibleCalendarMonth(monthAnchorMs: Long) {
        _visibleMonthAnchorMs.value = ReportPeriodCalculator.startOfDay(monthAnchorMs).timeInMillis
    }

    fun stepVisibleCalendarMonth(deltaMonths: Int) {
        val cal = ReportPeriodCalculator.startOfDay(_visibleMonthAnchorMs.value).apply {
            set(Calendar.DAY_OF_MONTH, 1)
            add(Calendar.MONTH, deltaMonths)
        }
        val todayMonthStart = ReportPeriodCalculator.startOfDay(todayStartMs()).apply {
            set(Calendar.DAY_OF_MONTH, 1)
        }.timeInMillis
        _visibleMonthAnchorMs.value = minOf(cal.timeInMillis, todayMonthStart)
    }

    /**
     * Combines the currently selected calendar date with the current local time-of-day
     * when manually recording a transaction on a historical date (or today).
     */
    fun defaultTimestampForSelectedDate(nowMs: Long = System.currentTimeMillis()): Long {
        val nowCal = Calendar.getInstance().apply { timeInMillis = nowMs }
        val selectedCal = ReportPeriodCalculator.startOfDay(_selectedDateStartMs.value)
        selectedCal.set(Calendar.HOUR_OF_DAY, nowCal.get(Calendar.HOUR_OF_DAY))
        selectedCal.set(Calendar.MINUTE, nowCal.get(Calendar.MINUTE))
        selectedCal.set(Calendar.SECOND, nowCal.get(Calendar.SECOND))
        selectedCal.set(Calendar.MILLISECOND, 0)
        return selectedCal.timeInMillis
    }

    fun recordTransaction(
        amountInRupees: Double,
        type: TransactionType,
        partyName: String,
        note: String,
        paymentMode: PaymentMode
    ) {
        if (amountInRupees <= 0) return
        val amountInPaise = BigDecimal.valueOf(amountInRupees)
            .multiply(ONE_HUNDRED)
            .setScale(0, RoundingMode.HALF_UP)
            .longValueExact()
        insertPaiseTransaction(amountInPaise, type, partyName, note, paymentMode, defaultTimestampForSelectedDate())
    }

    fun recordTransactionFromInput(
        amountText: String,
        type: TransactionType,
        partyName: String,
        note: String,
        paymentMode: PaymentMode,
        timestampMillis: Long = defaultTimestampForSelectedDate()
    ) {
        val amountInPaise = parseRupeesToPaise(amountText) ?: return
        insertPaiseTransaction(amountInPaise, type, partyName, note, paymentMode, timestampMillis)
    }

    fun updateTransactionFromInput(
        existing: Transaction,
        amountText: String,
        type: TransactionType,
        partyName: String,
        note: String,
        paymentMode: PaymentMode,
        timestampMillis: Long = existing.timestamp
    ) {
        val amountInPaise = parseRupeesToPaise(amountText) ?: return
        val updated = existing.copy(
            amountInPaise = amountInPaise,
            type = type,
            partyName = partyName.trim(),
            note = note.trim(),
            paymentMode = paymentMode,
            timestamp = timestampMillis
        )
        viewModelScope.launch {
            transactionRepository.updateTransaction(updated)
        }
    }

    private fun insertPaiseTransaction(
        amountInPaise: Long,
        type: TransactionType,
        partyName: String,
        note: String,
        paymentMode: PaymentMode,
        timestampMillis: Long
    ) {
        val transaction = Transaction(
            amountInPaise = amountInPaise,
            type = type,
            partyName = partyName.trim(),
            note = note.trim(),
            paymentMode = paymentMode,
            timestamp = timestampMillis
        )
        viewModelScope.launch {
            transactionRepository.insertTransaction(transaction)
        }
    }

    fun deleteTransaction(transaction: Transaction) {
        viewModelScope.launch {
            transactionRepository.deleteTransaction(transaction)
        }
    }

    companion object {
        private val ONE_HUNDRED = BigDecimal(100)

        fun todayStartMs(
            nowMs: Long = System.currentTimeMillis(),
            timeZone: TimeZone = TimeZone.getDefault()
        ): Long = ReportPeriodCalculator.startOfDay(nowMs, timeZone).timeInMillis

        fun parseRupeesToPaise(raw: String): Long? {
            val cleaned = raw.trim().replace(",", "")
            if (cleaned.isEmpty()) return null
            return try {
                val bd = BigDecimal(cleaned)
                if (bd <= BigDecimal.ZERO) return null
                bd.multiply(ONE_HUNDRED)
                    .setScale(0, RoundingMode.HALF_UP)
                    .longValueExact()
            } catch (_: Exception) {
                null
            }
        }
    }
}
