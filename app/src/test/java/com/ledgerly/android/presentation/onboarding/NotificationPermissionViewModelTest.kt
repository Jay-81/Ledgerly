package com.ledgerly.android.presentation.onboarding

import android.content.Context
import com.google.common.truth.Truth.assertThat
import com.ledgerly.android.core.notification.NotificationListenerStateHolder
import com.ledgerly.android.core.notification.NotificationPermissionHelper
import com.ledgerly.android.domain.repository.UserPreferencesRepository
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkObject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class NotificationPermissionViewModelTest {

    private val testDispatcher = StandardTestDispatcher()
    private val userPreferencesRepository: UserPreferencesRepository = mockk(relaxed = true)
    private lateinit var stateHolder: NotificationListenerStateHolder
    private lateinit var viewModel: NotificationPermissionViewModel

    @Before
    fun setup() {
        Dispatchers.setMain(testDispatcher)
        mockkObject(NotificationPermissionHelper)
        stateHolder = NotificationListenerStateHolder()
        viewModel = NotificationPermissionViewModel(userPreferencesRepository, stateHolder)
    }

    @After
    fun tearDown() {
        unmockkObject(NotificationPermissionHelper)
        Dispatchers.resetMain()
    }

    @Test
    fun refreshPermissionStatus_reflectsDeniedAndGrantedStates() {
        val context = mockk<Context>(relaxed = true)

        every { NotificationPermissionHelper.isNotificationAccessGranted(context) } returns false
        viewModel.refreshPermissionStatus(context)
        assertThat(viewModel.isPermissionGranted.value).isFalse()

        every { NotificationPermissionHelper.isNotificationAccessGranted(context) } returns true
        viewModel.refreshPermissionStatus(context)
        assertThat(viewModel.isPermissionGranted.value).isTrue()
    }

    @Test
    fun completePermissionStep_whenPermissionDenied_stillCompletesOnboardingWithoutBreakingApp() = runTest {
        var navigated = false
        viewModel.completePermissionStep { navigated = true }
        advanceUntilIdle()

        coVerify(exactly = 1) { userPreferencesRepository.setOnboardingCompleted(true) }
        assertThat(navigated).isTrue()
    }

    @Test
    fun isServiceConnected_reflectsListenerConnectionAndDisconnection() {
        assertThat(viewModel.isServiceConnected.value).isFalse()

        stateHolder.onConnected()
        assertThat(viewModel.isServiceConnected.value).isTrue()

        stateHolder.onDisconnected()
        assertThat(viewModel.isServiceConnected.value).isFalse()
    }
}
