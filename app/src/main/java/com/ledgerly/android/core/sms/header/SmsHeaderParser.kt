package com.ledgerly.android.core.sms.header

import java.util.Locale

enum class SmsHeaderCategory {
    PROMOTIONAL,
    SERVICE,
    TRANSACTIONAL,
    GOVERNMENT
}

data class ParsedSmsHeader(
    val operatorCode: String,
    val serviceAreaCode: String,
    val coreHeader: String,
    val category: SmsHeaderCategory?
)

sealed interface SmsHeaderParseResult {
    data class Valid(val header: ParsedSmsHeader) : SmsHeaderParseResult
    data object Empty : SmsHeaderParseResult
    data object NumericOrPersonal : SmsHeaderParseResult
    data object InvalidCategory : SmsHeaderParseResult
    data object Malformed : SmsHeaderParseResult
}

/**
 * Deterministic parser for Indian DLT SMS sender headers.
 *
 * Supports:
 * - Legacy format: `XY-ABCDEF` (or 5-char core header such as historical `AXISB`)
 * - Category-labelled format (2025 TRAI amendment): `XY-ABCDEF-S` / `-T` / `-P` / `-G`
 *
 * Security invariant:
 * Matching DLT syntax establishes structural conformity only; it does NOT
 * authenticate the sender or prove the message originated from a bank.
 */
object SmsHeaderParser {

    // Core headers in the supplied TRAI reference are 5 or 6 uppercase alphanumeric characters
    // (e.g., 5-char AXISB and 6-char INDBNK/HDFCBK). Do not assume every header is 6 chars.
    private val HEADER_WITH_CATEGORY = Regex("^([A-Z]{2})-([A-Z0-9]{5,6})-([A-Z])$")
    private val LEGACY_HEADER = Regex("^([A-Z]{2})-([A-Z0-9]{5,6})$")
    private val NUMERIC_OR_PHONE = Regex("^\\+?\\d+$")

    fun parse(rawSender: String?): SmsHeaderParseResult {
        val normalized = rawSender?.trim()?.uppercase(Locale.ROOT) ?: return SmsHeaderParseResult.Empty
        if (normalized.isEmpty()) return SmsHeaderParseResult.Empty

        if (NUMERIC_OR_PHONE.matches(normalized)) {
            return SmsHeaderParseResult.NumericOrPersonal
        }

        val categoryMatch = HEADER_WITH_CATEGORY.matchEntire(normalized)
        if (categoryMatch != null) {
            val prefix = categoryMatch.groupValues[1]
            val core = categoryMatch.groupValues[2]
            val category = when (categoryMatch.groupValues[3]) {
                "P" -> SmsHeaderCategory.PROMOTIONAL
                "S" -> SmsHeaderCategory.SERVICE
                "T" -> SmsHeaderCategory.TRANSACTIONAL
                "G" -> SmsHeaderCategory.GOVERNMENT
                else -> return SmsHeaderParseResult.InvalidCategory
            }
            return SmsHeaderParseResult.Valid(
                ParsedSmsHeader(
                    operatorCode = prefix.substring(0, 1),
                    serviceAreaCode = prefix.substring(1, 2),
                    coreHeader = core,
                    category = category
                )
            )
        }

        val legacyMatch = LEGACY_HEADER.matchEntire(normalized)
        if (legacyMatch != null) {
            val prefix = legacyMatch.groupValues[1]
            val core = legacyMatch.groupValues[2]
            return SmsHeaderParseResult.Valid(
                ParsedSmsHeader(
                    operatorCode = prefix.substring(0, 1),
                    serviceAreaCode = prefix.substring(1, 2),
                    coreHeader = core,
                    category = null
                )
            )
        }

        return SmsHeaderParseResult.Malformed
    }
}
