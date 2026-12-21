package com.ledgerly.android.core.sms

import com.ledgerly.android.core.sms.header.SmsHeaderCategory
import com.ledgerly.android.core.sms.header.SmsHeaderParseResult
import com.ledgerly.android.core.sms.header.SmsHeaderParser
import com.ledgerly.android.core.sms.registry.BankSenderEntry
import com.ledgerly.android.core.sms.registry.BankSenderRegistry

/**
 * Resolved bank sender identity for an incoming SMS.
 *
 * [sourceId] is a non-PII virtual source identifier (e.g. "sms:bank:indian_bank") so raw
 * telecom headers are never persisted in the notification inbox.
 *
 * Security invariant: Resolution indicates registered-entity evidence only, NOT cryptographic
 * message authenticity.
 */
data class BankSenderIdentity(
    val bankCode: String,
    val displayLabel: String,
    val sourceId: String,
    val category: SmsHeaderCategory? = null
)

interface BankSmsSenderAllowlist {
    fun resolve(originatingAddress: String?): BankSenderIdentity?

    fun isAllowed(originatingAddress: String?): Boolean = resolve(originatingAddress) != null

    fun getDisplayLabelForSource(sourceId: String?): String?
}

class DefaultBankSmsSenderAllowlist(
    private val lookupEntry: (String) -> BankSenderEntry? = BankSenderRegistry::findByCoreHeader,
    private val lookupLabelBySourceId: (String?) -> String? = BankSenderRegistry::getDisplayNameForSourceId
) : BankSmsSenderAllowlist {

    override fun resolve(originatingAddress: String?): BankSenderIdentity? {
        val parsedResult = SmsHeaderParser.parse(originatingAddress)
        val header = (parsedResult as? SmsHeaderParseResult.Valid)?.header ?: return null

        // Reject promotional and government category suffixes before body parsing.
        // Keep SERVICE (-S) and TRANSACTIONAL (-T) as metadata; never treat them as settlement proof.
        if (header.category == SmsHeaderCategory.PROMOTIONAL ||
            header.category == SmsHeaderCategory.GOVERNMENT
        ) {
            return null
        }

        val entry = lookupEntry(header.coreHeader) ?: return null
        if (!entry.enabledForExtraction) {
            return null
        }

        return BankSenderIdentity(
            bankCode = entry.bankId,
            displayLabel = entry.displayName,
            sourceId = entry.sourceId,
            category = header.category
        )
    }

    override fun getDisplayLabelForSource(sourceId: String?): String? {
        return lookupLabelBySourceId(sourceId)
    }
}
