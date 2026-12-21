package com.ledgerly.android.presentation.inbox

import com.google.common.truth.Truth.assertThat
import com.ledgerly.android.R
import com.ledgerly.android.core.notification.DefaultNotificationSourceFilter
import com.ledgerly.android.core.parser.dedup.DuplicateMatchConfidence
import com.ledgerly.android.core.parser.model.ParsedPaymentMode
import com.ledgerly.android.core.parser.model.SettlementEvidence
import com.ledgerly.android.core.parser.model.TransactionDirection
import com.ledgerly.android.core.parser.model.TransactionStatus
import com.ledgerly.android.domain.model.NotificationInboxItem
import com.ledgerly.android.domain.model.PaymentMode
import com.ledgerly.android.domain.model.ReviewStatus
import com.ledgerly.android.domain.repository.NotificationInboxRepository
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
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
class NotificationInboxViewModelTest {

    private val testDispatcher = StandardTestDispatcher()
    private val pendingFlow = MutableStateFlow<List<NotificationInboxItem>>(emptyList())
    private val allFlow = MutableStateFlow<List<NotificationInboxItem>>(emptyList())
    private val inboxRepository: NotificationInboxRepository = mockk(relaxed = true)
    private lateinit var viewModel: NotificationInboxViewModel

    @Before
    fun setup() {
        Dispatchers.setMain(testDispatcher)
        every { inboxRepository.getPendingReviewItems() } returns pendingFlow
        every { inboxRepository.getAllInboxItems() } returns allFlow
        viewModel = NotificationInboxViewModel(inboxRepository, DefaultNotificationSourceFilter())
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun uiState_emitsPendingHistoryAndPendingCountAccurately() = runTest {
        val eligible = createItem(id = 1L, reviewStatus = ReviewStatus.PENDING_REVIEW)
        val confirmed = createItem(id = 2L, reviewStatus = ReviewStatus.CONFIRMED)
        val dismissed = createItem(id = 3L, reviewStatus = ReviewStatus.DISMISSED)

        pendingFlow.value = listOf(eligible)
        allFlow.value = listOf(eligible, confirmed, dismissed)
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertThat(state.isLoading).isFalse()
        assertThat(state.pendingCount).isEqualTo(1)
        assertThat(state.pendingItems).hasSize(1)
        assertThat(state.historyItems).hasSize(2)
        assertThat(state.pendingItems[0].sourceDisplayName).isEqualTo("Google Pay")
    }

    @Test
    fun eligibility_distinguishesEligibleAndIneligibleNotifications() = runTest {
        val eligible = createItem(id = 1L)
        val pendingPayment = createItem(
            id = 2L,
            status = TransactionStatus.PENDING,
            settlementEvidence = SettlementEvidence.PENDING_SETTLEMENT.name
        )
        val failedPayment = createItem(
            id = 3L,
            status = TransactionStatus.FAILED,
            settlementEvidence = SettlementEvidence.INSUFFICIENT_EVIDENCE.name
        )
        val ambiguous = createItem(
            id = 4L,
            parseResultType = "AMBIGUOUS",
            status = TransactionStatus.UNKNOWN,
            settlementEvidence = SettlementEvidence.INSUFFICIENT_EVIDENCE.name
        )
        val unrecognized = createItem(
            id = 5L,
            parseResultType = "UNRECOGNIZED",
            status = TransactionStatus.UNKNOWN,
            settlementEvidence = SettlementEvidence.INSUFFICIENT_EVIDENCE.name
        )

        val list = listOf(eligible, pendingPayment, failedPayment, ambiguous, unrecognized)
        pendingFlow.value = list
        allFlow.value = list
        advanceUntilIdle()

        val models = viewModel.uiState.value.pendingItems
        assertThat(models[0].isEligibleForConfirmation).isTrue()
        assertThat(models[1].isEligibleForConfirmation).isFalse()
        assertThat(models[1].ineligibleReason).isEqualTo(IneligibleReason.PENDING_PAYMENT)
        assertThat(models[2].isEligibleForConfirmation).isFalse()
        assertThat(models[2].ineligibleReason).isEqualTo(IneligibleReason.FAILED_PAYMENT)
        assertThat(models[3].isEligibleForConfirmation).isFalse()
        assertThat(models[3].ineligibleReason).isEqualTo(IneligibleReason.AMBIGUOUS_DETAILS)
        assertThat(models[4].isEligibleForConfirmation).isFalse()
        assertThat(models[4].ineligibleReason).isEqualTo(IneligibleReason.UNRECOGNIZED_FORMAT)

        // Opening confirm dialog for ineligible item is ignored
        viewModel.openConfirmDialog(models[1])
        assertThat(viewModel.uiState.value.selectedItemForConfirm).isNull()
    }

    @Test
    fun unknownOrWalletPaymentMode_requiresExplicitSelection() = runTest {
        val unknownMode = createItem(id = 10L, paymentMode = null)
        val walletMode = createItem(id = 11L, paymentMode = ParsedPaymentMode.WALLET)

        pendingFlow.value = listOf(unknownMode, walletMode)
        allFlow.value = listOf(unknownMode, walletMode)
        advanceUntilIdle()

        val models = viewModel.uiState.value.pendingItems
        assertThat(models[0].mappedPaymentMode).isNull()
        assertThat(models[0].requiresExplicitPaymentModeSelection).isTrue()
        assertThat(models[1].mappedPaymentMode).isNull()
        assertThat(models[1].requiresExplicitPaymentModeSelection).isTrue()
    }

    @Test
    fun duplicateWarning_drivenByStructuredMetadata() = runTest {
        val duplicateItem = createItem(
            id = 20L,
            duplicateConfidence = DuplicateMatchConfidence.SUSPECTED_CROSS_CHANNEL,
            explanation = "No warning text in explanation"
        )
        val normalItem = createItem(
            id = 21L,
            duplicateConfidence = DuplicateMatchConfidence.NONE,
            explanation = "Warning: unrelated word"
        )

        pendingFlow.value = listOf(duplicateItem, normalItem)
        allFlow.value = listOf(duplicateItem, normalItem)
        advanceUntilIdle()

        val models = viewModel.uiState.value.pendingItems
        assertThat(models[0].isSuspectedDuplicate).isTrue()
        assertThat(models[1].isSuspectedDuplicate).isFalse()
    }

    @Test
    fun confirmItem_callsRepositoryWithCustomFieldsAndSetsSuccessFeedback() = runTest {
        val item = createItem(id = 30L, paymentMode = null)
        pendingFlow.value = listOf(item)
        allFlow.value = listOf(item)
        advanceUntilIdle()

        coEvery {
            inboxRepository.confirmTransaction(30L, "Ramesh Store", "Milk", PaymentMode.BANK)
        } returns 500L

        viewModel.openConfirmDialog(viewModel.uiState.value.pendingItems[0])
        assertThat(viewModel.uiState.value.selectedItemForConfirm).isNotNull()

        viewModel.confirmItem(30L, "  Ramesh Store  ", "  Milk  ", PaymentMode.BANK)
        advanceUntilIdle()

        coVerify(exactly = 1) {
            inboxRepository.confirmTransaction(30L, "Ramesh Store", "Milk", PaymentMode.BANK)
        }
        assertThat(viewModel.uiState.value.selectedItemForConfirm).isNull()
        assertThat(viewModel.uiState.value.feedbackMessageRes).isEqualTo(R.string.inbox_feedback_confirmed)
        assertThat(viewModel.uiState.value.isErrorFeedback).isFalse()
    }

    @Test
    fun confirmItem_doubleTapWhileInFlight_ignoresSecondInvocation() = runTest {
        val deferred = CompletableDeferred<Long>()
        coEvery { inboxRepository.confirmTransaction(40L, any(), any(), any()) } coAnswers {
            deferred.await()
        }

        viewModel.confirmItem(40L, null, null, PaymentMode.UPI)
        viewModel.confirmItem(40L, null, null, PaymentMode.UPI) // Double-tap before first completes
        advanceUntilIdle()

        coVerify(exactly = 1) { inboxRepository.confirmTransaction(40L, null, null, PaymentMode.UPI) }

        deferred.complete(101L)
        advanceUntilIdle()
        assertThat(viewModel.uiState.value.processingItemIds).isEmpty()
    }

    @Test
    fun confirmItem_repositoryFailure_surfacesErrorFeedbackWithoutCrashing() = runTest {
        coEvery {
            inboxRepository.confirmTransaction(50L, any(), any(), any())
        } throws IllegalStateException("Ineligible")

        viewModel.confirmItem(50L, null, null, PaymentMode.UPI)
        advanceUntilIdle()

        assertThat(viewModel.uiState.value.feedbackMessageRes).isEqualTo(R.string.inbox_error_confirm_failed)
        assertThat(viewModel.uiState.value.isErrorFeedback).isTrue()
        assertThat(viewModel.uiState.value.processingItemIds).isEmpty()
    }

    @Test
    fun dismissItem_callsRepositoryAndSetsDismissedFeedback() = runTest {
        coEvery { inboxRepository.dismissInboxItem(60L) } returns Unit

        viewModel.dismissItem(60L)
        advanceUntilIdle()

        coVerify(exactly = 1) { inboxRepository.dismissInboxItem(60L) }
        assertThat(viewModel.uiState.value.feedbackMessageRes).isEqualTo(R.string.inbox_feedback_dismissed)
        assertThat(viewModel.uiState.value.isErrorFeedback).isFalse()
    }

    @Test
    fun reversalOrRefund_andFailed_mapToDistinctNonConfirmableIneligibleReasons() = runTest {
        val reversal = createItem(
            id = 70L,
            status = TransactionStatus.UNKNOWN,
            parseResultType = "AMBIGUOUS",
            settlementEvidence = SettlementEvidence.INSUFFICIENT_EVIDENCE.name,
            ruleIdentifier = "REVERSAL_OR_REFUND"
        )
        val failed = createItem(
            id = 71L,
            status = TransactionStatus.FAILED,
            parseResultType = "AMBIGUOUS",
            settlementEvidence = SettlementEvidence.FAILED_SETTLEMENT.name,
            ruleIdentifier = "FAILED_TRANSACTION"
        )

        pendingFlow.value = listOf(reversal, failed)
        advanceUntilIdle()

        val items = viewModel.uiState.value.pendingItems
        assertThat(items).hasSize(2)
        assertThat(items[0].isEligibleForConfirmation).isFalse()
        assertThat(items[0].ineligibleReason).isEqualTo(IneligibleReason.REVERSAL_OR_REFUND)
        assertThat(items[1].isEligibleForConfirmation).isFalse()
        assertThat(items[1].ineligibleReason).isEqualTo(IneligibleReason.FAILED_PAYMENT)
    }

    private fun createItem(
        id: Long,
        status: TransactionStatus = TransactionStatus.SUCCESS,
        parseResultType: String = "SUCCESS",
        reviewStatus: ReviewStatus = ReviewStatus.PENDING_REVIEW,
        paymentMode: ParsedPaymentMode? = ParsedPaymentMode.UPI,
        settlementEvidence: String? = SettlementEvidence.EXPLICIT_SETTLED.name,
        duplicateConfidence: DuplicateMatchConfidence = DuplicateMatchConfidence.NONE,
        ruleIdentifier: String? = null,
        explanation: String = "Parsed"
    ) = NotificationInboxItem(
        id = id,
        postTimestamp = 1_732_500_000_000L,
        sourcePackage = "com.google.android.apps.nbu.paisa.user",
        direction = TransactionDirection.CREDIT,
        amountInPaise = 50000L,
        partyName = "Ramesh",
        paymentMode = paymentMode,
        dedupToken = "token123",
        status = status,
        parseResultType = parseResultType,
        reviewStatus = reviewStatus,
        ruleIdentifier = ruleIdentifier,
        settlementEvidence = settlementEvidence,
        explanation = explanation,
        duplicateConfidence = duplicateConfidence
    )
}
