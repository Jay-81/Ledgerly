package com.ledgerly.android.core.notification

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Tracks runtime connection state of [LedgerlyNotificationListenerService] without
 * coupling UI or business logic to the Android service lifecycle.
 */
@Singleton
class NotificationListenerStateHolder @Inject constructor() {
    private val _isConnected = MutableStateFlow(false)
    val isConnected: StateFlow<Boolean> = _isConnected.asStateFlow()

    fun onConnected() {
        _isConnected.value = true
    }

    fun onDisconnected() {
        _isConnected.value = false
    }
}
