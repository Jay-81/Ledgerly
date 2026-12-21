package com.ledgerly.android.presentation.inbox.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.ledgerly.android.R
import com.ledgerly.android.core.designsystem.LedgerlyTheme
import com.ledgerly.android.core.designsystem.components.LedgerlyButton
import com.ledgerly.android.core.designsystem.components.LedgerlyStatusBadge
import com.ledgerly.android.core.localization.Formatters
import com.ledgerly.android.core.parser.dedup.DuplicateMatchConfidence
import com.ledgerly.android.core.parser.model.TransactionDirection
import com.ledgerly.android.core.parser.model.TransactionStatus
import com.ledgerly.android.domain.model.PaymentMode
import com.ledgerly.android.domain.model.ReviewStatus
import com.ledgerly.android.presentation.inbox.InboxItemUiModel
import com.ledgerly.android.presentation.inbox.IneligibleReason

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun InboxItemCard(
    uiModel: InboxItemUiModel,
    isProcessing: Boolean,
    onReviewAndConfirm: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val ext = LedgerlyTheme.colors
    val item = uiModel.item
    val isPendingReview = item.reviewStatus == ReviewStatus.PENDING_REVIEW

    val cardBorder = if (uiModel.isSuspectedDuplicate) {
        BorderStroke(1.5.dp, ext.warningBorder)
    } else {
        BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    }

    Card(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = cardBorder,
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                val (directionLabel, directionColor) = when {
                    item.direction == TransactionDirection.CREDIT ->
                        stringResource(R.string.inbox_direction_received) to ext.income
                    item.direction == TransactionDirection.DEBIT ->
                        stringResource(R.string.inbox_direction_paid) to ext.expense
                    item.status == TransactionStatus.FAILED ->
                        stringResource(R.string.inbox_status_failed) to ext.expense
                    item.status == TransactionStatus.PENDING ->
                        stringResource(R.string.inbox_status_pending) to ext.warning
                    uiModel.ineligibleReason == IneligibleReason.REVERSAL_OR_REFUND ->
                        stringResource(R.string.inbox_direction_reversal_refund) to ext.warning
                    else ->
                        stringResource(R.string.inbox_direction_unknown) to MaterialTheme.colorScheme.onSurfaceVariant
                }

                Text(
                    text = directionLabel,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = directionColor,
                    modifier = Modifier.weight(1f).padding(end = 8.dp)
                )

                item.amountInPaise?.let { paise ->
                    val formatted = Formatters.formatPaiseToInr(paise)
                    val signedText = when (item.direction) {
                        TransactionDirection.CREDIT -> "+ $formatted"
                        TransactionDirection.DEBIT -> "- $formatted"
                        null -> formatted
                    }
                    Text(
                        text = signedText,
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                        color = directionColor
                    )
                }
            }

            item.partyName?.takeIf { it.isNotBlank() }?.let { party ->
                Text(
                    text = party,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }

            // FlowRow prevents horizontal clipping on Tamil/Telugu/Kannada/Malayalam & large fonts
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                StatusBadge(uiModel = uiModel)

                uiModel.mappedPaymentMode?.let { mode ->
                    val modeText = when (mode) {
                        PaymentMode.CASH -> stringResource(R.string.payment_mode_cash)
                        PaymentMode.UPI -> stringResource(R.string.payment_mode_upi)
                        PaymentMode.BANK -> stringResource(R.string.payment_mode_bank)
                    }
                    LedgerlyStatusBadge(
                        text = modeText,
                        backgroundColor = ext.neutralBadgeBg,
                        contentColor = ext.neutralBadgeFg
                    )
                }

                uiModel.sourceDisplayName?.let { source ->
                    LedgerlyStatusBadge(
                        text = source,
                        backgroundColor = ext.neutralBadgeBg,
                        contentColor = ext.neutralBadgeFg
                    )
                }
            }

            Text(
                text = Formatters.formatTimestamp(item.postTimestamp),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            if (uiModel.isSuspectedDuplicate) {
                DuplicateWarningBanner(confidence = item.duplicateConfidence)
            }

            if (isPendingReview && !uiModel.isEligibleForConfirmation) {
                IneligibleNotice(reason = uiModel.ineligibleReason)
            }

            if (isPendingReview) {
                Spacer(modifier = Modifier.height(2.dp))
                if (uiModel.isEligibleForConfirmation) {
                    LedgerlyButton(
                        onClick = onReviewAndConfirm,
                        enabled = !isProcessing,
                        containerColor = if (item.direction == TransactionDirection.CREDIT) ext.income else MaterialTheme.colorScheme.primary,
                        contentColor = if (item.direction == TransactionDirection.CREDIT) ext.onIncome else MaterialTheme.colorScheme.onPrimary
                    ) {
                        Text(
                            text = stringResource(R.string.inbox_action_review_confirm),
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                        )
                    }
                }

                OutlinedButton(
                    onClick = onDismiss,
                    enabled = !isProcessing,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp)
                ) {
                    Text(
                        text = stringResource(R.string.inbox_action_dismiss),
                        style = MaterialTheme.typography.titleMedium
                    )
                }
            }
        }
    }
}

@Composable
private fun StatusBadge(uiModel: InboxItemUiModel) {
    val ext = LedgerlyTheme.colors
    val item = uiModel.item
    val (labelRes, bgColor, textColor) = when {
        item.reviewStatus == ReviewStatus.CONFIRMED ->
            Triple(R.string.inbox_status_confirmed, ext.incomeContainer, ext.onIncomeContainer)
        item.reviewStatus == ReviewStatus.DISMISSED ->
            Triple(R.string.inbox_status_dismissed, ext.neutralBadgeBg, ext.neutralBadgeFg)
        uiModel.isEligibleForConfirmation ->
            Triple(R.string.inbox_status_settled, ext.incomeContainer, ext.onIncomeContainer)
        item.status == TransactionStatus.PENDING ->
            Triple(R.string.inbox_status_pending, ext.warningContainer, ext.onWarningContainer)
        item.status == TransactionStatus.FAILED ->
            Triple(R.string.inbox_status_failed, ext.expenseContainer, ext.onExpenseContainer)
        uiModel.ineligibleReason == IneligibleReason.REVERSAL_OR_REFUND ->
            Triple(R.string.inbox_status_reversal_refund, ext.warningContainer, ext.onWarningContainer)
        item.parseResultType == "AMBIGUOUS" ->
            Triple(R.string.inbox_status_ambiguous, ext.warningContainer, ext.onWarningContainer)
        else ->
            Triple(R.string.inbox_status_unrecognized, ext.neutralBadgeBg, ext.neutralBadgeFg)
    }

    LedgerlyStatusBadge(
        text = stringResource(labelRes),
        backgroundColor = bgColor,
        contentColor = textColor
    )
}

@Composable
private fun DuplicateWarningBanner(confidence: DuplicateMatchConfidence) {
    val ext = LedgerlyTheme.colors
    val messageRes = when (confidence) {
        DuplicateMatchConfidence.SUSPECTED_CROSS_CHANNEL -> R.string.inbox_duplicate_warning_cross_channel
        DuplicateMatchConfidence.SUSPECTED_FINGERPRINT -> R.string.inbox_duplicate_warning_fingerprint
        DuplicateMatchConfidence.HIGH_CONFIDENCE_EXACT -> R.string.inbox_duplicate_warning_exact
        DuplicateMatchConfidence.NONE -> return
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.small)
            .background(ext.warningContainer)
            .padding(12.dp),
        verticalAlignment = Alignment.Top
    ) {
        Icon(
            imageVector = Icons.Default.Warning,
            contentDescription = null,
            tint = ext.onWarningContainer,
            modifier = Modifier.size(20.dp)
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = stringResource(messageRes),
            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
            color = ext.onWarningContainer
        )
    }
}

@Composable
private fun IneligibleNotice(reason: IneligibleReason) {
    val reasonRes = when (reason) {
        IneligibleReason.PENDING_PAYMENT -> R.string.inbox_ineligible_pending
        IneligibleReason.FAILED_PAYMENT -> R.string.inbox_ineligible_failed
        IneligibleReason.REVERSAL_OR_REFUND -> R.string.inbox_ineligible_reversal_refund
        IneligibleReason.AMBIGUOUS_DETAILS -> R.string.inbox_ineligible_ambiguous
        IneligibleReason.UNRECOGNIZED_FORMAT -> R.string.inbox_ineligible_unrecognized
        IneligibleReason.INSUFFICIENT_SETTLEMENT_EVIDENCE -> R.string.inbox_ineligible_evidence
        IneligibleReason.NONE -> return
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.small)
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .padding(12.dp)
    ) {
        Text(
            text = stringResource(reasonRes),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
