package com.ledgerly.android.core.sms.registry

enum class VerificationStatus {
    CURRENTLY_VERIFIED,
    BANK_PUBLISHED_DOCUMENTATION,
    HISTORICALLY_REGISTERED,
    OBSERVED_IN_USER_SAMPLE,
    UNVERIFIED
}

enum class BankMessageType {
    CREDIT,
    DEBIT,
    REVERSAL,
    REFUND,
    OTP,
    OTHER
}

data class EvidenceRecord(
    val source: String,
    val date: String?,
    val status: VerificationStatus,
    val note: String
)

/**
 * Centralized registry entry for a DLT core sender header.
 *
 * Security invariant:
 * Registered-entity evidence is NOT cryptographic authentication. A matching header
 * does not prove that a received SMS originated from the bank.
 */
data class BankSenderEntry(
    val coreHeader: String,
    val bankId: String,
    val displayName: String,
    val sourceId: String,
    val currentRegistrationStatus: VerificationStatus,
    val evidenceRecords: List<EvidenceRecord>,
    val supportedMessageTypes: Set<BankMessageType>,
    val enabledForExtraction: Boolean
)

object BankSenderRegistry {

    private val entriesByCoreHeader: Map<String, BankSenderEntry> = buildRegistry()
    private val displayNamesBySourceId: Map<String, String> = entriesByCoreHeader.values
        .associate { it.sourceId.lowercase() to it.displayName }

    fun findByCoreHeader(coreHeader: String): BankSenderEntry? =
        entriesByCoreHeader[coreHeader.trim().uppercase()]

    fun allEntries(): List<BankSenderEntry> = entriesByCoreHeader.values.toList()

    fun getDisplayNameForSourceId(sourceId: String?): String? {
        val key = sourceId?.trim()?.lowercase() ?: return null
        return displayNamesBySourceId[key]
    }

    private fun buildRegistry(): Map<String, BankSenderEntry> {
        val entries = mutableListOf<BankSenderEntry>()

        // 1. Indian Bank — dual evidence (Historical TRAI + Observed Samples); live portal UNVERIFIED
        entries += BankSenderEntry(
            coreHeader = "INDBNK",
            bankId = "INDIAN_BANK",
            displayName = "Indian Bank SMS",
            sourceId = "sms:bank:indian_bank",
            currentRegistrationStatus = VerificationStatus.UNVERIFIED,
            evidenceRecords = listOf(
                EvidenceRecord(
                    source = "TRAI Historical DLT Header List",
                    date = "2020-06",
                    status = VerificationStatus.HISTORICALLY_REGISTERED,
                    note = "Listed under Indian Bank."
                ),
                EvidenceRecord(
                    source = "Observed Indian Bank SMS Samples",
                    date = "2026-12",
                    status = VerificationStatus.OBSERVED_IN_USER_SAMPLE,
                    note = "Observed credit, debit, and ATM-related credit formats."
                )
            ),
            supportedMessageTypes = setOf(
                BankMessageType.CREDIT,
                BankMessageType.DEBIT,
                BankMessageType.OTP
            ),
            enabledForExtraction = true
        )
        entries += historicalEntry("INBUPI", "INDIAN_BANK", "Indian Bank SMS", "sms:bank:indian_bank")

        // 2. SBI — official security booklet evidence (TRAI portal status UNVERIFIED; no production grammar yet)
        listOf("SBIUPI", "SBIBNK", "SBYONO").forEach { header ->
            entries += BankSenderEntry(
                coreHeader = header,
                bankId = "SBI",
                displayName = "SBI Bank SMS",
                sourceId = "sms:bank:sbi",
                currentRegistrationStatus = VerificationStatus.UNVERIFIED,
                evidenceRecords = listOf(
                    EvidenceRecord(
                        source = "SBI Information Security Booklet",
                        date = null,
                        status = VerificationStatus.BANK_PUBLISHED_DOCUMENTATION,
                        note = "Bank-published sender example; live TRAI registration unverified and production grammar not implemented."
                    )
                ),
                supportedMessageTypes = emptySet(),
                enabledForExtraction = false
            )
        }

        // 3. Axis Bank — historical TRAI list + 2026 security booklet evidence for AXISBK/AXISMR
        val axisHistoricalOnly = listOf("AXISB", "AXISHR", "AXISIN", "AXISPR", "AXISSR")
        axisHistoricalOnly.forEach { header ->
            entries += historicalEntry(header, "AXIS", "Axis Bank SMS", "sms:bank:axis")
        }
        listOf("AXISBK", "AXISMR").forEach { header ->
            entries += BankSenderEntry(
                coreHeader = header,
                bankId = "AXIS",
                displayName = "Axis Bank SMS",
                sourceId = "sms:bank:axis",
                currentRegistrationStatus = VerificationStatus.UNVERIFIED,
                evidenceRecords = listOf(
                    EvidenceRecord(
                        source = "TRAI Historical DLT Header List",
                        date = "2020-06",
                        status = VerificationStatus.HISTORICALLY_REGISTERED,
                        note = "Listed under Axis Bank."
                    ),
                    EvidenceRecord(
                        source = "Axis Bank 2026 Customer Security Booklet",
                        date = "2026",
                        status = VerificationStatus.BANK_PUBLISHED_DOCUMENTATION,
                        note = "Bank-published sender example; live TRAI registration unverified and production grammar not implemented."
                    )
                ),
                supportedMessageTypes = emptySet(),
                enabledForExtraction = false
            )
        }

        // 4. HDFC Bank — historical TRAI reference entries (extraction disabled)
        listOf(
            "HDFCBK", "HDFCBN", "HDFCCC", "HDFCDC", "HDFCAL", "HDFCHI", "HDFCHL",
            "HDFCIT", "HDFCLI", "HDFCPL", "HDFCRD", "HDFCSD", "HDFCSE", "HDFCUN"
        ).forEach { entries += historicalEntry(it, "HDFC", "HDFC Bank SMS", "sms:bank:hdfc") }

        // 5. ICICI Bank — historical TRAI reference entries (extraction disabled)
        listOf(
            "ICIBNK", "ICICBK", "ICICIB", "ICICIH", "ICICIK", "ICICIL", "ICIEMP", "ICIOTP"
        ).forEach { entries += historicalEntry(it, "ICICI", "ICICI Bank SMS", "sms:bank:icici") }

        // 6. Federal Bank — historical TRAI reference entries (extraction disabled)
        listOf("FEDADV", "FEDBNK", "FEDOTP")
            .forEach { entries += historicalEntry(it, "FEDERAL", "Federal Bank SMS", "sms:bank:federal") }

        // 7. Indian Overseas Bank — historical TRAI reference entries (extraction disabled)
        listOf("IOBANK", "IOBBNK", "IOBBQR", "IOBCHN", "IOBHRD", "IOBJLS", "IOBMKT", "IOBOTP")
            .forEach { entries += historicalEntry(it, "IOB", "Indian Overseas Bank SMS", "sms:bank:iob") }

        // 8. City Union Bank — historical TRAI reference entries (extraction disabled)
        listOf("CUBANK", "CUBFST", "CUBLTD", "CUBOTP", "CUBSMS", "CUBUPI")
            .forEach { entries += historicalEntry(it, "CUB", "City Union Bank SMS", "sms:bank:cub") }

        // 9. Tamilnad Mercantile Bank — historical TRAI reference entries (extraction disabled)
        listOf("TMBANK", "TMBFST", "TMBOTP", "TMBSMS", "TMBUPI")
            .forEach { entries += historicalEntry(it, "TMB", "Tamilnad Mercantile Bank SMS", "sms:bank:tmb") }

        return entries.associateBy { it.coreHeader }
    }

    private fun historicalEntry(
        coreHeader: String,
        bankId: String,
        displayName: String,
        sourceId: String
    ): BankSenderEntry {
        return BankSenderEntry(
            coreHeader = coreHeader,
            bankId = bankId,
            displayName = displayName,
            sourceId = sourceId,
            currentRegistrationStatus = VerificationStatus.UNVERIFIED,
            evidenceRecords = listOf(
                EvidenceRecord(
                    source = "TRAI Historical DLT Header List",
                    date = "2020-06",
                    status = VerificationStatus.HISTORICALLY_REGISTERED,
                    note = "Historical registration reference only; production grammar not implemented."
                )
            ),
            supportedMessageTypes = emptySet(),
            enabledForExtraction = false
        )
    }
}
