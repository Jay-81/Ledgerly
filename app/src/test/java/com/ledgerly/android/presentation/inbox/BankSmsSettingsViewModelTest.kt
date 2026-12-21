package com.ledgerly.android.presentation.inbox

import com.google.common.truth.Truth.assertThat
import com.ledgerly.android.domain.repository.UserPreferencesRepository
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class BankSmsSettingsViewModelTest {

    private val testDispatcher = StandardTestDispatcher()
    private val enabledFlow = MutableStateFlow(false)
    private lateinit var prefs: UserPreferencesRepository
    private lateinit var viewModel: BankSmsSettingsViewModel

    @Before
    fun setup() {
        Dispatchers.setMain(testDispatcher)
        prefs = mockk(relaxed = true) {
            every { isBankSmsCaptureEnabled } returns enabledFlow
        }
        viewModel = BankSmsSettingsViewModel(prefs)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun initialState_isDisabledWithNoDisclosure() {
        assertThat(viewModel.isBankSmsCaptureEnabled.value).isFalse()
        assertThat(viewModel.showDisclosureDialog.value).isFalse()
        assertThat(viewModel.permissionDeniedNotice.value).isFalse()
    }

    @Test
    fun toggleOn_showsDisclosureBeforeEnabling_andPermissionResultControlsPreference() = runTest(testDispatcher) {
        viewModel.onToggleRequested(true)
        assertThat(viewModel.showDisclosureDialog.value).isTrue()
        assertThat(viewModel.isBankSmsCaptureEnabled.value).isFalse()

        viewModel.onDisclosureAccepted()
        assertThat(viewModel.showDisclosureDialog.value).isFalse()

        viewModel.onPermissionResult(granted = false)
        advanceUntilIdle()
        coVerify { prefs.setBankSmsCaptureEnabled(false) }
        assertThat(viewModel.permissionDeniedNotice.value).isTrue()

        viewModel.onPermissionResult(granted = true)
        advanceUntilIdle()
        coVerify { prefs.setBankSmsCaptureEnabled(true) }
        assertThat(viewModel.permissionDeniedNotice.value).isFalse()
    }

    @Test
    fun toggleOff_disablesPreferenceImmediately() = runTest(testDispatcher) {
        viewModel.onToggleRequested(false)
        advanceUntilIdle()
        coVerify { prefs.setBankSmsCaptureEnabled(false) }
    }
}
