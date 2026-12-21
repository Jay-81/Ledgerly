package com.ledgerly.android.core.sms

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import com.ledgerly.android.BuildConfig
import com.ledgerly.android.core.notification.NotificationCaptureCoordinator
import com.ledgerly.android.core.parser.model.NotificationPayload
import com.ledgerly.android.core.parser.sms.BankSmsContext
import com.ledgerly.android.domain.repository.UserPreferencesRepository
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Real-time BroadcastReceiver for incoming bank SMS alerts.
 *
 * Privacy & security design:
 * - Registered only in the `sms` product flavor (`RECEIVE_SMS`, never `READ_SMS`).
 * - Android delivers all incoming SMS to this receiver in memory before filtering;
 *   [BankSmsSenderAllowlist] rejects unknown, personal, numeric, and promotional
 *   senders synchronously before launching any coroutine or invoking the parser.
 * - Requires both runtime `RECEIVE_SMS` permission and the explicit user opt-in
 *   preference (`isBankSmsCaptureEnabled`, default `false`).
 * - Never logs SMS bodies, sender addresses, or reference IDs.
 */
@AndroidEntryPoint
class BankSmsBroadcastReceiver : BroadcastReceiver() {

    @Inject
    lateinit var smsPduExtractor: SmsPduExtractor

    @Inject
    lateinit var senderAllowlist: BankSmsSenderAllowlist

    @Inject
    lateinit var captureCoordinator: NotificationCaptureCoordinator

    @Inject
    lateinit var userPreferencesRepository: UserPreferencesRepository

    internal var ioDispatcher: CoroutineDispatcher = Dispatchers.IO
    internal var permissionChecker: (Context) -> Boolean = { ctx ->
        ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECEIVE_SMS) ==
            PackageManager.PERMISSION_GRANTED
    }
    internal var smsBuildSupported: Boolean = BuildConfig.SMS_CAPTURE_SUPPORTED
    internal var goAsyncStarter: () -> PendingResult? = { goAsync() }

    override fun onReceive(context: Context?, intent: Intent?) {
        handleSmsReceived(context, intent)
    }

    internal fun handleSmsReceived(context: Context?, intent: Intent?) {
        if (context == null || intent == null || !smsBuildSupported) {
            return
        }
        if (!permissionChecker(context)) {
            return
        }
        if (!::smsPduExtractor.isInitialized ||
            !::senderAllowlist.isInitialized ||
            !::captureCoordinator.isInitialized ||
            !::userPreferencesRepository.isInitialized
        ) {
            return
        }

        val extracted = smsPduExtractor.extract(intent) ?: return
        val bankIdentity = senderAllowlist.resolve(extracted.originatingAddress) ?: return

        val pendingResult = goAsyncStarter()
        CoroutineScope(SupervisorJob() + ioDispatcher).launch {
            try {
                val isEnabled = userPreferencesRepository.isBankSmsCaptureEnabled.first()
                if (!isEnabled) {
                    return@launch
                }

                val payload = NotificationPayload(
                    title = bankIdentity.displayLabel,
                    text = extracted.body,
                    subText = null,
                    postTimestamp = extracted.timestampMillis,
                    sourcePackage = bankIdentity.sourceId,
                    channelId = null
                )
                val bankContext = BankSmsContext(
                    bankId = bankIdentity.bankCode,
                    sourceId = bankIdentity.sourceId,
                    displayLabel = bankIdentity.displayLabel,
                    headerCategory = bankIdentity.category,
                    receiptTimestampMillis = extracted.timestampMillis
                )
                val deliveryKey = "sms:${bankIdentity.bankCode}:${extracted.timestampMillis}:${extracted.body.hashCode()}"
                captureCoordinator.processVerifiedSms(deliveryKey, payload, bankContext)
            } catch (_: Exception) {
                // Fail-safe: never crash the BroadcastReceiver or expose SMS details
            } finally {
                pendingResult?.finish()
            }
        }
    }
}
