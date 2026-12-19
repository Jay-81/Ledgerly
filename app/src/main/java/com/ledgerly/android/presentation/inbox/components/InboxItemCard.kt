package com.ledgerly.android.presentation.inbox.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.ledgerly.android.R
import com.ledgerly.android.core.designsystem.ExpenseRed
import com.ledgerly.android.core.designsystem.ExpenseRedContainer
import com.ledgerly.android.core.designsystem.IncomeGreen
import com.ledgerly.android.core.designsystem.IncomeGreenContainer
import com.ledgerly.android.core.designsystem.OnExpenseRedContainer
import com.ledgerly.android.core.designsystem.OnIncomeGreenContainer
import com.ledgerly.android.core.designsystem.PrimaryBlue
import com.ledgerly.android.core.designsystem.components.LedgerlyButton
import com.ledgerly.android.core.localization.Formatters
import com.ledgerly.android.core.parser.dedup.DuplicateMatchConfidence
import com.ledgerly.android.core.parser.model.TransactionDirection
import com.ledgerly.android.core.parser.model.TransactionStatus
import com.ledgerly.android.domain.model.PaymentMode
import com.ledgerly.android.domain.model.ReviewStatus
import com.ledgerly.android.presentation.inbox.InboxItemUiModel
import com.ledgerly.android.presentation.inbox.IneligibleReason

private val WarningContainer = Color(0xFFFFF4D6)
private val WarningContent = Color(0xFF5C3D00)
private val WarningBorder = Color(0xFFD99B00)

@Composable
fun InboxItemCard(
    uiModel: InboxItemUiModel,
    isProcessing: Boolean,
    onReviewAndConfirm: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val item = uiModel.item
    val isPendingReview = item.reviewStatus == ReviewStatus.PENDING_REVIEW

    val cardBorder = if (uiModel.isSuspectedDuplicate) {
        BorderStroke(1.5.dp, WarningBorder)
    } else {
        BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    }

    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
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
            // Top Row: Direction + Amount
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                val (directionLabel, directionColor) = when (item.direction) {
                    TransactionDirection.CREDIT -> stringResource(R.string.inbox_direction_received) to IncomeGreen
                    TransactionDirection.DEBIT -> stringResource(R.string.inbox_direction_paid) to ExpenseRed
                    null -> stringResource(R.string.inbox_direction_unknown) to MaterialTheme.colorScheme.onSurfaceVariant
                }

                Text(
                    text = directionLabel,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = directionColor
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

            // Party Name (only when available)
            item.partyName?.takeIf { it.isNotBlank() }?.let { party ->
                Text(
                    text = party,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }

            // Status, Payment Mode, and Source Badges
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                StatusBadge(uiModel = uiModel)

                uiModel.mappedPaymentMode?.let { mode ->
                    val modeText = when (mode) {
                        PaymentMode.CASH -> stringResource(R.string.payment_mode_cash)
                        PaymentMode.UPI -> stringResource(R.string.payment_mode_upi)
                        PaymentMode.BANK -> stringResource(R.string.payment_mode_bank)
                    }
                    InfoChip(text = modeText)
                }

                uiModel.sourceDisplayName?.let { source ->
                    InfoChip(text = source)
                }
            }

            // Timestamp
            Text(
                text = Formatters.formatTimestamp(item.postTimestamp),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.outline
            )

            // Duplicate Warning Banner (driven by structured metadata)
            if (uiModel.isSuspectedDuplicate) {
                DuplicateWarningBanner(confidence = item.duplicateConfidence)
            }

            // Ineligible Explanation for non-confirmable PENDING_REVIEW items
            if (isPendingReview && !uiModel.isEligibleForConfirmation) {
                IneligibleNotice(reason = uiModel.ineligibleReason)
            }

            // Actions for Pending Review items
            if (isPendingReview) {
                Spacer(modifier = Modifier.height(2.dp))
                if (uiModel.isEligibleForConfirmation) {
                    LedgerlyButton(
                        onClick = onReviewAndConfirm,
                        enabled = !isProcessing,
                        containerColor = if (item.direction == TransactionDirection.CREDIT) IncomeGreen else PrimaryBlue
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
                    shape = RoundedCornerShape(12.dp),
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
    val item = uiModel.item
    val (labelRes, bgColor, textColor) = when {
        item.reviewStatus == ReviewStatus.CONFIRMED ->
            Triple(R.string.inbox_status_confirmed, IncomeGreenContainer, OnIncomeGreenContainer)
        item.reviewStatus == ReviewStatus.DISMISSED ->
            Triple(R.string.inbox_status_dismissed, MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.colorScheme.onSurfaceVariant)
        uiModel.isEligibleForConfirmation ->
            Triple(R.string.inbox_status_settled, IncomeGreenContainer, OnIncomeGreenContainer)
        item.status == TransactionStatus.PENDING ->
            Triple(R.string.inbox_status_pending, WarningContainer, WarningContent)
        item.status == TransactionStatus.FAILED ->
            Triple(R.string.inbox_status_failed, ExpenseRedContainer, OnExpenseRedContainer)
        item.parseResultType == "AMBIGUOUS" ->
            Triple(R.string.inbox_status_ambiguous, WarningContainer, WarningContent)
        else ->
            Triple(R.string.inbox_status_unrecognized, MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.colorScheme.onSurfaceVariant)
    }

    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(bgColor)
            .padding(horizontal = 8.dp, vertical = 4.dp)
    ) {
        Text(
            text = stringResource(labelRes),
            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
            color = textColor
        )
    }
}

@Composable
private fun InfoChip(text: String) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .padding(horizontal = 8.dp, vertical = 4.dp)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun DuplicateWarningBanner(confidence: DuplicateMatchConfidence) {
    val messageRes = when (confidence) {
        DuplicateMatchConfidence.SUSPECTED_CROSS_CHANNEL -> R.string.inbox_duplicate_warning_cross_channel
        DuplicateMatchConfidence.SUSPECTED_FINGERPRINT -> R.string.inbox_duplicate_warning_fingerprint
        DuplicateMatchConfidence.HIGH_CONFIDENCE_EXACT -> R.string.inbox_duplicate_warning_exact
        DuplicateMatchConfidence.NONE -> return
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(WarningContainer)
            .padding(12.dp),
        verticalAlignment = Alignment.Top
    ) {
        Icon(
            imageVector = Icons.Default.Warning,
            contentDescription = null,
            tint = WarningContent,
            modifier = Modifier.size(20.dp)
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = stringResource(messageRes),
            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
            color = WarningContent
        )
    }
}

@Composable
private fun IneligibleNotice(reason: IneligibleReason) {
    val reasonRes = when (reason) {
        IneligibleReason.PENDING_PAYMENT -> R.string.inbox_ineligible_pending
        IneligibleReason.FAILED_PAYMENT -> R.string.inbox_ineligible_failed
        IneligibleReason.AMBIGUOUS_DETAILS -> R.string.inbox_ineligible_ambiguous
        IneligibleReason.UNRECOGNIZED_FORMAT -> R.string.inbox_ineligible_unrecognized
        IneligibleReason.INSUFFICIENT_SETTLEMENT_EVIDENCE -> R.string.inbox_ineligible_evidence
        IneligibleReason.NONE -> return
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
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
