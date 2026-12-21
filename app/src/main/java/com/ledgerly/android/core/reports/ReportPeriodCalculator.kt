package com.ledgerly.android.core.reports

import com.ledgerly.android.domain.model.ReportPeriodRange
import com.ledgerly.android.domain.model.ReportPeriodType
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * Computes consistent local-time half-open `[startInclusiveMs, endExclusiveMs)` period boundaries.
 *
 * Invariants:
 * - Weekly periods always start on Monday (00:00:00.000) and end on the following Monday (exclusive).
 * - Yearly periods cover Jan 1 (00:00:00.000) through next Jan 1 (exclusive).
 * - Custom ranges include the entire start day (`00:00:00.000`) through the entire end day
 *   (`endDay + 1 day 00:00:00.000` exclusive), handling midnight boundaries accurately.
 */
object ReportPeriodCalculator {

    fun calculateRange(
        type: ReportPeriodType,
        anchorTimeMs: Long,
        customStartMs: Long = anchorTimeMs,
        customEndMs: Long = anchorTimeMs,
        timeZone: TimeZone = TimeZone.getDefault(),
        locale: Locale = Locale.getDefault()
    ): ReportPeriodRange {
        val fullDateFmt = SimpleDateFormat("dd MMM yyyy", locale).apply { this.timeZone = timeZone }

        return when (type) {
            ReportPeriodType.DAILY -> {
                val startCal = startOfDay(anchorTimeMs, timeZone)
                val endCal = (startCal.clone() as Calendar).apply { add(Calendar.DAY_OF_MONTH, 1) }
                val dateText = fullDateFmt.format(Date(startCal.timeInMillis))
                ReportPeriodRange(
                    type = type,
                    startInclusiveMs = startCal.timeInMillis,
                    endExclusiveMs = endCal.timeInMillis,
                    label = dateText,
                    startDateText = dateText,
                    endDateText = dateText
                )
            }

            ReportPeriodType.WEEKLY -> {
                val startCal = startOfDay(anchorTimeMs, timeZone).apply {
                    firstDayOfWeek = Calendar.MONDAY
                    val dayOfWeek = get(Calendar.DAY_OF_WEEK)
                    val daysFromMonday = (dayOfWeek - Calendar.MONDAY + 7) % 7
                    add(Calendar.DAY_OF_MONTH, -daysFromMonday)
                }
                val endCal = (startCal.clone() as Calendar).apply {
                    add(Calendar.DAY_OF_MONTH, 7)
                }
                val lastIncludedCal = (endCal.clone() as Calendar).apply {
                    add(Calendar.MILLISECOND, -1)
                }
                val shortFmt = SimpleDateFormat("dd MMM", locale).apply { this.timeZone = timeZone }
                val startText = fullDateFmt.format(Date(startCal.timeInMillis))
                val endText = fullDateFmt.format(Date(lastIncludedCal.timeInMillis))
                val label = "${shortFmt.format(Date(startCal.timeInMillis))} – $endText"
                ReportPeriodRange(type, startCal.timeInMillis, endCal.timeInMillis, label, startText, endText)
            }

            ReportPeriodType.MONTHLY -> {
                val startCal = startOfDay(anchorTimeMs, timeZone).apply {
                    set(Calendar.DAY_OF_MONTH, 1)
                }
                val endCal = (startCal.clone() as Calendar).apply {
                    add(Calendar.MONTH, 1)
                }
                val lastIncludedCal = (endCal.clone() as Calendar).apply {
                    add(Calendar.MILLISECOND, -1)
                }
                val monthFmt = SimpleDateFormat("MMMM yyyy", locale).apply { this.timeZone = timeZone }
                ReportPeriodRange(
                    type = type,
                    startInclusiveMs = startCal.timeInMillis,
                    endExclusiveMs = endCal.timeInMillis,
                    label = monthFmt.format(Date(startCal.timeInMillis)),
                    startDateText = fullDateFmt.format(Date(startCal.timeInMillis)),
                    endDateText = fullDateFmt.format(Date(lastIncludedCal.timeInMillis))
                )
            }

            ReportPeriodType.YEARLY -> {
                val startCal = startOfDay(anchorTimeMs, timeZone).apply {
                    set(Calendar.MONTH, Calendar.JANUARY)
                    set(Calendar.DAY_OF_MONTH, 1)
                }
                val endCal = (startCal.clone() as Calendar).apply {
                    add(Calendar.YEAR, 1)
                }
                val lastIncludedCal = (endCal.clone() as Calendar).apply {
                    add(Calendar.MILLISECOND, -1)
                }
                val yearFmt = SimpleDateFormat("yyyy", locale).apply { this.timeZone = timeZone }
                ReportPeriodRange(
                    type = type,
                    startInclusiveMs = startCal.timeInMillis,
                    endExclusiveMs = endCal.timeInMillis,
                    label = yearFmt.format(Date(startCal.timeInMillis)),
                    startDateText = fullDateFmt.format(Date(startCal.timeInMillis)),
                    endDateText = fullDateFmt.format(Date(lastIncludedCal.timeInMillis))
                )
            }

            ReportPeriodType.CUSTOM -> {
                val orderedStart = minOf(customStartMs, customEndMs)
                val orderedEnd = maxOf(customStartMs, customEndMs)
                val startCal = startOfDay(orderedStart, timeZone)
                val endCal = startOfDay(orderedEnd, timeZone).apply {
                    add(Calendar.DAY_OF_MONTH, 1)
                }
                val endDisplayCal = startOfDay(orderedEnd, timeZone)
                val startText = fullDateFmt.format(Date(startCal.timeInMillis))
                val endText = fullDateFmt.format(Date(endDisplayCal.timeInMillis))
                val label = if (startCal.timeInMillis == endDisplayCal.timeInMillis) {
                    startText
                } else {
                    "$startText – $endText"
                }
                ReportPeriodRange(type, startCal.timeInMillis, endCal.timeInMillis, label, startText, endText)
            }
        }
    }

    fun stepAnchor(
        type: ReportPeriodType,
        currentAnchorMs: Long,
        delta: Int,
        timeZone: TimeZone = TimeZone.getDefault()
    ): Long {
        if (type == ReportPeriodType.CUSTOM) return currentAnchorMs
        val cal = startOfDay(currentAnchorMs, timeZone)
        when (type) {
            ReportPeriodType.DAILY -> cal.add(Calendar.DAY_OF_MONTH, delta)
            ReportPeriodType.WEEKLY -> cal.add(Calendar.DAY_OF_MONTH, delta * 7)
            ReportPeriodType.MONTHLY -> cal.add(Calendar.MONTH, delta)
            ReportPeriodType.YEARLY -> cal.add(Calendar.YEAR, delta)
            ReportPeriodType.CUSTOM -> Unit
        }
        return cal.timeInMillis
    }

    fun startOfDay(timeMs: Long, timeZone: TimeZone = TimeZone.getDefault()): Calendar {
        return Calendar.getInstance(timeZone).apply {
            timeInMillis = timeMs
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
    }
}
