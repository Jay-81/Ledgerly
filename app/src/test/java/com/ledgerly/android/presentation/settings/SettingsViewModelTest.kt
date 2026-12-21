package com.ledgerly.android.presentation.settings

import com.google.common.truth.Truth.assertThat
import com.ledgerly.android.core.notification.NotificationListenerStateHolder
import com.ledgerly.android.domain.model.AppThemeMode
import com.ledgerly.android.domain.repository.NotificationInboxRepository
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
class SettingsViewModelTest {

    private val testDispatcher = StandardTestDispatcher()
    private val themeFlow = MutableStateFlow(AppThemeMode.SYSTEM)
    private val languageFlow = MutableStateFlow("en")
    private lateinit var prefs: UserPreferencesRepository
    private lateinit var viewModel: SettingsViewModel

    @Before
    fun setup() {
        Dispatchers.setMain(testDispatcher)
        prefs = mockk(relaxed = true) {
            every { themeMode } returns themeFlow
            every { selectedLanguage } returns languageFlow
        }
        val inboxRepo = mockk<NotificationInboxRepository>(relaxed = true) {
            every { getPendingReviewItems() } returns MutableStateFlow(emptyList())
        }
        viewModel = SettingsViewModel(
            userPreferencesRepository = prefs,
            listenerStateHolder = NotificationListenerStateHolder(),
            notificationInboxRepository = inboxRepo,
            backupRepository = mockk(relaxed = true)
        )
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun initialThemeMode_isSystemDefault() {
        assertThat(viewModel.themeMode.value).isEqualTo(AppThemeMode.SYSTEM)
    }

    @Test
    fun setThemeMode_persistsSelectedMode() = runTest(testDispatcher) {
        viewModel.setThemeMode(AppThemeMode.DARK)
        advanceUntilIdle()
        coVerify { prefs.setThemeMode(AppThemeMode.DARK) }

        viewModel.setThemeMode(AppThemeMode.LIGHT)
        advanceUntilIdle()
        coVerify { prefs.setThemeMode(AppThemeMode.LIGHT) }
    }
}
