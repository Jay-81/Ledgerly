package com.ledgerly.android.core.notification

/**
 * Metadata for a supported payment or banking notification source.
 *
 * Note: Package IDs are maintained as an explicit, configurable allowlist rather than
 * inferred from app display names. Unlisted packages are safely ignored.
 */
data class SupportedNotificationSource(
    val packageName: String,
    val providerLabel: String,
    val category: SourceCategory
)

enum class SourceCategory {
    UPI_APP,
    BANK_APP
}

/**
 * Filters inbound Android notifications by verified application package ID.
 * Keeps source identification separate from transaction parsing.
 */
interface NotificationSourceFilter {
    fun isSupported(packageName: String?): Boolean
    fun getSupportedSources(): List<SupportedNotificationSource>
}

/**
 * Default configurable allowlist of common Indian UPI and banking package IDs.
 * Additional providers can be registered by supplying a custom source list.
 */
class DefaultNotificationSourceFilter(
    private val supportedSources: List<SupportedNotificationSource> = DEFAULT_SOURCES
) : NotificationSourceFilter {

    private val supportedPackageSet: Set<String> = supportedSources
        .map { it.packageName.trim().lowercase() }
        .filter { it.isNotEmpty() }
        .toSet()

    override fun isSupported(packageName: String?): Boolean {
        if (packageName.isNullOrBlank()) return false
        return supportedPackageSet.contains(packageName.trim().lowercase())
    }

    override fun getSupportedSources(): List<SupportedNotificationSource> = supportedSources

    companion object {
        val DEFAULT_SOURCES: List<SupportedNotificationSource> = listOf(
            SupportedNotificationSource(
                packageName = "com.google.android.apps.nbu.paisa.user",
                providerLabel = "Google Pay",
                category = SourceCategory.UPI_APP
            ),
            SupportedNotificationSource(
                packageName = "com.phonepe.app",
                providerLabel = "PhonePe",
                category = SourceCategory.UPI_APP
            ),
            SupportedNotificationSource(
                packageName = "net.one97.paytm",
                providerLabel = "Paytm",
                category = SourceCategory.UPI_APP
            ),
            SupportedNotificationSource(
                packageName = "in.org.npci.upiapp",
                providerLabel = "BHIM",
                category = SourceCategory.UPI_APP
            ),
            SupportedNotificationSource(
                packageName = "in.amazon.mShop.android.shopping",
                providerLabel = "Amazon Pay",
                category = SourceCategory.UPI_APP
            ),
            SupportedNotificationSource(
                packageName = "com.sbi.lotusintouch",
                providerLabel = "YONO SBI",
                category = SourceCategory.BANK_APP
            ),
            SupportedNotificationSource(
                packageName = "com.snapwork.hdfc",
                providerLabel = "HDFC Bank",
                category = SourceCategory.BANK_APP
            ),
            SupportedNotificationSource(
                packageName = "com.csam.icici.bank.imobile",
                providerLabel = "iMobile Pay",
                category = SourceCategory.BANK_APP
            ),
            SupportedNotificationSource(
                packageName = "com.axis.mobile",
                providerLabel = "Axis Mobile",
                category = SourceCategory.BANK_APP
            ),
            SupportedNotificationSource(
                packageName = "com.msf.kbank.mobile",
                providerLabel = "Kotak Mobile Banking",
                category = SourceCategory.BANK_APP
            )
        )
    }
}
