package com.ledgerly.android.core.notification

import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Lightweight Android [NotificationListenerService] for Ledgerly.
 *
 * Responsibilities:
 * - Receive Android notification callbacks (`onListenerConnected`, `onListenerDisconnected`, `onNotificationPosted`).
 * - Extract a defensive [com.ledgerly.android.core.parser.model.NotificationPayload] on callback receipt.
 * - Dispatch processing asynchronously off the main/binder thread via [NotificationCaptureCoordinator].
 *
 * Strict invariants:
 * - Does NOT read `activeNotifications` retroactively on connect.
 * - Does NOT perform database or parsing work synchronously inside callbacks.
 * - Does NOT log raw notification content.
 * - Fails safely if dependencies or database are unavailable.
 */
@AndroidEntryPoint
class LedgerlyNotificationListenerService : NotificationListenerService() {

    @Inject
    lateinit var payloadExtractor: NotificationPayloadExtractor

    @Inject
    lateinit var captureCoordinator: NotificationCaptureCoordinator

    @Inject
    lateinit var stateHolder: NotificationListenerStateHolder

    private var ioDispatcher: CoroutineDispatcher = Dispatchers.IO
    private var serviceScope: CoroutineScope = createScope()

    internal fun setDispatcherForTesting(dispatcher: CoroutineDispatcher) {
        ioDispatcher = dispatcher
        serviceScope.cancel()
        serviceScope = createScope()
    }

    private fun createScope(): CoroutineScope = CoroutineScope(SupervisorJob() + ioDispatcher)

    private fun ensureActiveScope(): CoroutineScope {
        if (!serviceScope.isActive) {
            serviceScope = createScope()
        }
        return serviceScope
    }

    override fun onListenerConnected() {
        super.onListenerConnected()
        handleListenerConnected()
        // Intentionally do NOT inspect activeNotifications to avoid retroactive history scraping.
    }

    override fun onListenerDisconnected() {
        super.onListenerDisconnected()
        handleListenerDisconnected()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        handleNotificationPosted(sbn)
    }

    override fun onDestroy() {
        handleListenerDisconnected()
        super.onDestroy()
    }

    internal fun handleListenerConnected() {
        ensureActiveScope()
        if (::stateHolder.isInitialized) {
            stateHolder.onConnected()
        }
    }

    internal fun handleListenerDisconnected() {
        if (::stateHolder.isInitialized) {
            stateHolder.onDisconnected()
        }
        serviceScope.cancel()
    }

    internal fun handleNotificationPosted(sbn: StatusBarNotification?) {
        if (sbn == null) return
        if (!::payloadExtractor.isInitialized || !::captureCoordinator.isInitialized) {
            return
        }

        val payload = try {
            payloadExtractor.extract(sbn)
        } catch (_: Exception) {
            null
        } ?: return

        val deliveryKey = buildDeliveryKey(sbn)
        val scope = ensureActiveScope()
        scope.launch {
            captureCoordinator.processNotification(
                deliveryKey = deliveryKey,
                payload = payload
            )
        }
    }

    private fun buildDeliveryKey(sbn: StatusBarNotification): String {
        val sbnKey = sbn.key
        if (!sbnKey.isNullOrBlank()) return sbnKey
        return "${sbn.packageName.orEmpty()}|${sbn.id}|${sbn.tag.orEmpty()}"
    }
}
