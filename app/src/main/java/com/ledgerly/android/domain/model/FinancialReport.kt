package com.ledgerly.android.domain.model

enum class ReportPeriodType {
    DAILY,
    WEEKLY,
    MONTHLY,
    YEARLY,
    CUSTOM
}

data class ReportPeriodRange(
    val type: ReportPeriodType,
    val startInclusiveMs: Long,
    val endExclusiveMs: Long,
    val label: String,
    val startDateText: String = "",
    val endDateText: String = ""
)

data class PaymentModeBreakdown(
    val mode: PaymentMode,
    val creditPaise: Long,
    val debitPaise: Long,
    val transactionCount: Int
) {
    val totalVolumePaise: Long get() = creditPaise + debitPaise
}

data class PeriodBucketSummary(
    val label: String,
    val creditPaise: Long,
    val debitPaise: Long
)

data class FinancialReport(
    val period: ReportPeriodRange,
    val totalCreditPaise: Long = 0L,
    val totalDebitPaise: Long = 0L,
    val netBalancePaise: Long = 0L,
    val transactionCount: Int = 0,
    val paymentModeBreakdowns: List<PaymentModeBreakdown> = emptyList(),
    val buckets: List<PeriodBucketSummary> = emptyList(),
    val transactions: List<Transaction> = emptyList()
)
