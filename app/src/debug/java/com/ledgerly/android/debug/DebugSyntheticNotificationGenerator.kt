package com.ledgerly.android.debug

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import androidx.core.app.NotificationCompat
import com.ledgerly.android.core.database.AppDatabase
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicInteger
import javax.inject.Inject
import javax.inject.Singleton

enum class SyntheticScenario {
    CREDIT_SUCCESS,
    DEBIT_SUCCESS,
    PENDING,
    FAILED,
    AMBIGUOUS,
    UNRECOGNIZED
}

/**
 * Debug-only generator that posts synthetic payment notifications through Android's
 * [NotificationManager] so the real [com.ledgerly.android.core.notification.LedgerlyNotificationListenerService]
 * receives them via OS callbacks. Never writes directly to Room.
 */
@Singleton
class DebugSyntheticNotificationGenerator @Inject constructor(
    @ApplicationContext private val context: Context,
    private val database: AppDatabase
) {
    private val notificationManager =
        context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    private val idCounter = AtomicInteger(90_000)

    fun postScenario(scenario: SyntheticScenario, uniqueSuffix: String = System.currentTimeMillis().toString()) {
        ensureChannel()
        val notificationId = idCounter.incrementAndGet()
        val (title, text) = buildFixtureStrings(scenario, uniqueSuffix)

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle(title)
            .setContentText(text)
            .setSubText(SYNTHETIC_SUBTEXT)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setAutoCancel(true)
            .build()

        notificationManager.notify(NOTIFICATION_TAG, notificationId, notification)
    }

    fun postAllScenarios(uniqueSuffix: String = System.currentTimeMillis().toString()) {
        // Post in reverse order so CREDIT_SUCCESS and DEBIT_SUCCESS receive the newest
        // timestamps and appear at the top of the inbox when sorted newest-first.
        SyntheticScenario.entries.reversed().forEachIndexed { index, scenario ->
            postScenario(scenario, "${uniqueSuffix}X$index")
        }
    }

    /**
     * Cancels posted synthetic OS notifications and removes only synthetic `[TEST]` rows
     * from `notification_inbox`. Never modifies or deletes real `transactions` or user data.
     */
    suspend fun cleanupSyntheticData() = withContext(Dispatchers.IO) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            notificationManager.activeNotifications
                .filter { it.tag == NOTIFICATION_TAG }
                .forEach { notificationManager.cancel(NOTIFICATION_TAG, it.id) }
        } else {
            notificationManager.cancelAll()
        }

        database.openHelper.writableDatabase.execSQL(
            "DELETE FROM notification_inbox WHERE source_package = '${DebugNotificationSourceFilter.DEBUG_PACKAGE}'"
        )
        database.invalidationTracker.refreshVersionsAsync()
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val existing = notificationManager.getNotificationChannel(CHANNEL_ID)
            if (existing == null) {
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    "Ledgerly Debug Synthetic Tests",
                    NotificationManager.IMPORTANCE_DEFAULT
                )
                notificationManager.createNotificationChannel(channel)
            }
        }
    }

    companion object {
        const val CHANNEL_ID = "ledgerly_debug_synthetic"
        const val NOTIFICATION_TAG = "LEDGERLY_SYNTHETIC_TEST"
        const val SYNTHETIC_SUBTEXT = "SYNTHETIC_TEST"

        fun buildFixtureStrings(scenario: SyntheticScenario, uniqueSuffix: String): Pair<String, String> {
            val cleanSuffix = uniqueSuffix.filter { it.isLetterOrDigit() }.ifEmpty { "001" }
            return when (scenario) {
                SyntheticScenario.CREDIT_SUCCESS ->
                    "[TEST] Synthetic UPI Credit" to
                        "Received ₹750 from Test Customer via UPI. Ref SYNCR$cleanSuffix"
                SyntheticScenario.DEBIT_SUCCESS ->
                    "[TEST] Synthetic UPI Debit" to
                        "Paid ₹320 to Test Supplier. Ref SYNDB$cleanSuffix via UPI"
                SyntheticScenario.PENDING ->
                    "[TEST] Synthetic Pending" to
                        "Payment of ₹400 to Test Vendor is pending via UPI. Ref SYNPD$cleanSuffix"
                SyntheticScenario.FAILED ->
                    "[TEST] Synthetic Failed" to
                        "Payment of ₹250 to Test Vendor failed via UPI. Ref SYNFL$cleanSuffix"
                SyntheticScenario.AMBIGUOUS ->
                    "[TEST] Synthetic Ambiguous" to
                        "Credited ₹500 and debited ₹500 via UPI. Ref SYNAM$cleanSuffix"
                SyntheticScenario.UNRECOGNIZED ->
                    "[TEST] Synthetic Unrecognized" to
                        "Monthly statement summary ready for review ($cleanSuffix)"
            }
        }
    }
}
