package com.ledgerly.android.presentation.onboarding

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ledgerly.android.core.notification.NotificationListenerStateHolder
import com.ledgerly.android.core.notification.NotificationPermissionHelper
import com.ledgerly.android.domain.repository.UserPreferencesRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class NotificationPermissionViewModel @Inject constructor(
    private val userPreferencesRepository: UserPreferencesRepository,
    listenerStateHolder: NotificationListenerStateHolder
) : ViewModel() {

    private val _isPermissionGranted = MutableStateFlow(false)
    val isPermissionGranted: StateFlow<Boolean> = _isPermissionGranted.asStateFlow()

    val isServiceConnected: StateFlow<Boolean> = listenerStateHolder.isConnected

    fun refreshPermissionStatus(context: Context) {
        _isPermissionGranted.value = NotificationPermissionHelper.isNotificationAccessGranted(context)
    }

    fun completePermissionStep(onDone: () -> Unit) {
        viewModelScope.launch {
            userPreferencesRepository.setOnboardingCompleted(true)
            onDone()
        }
    }
}
