package com.ledgerly.android.core.localization

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Standardized Indian currency and date formatting for informal merchants.
 * Formats numbers according to Indian numbering system (Lakhs / Crores: 1,00,000).
 */
object Formatters {

    /**
     * Converts paise (Long) to formatted INR string, e.g. "₹ 1,500", "₹ 1,00,000" or "₹ 1,500.50".
     */
    fun formatPaiseToInr(paise: Long): String {
        val isNegative = paise < 0
        val absolutePaise = kotlin.math.abs(paise)
        val wholeRupees = absolutePaise / 100
        val paiseRemainder = absolutePaise % 100

        val formattedWhole = formatIndianNumber(wholeRupees)
        val formattedAmount = if (paiseRemainder == 0L) {
            formattedWhole
        } else {
            val paiseStr = String.format(Locale.US, "%02d", paiseRemainder)
            "$formattedWhole.$paiseStr"
        }

        return if (isNegative) "-₹ $formattedAmount" else "₹ $formattedAmount"
    }

    /**
     * Formats positive numbers according to the Indian grouping system:
     * Right-most 3 digits, then groups of 2 (e.g., 1,500; 1,00,000; 1,00,00,000).
     */
    fun formatIndianNumber(value: Long): String {
        val str = value.toString()
        if (str.length <= 3) return str

        val lastThree = str.substring(str.length - 3)
        val remaining = str.substring(0, str.length - 3)

        val sb = StringBuilder()
        var count = 0
        for (i in remaining.length - 1 downTo 0) {
            sb.append(remaining[i])
            count++
            if (count == 2 && i > 0) {
                sb.append(',')
                count = 0
            }
        }
        return sb.reverse().toString() + "," + lastThree
    }

    /**
     * Formats timestamp into readable merchant date.
     */
    fun formatTimestamp(timestamp: Long): String {
        val sdf = SimpleDateFormat("dd MMM, hh:mm a", Locale.getDefault())
        return sdf.format(Date(timestamp))
    }

    fun formatTimeOnly(timestamp: Long): String {
        val sdf = SimpleDateFormat("hh:mm a", Locale.getDefault())
        return sdf.format(Date(timestamp))
    }
}
