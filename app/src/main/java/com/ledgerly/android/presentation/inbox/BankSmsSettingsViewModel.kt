package com.ledgerly.android.presentation.inbox

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ledgerly.android.BuildConfig
import com.ledgerly.android.domain.repository.UserPreferencesRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class BankSmsSettingsViewModel @Inject constructor(
    private val userPreferencesRepository: UserPreferencesRepository
) : ViewModel() {

    val isSmsFeatureSupported: Boolean = BuildConfig.SMS_CAPTURE_SUPPORTED

    val isBankSmsCaptureEnabled: StateFlow<Boolean> = userPreferencesRepository
        .isBankSmsCaptureEnabled
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = false
        )

    private val _showDisclosureDialog = MutableStateFlow(false)
    val showDisclosureDialog: StateFlow<Boolean> = _showDisclosureDialog.asStateFlow()

    private val _permissionDeniedNotice = MutableStateFlow(false)
    val permissionDeniedNotice: StateFlow<Boolean> = _permissionDeniedNotice.asStateFlow()

    fun onToggleRequested(enable: Boolean) {
        if (enable) {
            _permissionDeniedNotice.value = false
            _showDisclosureDialog.value = true
        } else {
            _showDisclosureDialog.value = false
            _permissionDeniedNotice.value = false
            viewModelScope.launch {
                userPreferencesRepository.setBankSmsCaptureEnabled(false)
            }
        }
    }

    fun dismissDisclosure() {
        _showDisclosureDialog.value = false
    }

    fun onDisclosureAccepted() {
        _showDisclosureDialog.value = false
    }

    fun onPermissionResult(granted: Boolean) {
        viewModelScope.launch {
            if (granted) {
                userPreferencesRepository.setBankSmsCaptureEnabled(true)
                _permissionDeniedNotice.value = false
            } else {
                userPreferencesRepository.setBankSmsCaptureEnabled(false)
                _permissionDeniedNotice.value = true
            }
        }
    }
}
