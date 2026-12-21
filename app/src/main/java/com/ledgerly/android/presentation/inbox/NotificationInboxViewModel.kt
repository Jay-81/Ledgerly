package com.ledgerly.android.presentation.inbox

import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ledgerly.android.R
import com.ledgerly.android.core.notification.NotificationSourceFilter
import com.ledgerly.android.core.parser.dedup.DuplicateMatchConfidence
import com.ledgerly.android.core.parser.model.AmbiguityReason
import com.ledgerly.android.core.parser.model.ParsedPaymentMode
import com.ledgerly.android.core.parser.model.SettlementEvidence
import com.ledgerly.android.core.parser.model.TransactionStatus
import com.ledgerly.android.domain.model.NotificationInboxItem
import com.ledgerly.android.domain.model.PaymentMode
import com.ledgerly.android.domain.model.ReviewStatus
import com.ledgerly.android.domain.repository.NotificationInboxRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

enum class InboxTab {
    PENDING,
    HISTORY
}

enum class IneligibleReason {
    NONE,
    PENDING_PAYMENT,
    FAILED_PAYMENT,
    AMBIGUOUS_DETAILS,
    UNRECOGNIZED_FORMAT,
    INSUFFICIENT_SETTLEMENT_EVIDENCE,
    REVERSAL_OR_REFUND
}

data class InboxItemUiModel(
    val item: NotificationInboxItem,
    val sourceDisplayName: String?,
    val isEligibleForConfirmation: Boolean,
    val mappedPaymentMode: PaymentMode?,
    val requiresExplicitPaymentModeSelection: Boolean,
    val isSuspectedDuplicate: Boolean,
    val ineligibleReason: IneligibleReason
)

data class NotificationInboxUiState(
    val isLoading: Boolean = true,
    val selectedTab: InboxTab = InboxTab.PENDING,
    val pendingItems: List<InboxItemUiModel> = emptyList(),
    val historyItems: List<InboxItemUiModel> = emptyList(),
    val pendingCount: Int = 0,
    val processingItemIds: Set<Long> = emptySet(),
    val selectedItemForConfirm: InboxItemUiModel? = null,
    @StringRes val feedbackMessageRes: Int? = null,
    val isErrorFeedback: Boolean = false
)

@HiltViewModel
class NotificationInboxViewModel @Inject constructor(
    private val inboxRepository: NotificationInboxRepository,
    sourceFilter: NotificationSourceFilter
) : ViewModel() {

    private val sourceLabelsByPackage: Map<String, String> =
        sourceFilter.getSupportedSources()
            .associate { it.packageName.trim().lowercase() to it.providerLabel } +
            com.ledgerly.android.core.sms.registry.BankSenderRegistry.allEntries()
                .associate { it.sourceId.lowercase() to it.displayName }

    private val _uiState = MutableStateFlow(NotificationInboxUiState())
    val uiState: StateFlow<NotificationInboxUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            combine(
                inboxRepository.getPendingReviewItems(),
                inboxRepository.getAllInboxItems()
            ) { pending, all ->
                val pendingUi = pending.map { toUiModel(it) }
                val historyUi = all
                    .filter { it.reviewStatus != ReviewStatus.PENDING_REVIEW }
                    .map { toUiModel(it) }
                pendingUi to historyUi
            }
                .catch {
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            feedbackMessageRes = R.string.inbox_error_confirm_failed,
                            isErrorFeedback = true
                        )
                    }
                }
                .collect { (pendingUi, historyUi) ->
                    _uiState.update { state ->
                        state.copy(
                            isLoading = false,
                            pendingItems = pendingUi,
                            historyItems = historyUi,
                            pendingCount = pendingUi.size
                        )
                    }
                }
        }
    }

    fun selectTab(tab: InboxTab) {
        _uiState.update { it.copy(selectedTab = tab) }
    }

    fun openConfirmDialog(item: InboxItemUiModel) {
        if (!item.isEligibleForConfirmation) return
        _uiState.update { it.copy(selectedItemForConfirm = item) }
    }

    fun dismissConfirmDialog() {
        _uiState.update { it.copy(selectedItemForConfirm = null) }
    }

    fun clearFeedback() {
        _uiState.update { it.copy(feedbackMessageRes = null, isErrorFeedback = false) }
    }

    fun confirmItem(
        inboxId: Long,
        customPartyName: String?,
        customNote: String?,
        customPaymentMode: PaymentMode?
    ) {
        if (inboxId in _uiState.value.processingItemIds) return

        _uiState.update {
            it.copy(processingItemIds = it.processingItemIds + inboxId)
        }

        viewModelScope.launch {
            try {
                inboxRepository.confirmTransaction(
                    inboxId = inboxId,
                    customPartyName = customPartyName?.trim()?.takeIf { s -> s.isNotEmpty() },
                    customNote = customNote?.trim()?.takeIf { s -> s.isNotEmpty() },
                    customPaymentMode = customPaymentMode
                )
                _uiState.update {
                    it.copy(
                        processingItemIds = it.processingItemIds - inboxId,
                        selectedItemForConfirm = null,
                        feedbackMessageRes = R.string.inbox_feedback_confirmed,
                        isErrorFeedback = false
                    )
                }
            } catch (_: Exception) {
                _uiState.update {
                    it.copy(
                        processingItemIds = it.processingItemIds - inboxId,
                        feedbackMessageRes = R.string.inbox_error_confirm_failed,
                        isErrorFeedback = true
                    )
                }
            }
        }
    }

    fun dismissItem(inboxId: Long) {
        if (inboxId in _uiState.value.processingItemIds) return

        _uiState.update {
            it.copy(processingItemIds = it.processingItemIds + inboxId)
        }

        viewModelScope.launch {
            try {
                inboxRepository.dismissInboxItem(inboxId)
                _uiState.update {
                    it.copy(
                        processingItemIds = it.processingItemIds - inboxId,
                        selectedItemForConfirm = if (it.selectedItemForConfirm?.item?.id == inboxId) {
                            null
                        } else {
                            it.selectedItemForConfirm
                        },
                        feedbackMessageRes = R.string.inbox_feedback_dismissed,
                        isErrorFeedback = false
                    )
                }
            } catch (_: Exception) {
                _uiState.update {
                    it.copy(
                        processingItemIds = it.processingItemIds - inboxId,
                        feedbackMessageRes = R.string.inbox_error_dismiss_failed,
                        isErrorFeedback = true
                    )
                }
            }
        }
    }

    private fun toUiModel(item: NotificationInboxItem): InboxItemUiModel {
        val mappedMode = mapPaymentMode(item.paymentMode)
        val eligible = item.reviewStatus == ReviewStatus.PENDING_REVIEW &&
            item.parseResultType == "SUCCESS" &&
            item.status == TransactionStatus.SUCCESS &&
            item.settlementEvidence == SettlementEvidence.EXPLICIT_SETTLED.name &&
            item.direction != null &&
            (item.amountInPaise ?: 0L) > 0L

        val ineligibleReason = if (eligible || item.reviewStatus != ReviewStatus.PENDING_REVIEW) {
            IneligibleReason.NONE
        } else {
            when {
                item.status == TransactionStatus.PENDING -> IneligibleReason.PENDING_PAYMENT
                item.status == TransactionStatus.FAILED -> IneligibleReason.FAILED_PAYMENT
                item.ruleIdentifier == AmbiguityReason.REVERSAL_OR_REFUND.name -> IneligibleReason.REVERSAL_OR_REFUND
                item.parseResultType == "AMBIGUOUS" -> IneligibleReason.AMBIGUOUS_DETAILS
                item.parseResultType == "UNRECOGNIZED" -> IneligibleReason.UNRECOGNIZED_FORMAT
                else -> IneligibleReason.INSUFFICIENT_SETTLEMENT_EVIDENCE
            }
        }

        val sourceLabel = item.sourcePackage?.trim()?.lowercase()?.let { pkg ->
            sourceLabelsByPackage[pkg]
        }

        return InboxItemUiModel(
            item = item,
            sourceDisplayName = sourceLabel,
            isEligibleForConfirmation = eligible,
            mappedPaymentMode = mappedMode,
            requiresExplicitPaymentModeSelection = mappedMode == null,
            isSuspectedDuplicate = item.duplicateConfidence != DuplicateMatchConfidence.NONE,
            ineligibleReason = ineligibleReason
        )
    }

    private fun mapPaymentMode(mode: ParsedPaymentMode?): PaymentMode? {
        return when (mode) {
            ParsedPaymentMode.UPI -> PaymentMode.UPI
            ParsedPaymentMode.BANK_TRANSFER,
            ParsedPaymentMode.DEBIT_CARD,
            ParsedPaymentMode.CREDIT_CARD,
            ParsedPaymentMode.NET_BANKING -> PaymentMode.BANK
            ParsedPaymentMode.WALLET, null -> null
        }
    }
}
