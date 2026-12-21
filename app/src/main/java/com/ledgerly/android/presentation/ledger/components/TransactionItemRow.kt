package com.ledgerly.android.presentation.ledger.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ledgerly.android.R
import com.ledgerly.android.core.designsystem.LedgerlyTheme
import com.ledgerly.android.core.designsystem.components.LedgerlyStatusBadge
import com.ledgerly.android.core.localization.Formatters
import com.ledgerly.android.domain.model.PaymentMode
import com.ledgerly.android.domain.model.Transaction
import com.ledgerly.android.domain.model.TransactionType

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TransactionItemRow(
    transaction: Transaction,
    showTimeOnly: Boolean = false,
    onClick: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val ext = LedgerlyTheme.colors
    val isCredit = transaction.type == TransactionType.CREDIT
    val accentColor = if (isCredit) ext.income else ext.expense
    val containerColor = if (isCredit) ext.incomeContainer else ext.expenseContainer

    val modeIcon = when (transaction.paymentMode) {
        PaymentMode.CASH -> Icons.Default.Payments
        PaymentMode.UPI -> Icons.Default.QrCode2
        PaymentMode.BANK -> Icons.Default.AccountBalance
    }
    val modeLabel = when (transaction.paymentMode) {
        PaymentMode.CASH -> stringResource(R.string.payment_mode_cash)
        PaymentMode.UPI -> stringResource(R.string.payment_mode_upi)
        PaymentMode.BANK -> stringResource(R.string.payment_mode_bank)
    }

    Card(
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 68.dp)
            .clip(MaterialTheme.shapes.medium)
            .clickable(onClick = onClick),
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.weight(1f).padding(end = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .clip(CircleShape)
                        .background(containerColor),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = modeIcon,
                        contentDescription = modeLabel,
                        tint = accentColor,
                        modifier = Modifier.size(20.dp)
                    )
                }

                Spacer(modifier = Modifier.width(12.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = transaction.partyName.ifBlank {
                            if (isCredit) stringResource(R.string.cash_in) else stringResource(R.string.cash_out)
                        },
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )

                    Spacer(modifier = Modifier.height(4.dp))

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        LedgerlyStatusBadge(
                            text = modeLabel,
                            backgroundColor = ext.neutralBadgeBg,
                            contentColor = ext.neutralBadgeFg
                        )
                        Text(
                            text = if (showTimeOnly) {
                                Formatters.formatTimeOnly(transaction.timestamp)
                            } else {
                                Formatters.formatTimestamp(transaction.timestamp)
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.align(Alignment.CenterVertically)
                        )
                    }

                    if (transaction.note.isNotBlank()) {
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = transaction.note,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            val prefix = if (isCredit) "+ " else "- "
            Text(
                text = prefix + Formatters.formatPaiseToInr(transaction.amountInPaise),
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                color = accentColor
            )
        }
    }
}
