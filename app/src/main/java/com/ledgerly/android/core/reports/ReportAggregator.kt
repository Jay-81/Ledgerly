package com.ledgerly.android.core.reports

import com.ledgerly.android.domain.model.FinancialReport
import com.ledgerly.android.domain.model.PaymentMode
import com.ledgerly.android.domain.model.PaymentModeBreakdown
import com.ledgerly.android.domain.model.PeriodBucketSummary
import com.ledgerly.android.domain.model.ReportPeriodRange
import com.ledgerly.android.domain.model.ReportPeriodType
import com.ledgerly.android.domain.model.Transaction
import com.ledgerly.android.domain.model.TransactionType
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * Pure integer-paise financial aggregator for [FinancialReport].
 */
object ReportAggregator {

    fun aggregate(
        period: ReportPeriodRange,
        transactions: List<Transaction>,
        timeZone: TimeZone = TimeZone.getDefault(),
        locale: Locale = Locale.getDefault()
    ): FinancialReport {
        val chronological = transactions.sortedBy { it.timestamp }
        var totalCredit = 0L
        var totalDebit = 0L

        val modeCredit = mutableMapOf<PaymentMode, Long>()
        val modeDebit = mutableMapOf<PaymentMode, Long>()
        val modeCount = mutableMapOf<PaymentMode, Int>()

        for (tx in chronological) {
            if (tx.type == TransactionType.CREDIT) {
                totalCredit += tx.amountInPaise
                modeCredit[tx.paymentMode] = (modeCredit[tx.paymentMode] ?: 0L) + tx.amountInPaise
            } else {
                totalDebit += tx.amountInPaise
                modeDebit[tx.paymentMode] = (modeDebit[tx.paymentMode] ?: 0L) + tx.amountInPaise
            }
            modeCount[tx.paymentMode] = (modeCount[tx.paymentMode] ?: 0) + 1
        }

        val breakdowns = PaymentMode.entries.map { mode ->
            PaymentModeBreakdown(
                mode = mode,
                creditPaise = modeCredit[mode] ?: 0L,
                debitPaise = modeDebit[mode] ?: 0L,
                transactionCount = modeCount[mode] ?: 0
            )
        }

        val buckets = buildBuckets(period, chronological, timeZone, locale)

        return FinancialReport(
            period = period,
            totalCreditPaise = totalCredit,
            totalDebitPaise = totalDebit,
            netBalancePaise = totalCredit - totalDebit,
            transactionCount = chronological.size,
            paymentModeBreakdowns = breakdowns,
            buckets = buckets,
            transactions = chronological
        )
    }

    private fun buildBuckets(
        period: ReportPeriodRange,
        transactions: List<Transaction>,
        timeZone: TimeZone,
        locale: Locale
    ): List<PeriodBucketSummary> {
        return when (period.type) {
            ReportPeriodType.DAILY -> {
                // 4 six-hour buckets for clean daily visualization: 12a-6a, 6a-12p, 12p-6p, 6p-12a
                val labels = listOf("00–06", "06–12", "12–18", "18–24")
                val credits = LongArray(4)
                val debits = LongArray(4)
                val cal = Calendar.getInstance(timeZone)
                for (tx in transactions) {
                    cal.timeInMillis = tx.timestamp
                    val bucket = (cal.get(Calendar.HOUR_OF_DAY) / 6).coerceIn(0, 3)
                    if (tx.type == TransactionType.CREDIT) credits[bucket] += tx.amountInPaise
                    else debits[bucket] += tx.amountInPaise
                }
                labels.indices.map { i ->
                    PeriodBucketSummary(labels[i], credits[i], debits[i])
                }
            }

            ReportPeriodType.WEEKLY -> {
                // 7 daily buckets Mon..Sun
                val dayFmt = SimpleDateFormat("EEE", locale).apply { this.timeZone = timeZone }
                val cal = ReportPeriodCalculator.startOfDay(period.startInclusiveMs, timeZone)
                val buckets = ArrayList<PeriodBucketSummary>(7)
                repeat(7) {
                    val bucketStart = cal.timeInMillis
                    cal.add(Calendar.DAY_OF_MONTH, 1)
                    val bucketEnd = cal.timeInMillis
                    var c = 0L
                    var d = 0L
                    for (tx in transactions) {
                        if (tx.timestamp in bucketStart until bucketEnd) {
                            if (tx.type == TransactionType.CREDIT) c += tx.amountInPaise
                            else d += tx.amountInPaise
                        }
                    }
                    buckets += PeriodBucketSummary(dayFmt.format(Date(bucketStart)), c, d)
                }
                buckets
            }

            ReportPeriodType.MONTHLY -> {
                // Weekly buckets within month: W1..W5
                val credits = LongArray(5)
                val debits = LongArray(5)
                val cal = Calendar.getInstance(timeZone)
                for (tx in transactions) {
                    cal.timeInMillis = tx.timestamp
                    val weekIndex = ((cal.get(Calendar.DAY_OF_MONTH) - 1) / 7).coerceIn(0, 4)
                    if (tx.type == TransactionType.CREDIT) credits[weekIndex] += tx.amountInPaise
                    else debits[weekIndex] += tx.amountInPaise
                }
                (0..4).map { i ->
                    PeriodBucketSummary("W${i + 1}", credits[i], debits[i])
                }
            }

            ReportPeriodType.YEARLY -> {
                val monthFmt = SimpleDateFormat("MMM", locale).apply { this.timeZone = timeZone }
                val cal = ReportPeriodCalculator.startOfDay(period.startInclusiveMs, timeZone)
                (0..11).map {
                    val mStart = cal.timeInMillis
                    cal.add(Calendar.MONTH, 1)
                    val mEnd = cal.timeInMillis
                    var c = 0L
                    var d = 0L
                    for (tx in transactions) {
                        if (tx.timestamp in mStart until mEnd) {
                            if (tx.type == TransactionType.CREDIT) c += tx.amountInPaise
                            else d += tx.amountInPaise
                        }
                    }
                    PeriodBucketSummary(monthFmt.format(Date(mStart)), c, d)
                }
            }

            ReportPeriodType.CUSTOM -> {
                // Group by day if <= 14 days, else aggregate single total bucket
                val dayFmt = SimpleDateFormat("dd/MM", locale).apply { this.timeZone = timeZone }
                val cal = ReportPeriodCalculator.startOfDay(period.startInclusiveMs, timeZone)
                val days = mutableListOf<Pair<Long, Long>>()
                while (cal.timeInMillis < period.endExclusiveMs && days.size < 14) {
                    val start = cal.timeInMillis
                    cal.add(Calendar.DAY_OF_MONTH, 1)
                    days += start to minOf(cal.timeInMillis, period.endExclusiveMs)
                }
                if (cal.timeInMillis < period.endExclusiveMs) {
                    val totalC = transactions.filter { it.type == TransactionType.CREDIT }.sumOf { it.amountInPaise }
                    val totalD = transactions.filter { it.type == TransactionType.DEBIT }.sumOf { it.amountInPaise }
                    listOf(PeriodBucketSummary(period.label, totalC, totalD))
                } else {
                    days.map { (start, end) ->
                        var c = 0L
                        var d = 0L
                        for (tx in transactions) {
                            if (tx.timestamp in start until end) {
                                if (tx.type == TransactionType.CREDIT) c += tx.amountInPaise
                                else d += tx.amountInPaise
                            }
                        }
                        PeriodBucketSummary(dayFmt.format(Date(start)), c, d)
                    }
                }
            }
        }
    }
}
