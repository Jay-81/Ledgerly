package com.ledgerly.android.core.reports

import com.google.common.truth.Truth.assertThat
import com.ledgerly.android.domain.model.ReportPeriodType
import org.junit.Test
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

class ReportPeriodCalculatorTest {

    private val ist = TimeZone.getTimeZone("Asia/Kolkata")

    private fun calMs(year: Int, month: Int, day: Int, hour: Int = 0, min: Int = 0, sec: Int = 0, ms: Int = 0): Long {
        return Calendar.getInstance(ist).apply {
            set(year, month, day, hour, min, sec)
            set(Calendar.MILLISECOND, ms)
        }.timeInMillis
    }

    @Test
    fun dailyRange_coversExactMidnightToNextMidnightExclusive() {
        val anchor = calMs(2026, Calendar.DECEMBER, 21, 14, 30)
        val range = ReportPeriodCalculator.calculateRange(
            type = ReportPeriodType.DAILY,
            anchorTimeMs = anchor,
            timeZone = ist,
            locale = Locale.US
        )

        val expectedStart = calMs(2026, Calendar.DECEMBER, 21, 0, 0, 0, 0)
        val expectedEnd = calMs(2026, Calendar.DECEMBER, 22, 0, 0, 0, 0)
        assertThat(range.startInclusiveMs).isEqualTo(expectedStart)
        assertThat(range.endExclusiveMs).isEqualTo(expectedEnd)

        val endOfDay = calMs(2026, Calendar.DECEMBER, 21, 23, 59, 59, 999)
        assertThat(endOfDay in range.startInclusiveMs until range.endExclusiveMs).isTrue()
        assertThat(expectedEnd in range.startInclusiveMs until range.endExclusiveMs).isFalse()
    }

    @Test
    fun weeklyRange_alwaysStartsOnMonday() {
        // 2026-12-23 is a Wednesday; week should be Mon Dec 21 .. Mon Dec 28 (exclusive)
        val wednesday = calMs(2026, Calendar.DECEMBER, 23, 18, 15)
        val range = ReportPeriodCalculator.calculateRange(
            type = ReportPeriodType.WEEKLY,
            anchorTimeMs = wednesday,
            timeZone = ist,
            locale = Locale.US
        )

        assertThat(range.startInclusiveMs).isEqualTo(calMs(2026, Calendar.DECEMBER, 21))
        assertThat(range.endExclusiveMs).isEqualTo(calMs(2026, Calendar.DECEMBER, 28))

        // Sunday Dec 27 23:59:59.999 is included; Monday Dec 28 00:00:00.000 is excluded
        val sundayNight = calMs(2026, Calendar.DECEMBER, 27, 23, 59, 59, 999)
        assertThat(sundayNight in range.startInclusiveMs until range.endExclusiveMs).isTrue()
    }

    @Test
    fun monthlyRange_coversFirstToNextFirstExclusive() {
        val midDec = calMs(2026, Calendar.DECEMBER, 21, 10, 0)
        val range = ReportPeriodCalculator.calculateRange(
            type = ReportPeriodType.MONTHLY,
            anchorTimeMs = midDec,
            timeZone = ist,
            locale = Locale.US
        )

        assertThat(range.startInclusiveMs).isEqualTo(calMs(2026, Calendar.DECEMBER, 1))
        assertThat(range.endExclusiveMs).isEqualTo(calMs(2027, Calendar.JANUARY, 1))
    }

    @Test
    fun customRange_includesEntireStartAndEndDates() {
        val start = calMs(2026, Calendar.DECEMBER, 10, 15, 45)
        val end = calMs(2026, Calendar.DECEMBER, 12, 9, 10)
        val range = ReportPeriodCalculator.calculateRange(
            type = ReportPeriodType.CUSTOM,
            anchorTimeMs = start,
            customStartMs = start,
            customEndMs = end,
            timeZone = ist,
            locale = Locale.US
        )

        assertThat(range.startInclusiveMs).isEqualTo(calMs(2026, Calendar.DECEMBER, 10, 0, 0, 0, 0))
        assertThat(range.endExclusiveMs).isEqualTo(calMs(2026, Calendar.DECEMBER, 13, 0, 0, 0, 0))
        assertThat(range.startDateText).isEqualTo("10 Dec 2026")
        assertThat(range.endDateText).isEqualTo("12 Dec 2026")
    }

    @Test
    fun yearlyRange_coversJan1ToNextJan1Exclusive_andStepsCleanly() {
        val midYear = calMs(2026, Calendar.JULY, 15, 11, 20)
        val range = ReportPeriodCalculator.calculateRange(
            type = ReportPeriodType.YEARLY,
            anchorTimeMs = midYear,
            timeZone = ist,
            locale = Locale.US
        )

        assertThat(range.startInclusiveMs).isEqualTo(calMs(2026, Calendar.JANUARY, 1))
        assertThat(range.endExclusiveMs).isEqualTo(calMs(2027, Calendar.JANUARY, 1))
        assertThat(range.label).isEqualTo("2026")
        assertThat(range.startDateText).isEqualTo("01 Jan 2026")
        assertThat(range.endDateText).isEqualTo("31 Dec 2026")

        val prevAnchor = ReportPeriodCalculator.stepAnchor(ReportPeriodType.YEARLY, midYear, -1, ist)
        val prevRange = ReportPeriodCalculator.calculateRange(ReportPeriodType.YEARLY, prevAnchor, timeZone = ist, locale = Locale.US)
        assertThat(prevRange.label).isEqualTo("2025")
    }
}
