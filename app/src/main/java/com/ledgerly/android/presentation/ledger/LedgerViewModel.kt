package com.ledgerly.android.presentation.ledger

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ledgerly.android.domain.model.LedgerSummary
import com.ledgerly.android.domain.model.PaymentMode
import com.ledgerly.android.domain.model.Transaction
import com.ledgerly.android.domain.model.TransactionType
import com.ledgerly.android.domain.repository.NotificationInboxRepository
import com.ledgerly.android.domain.repository.TransactionRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class LedgerViewModel @Inject constructor(
    private val transactionRepository: TransactionRepository,
    notificationInboxRepository: NotificationInboxRepository
) : ViewModel() {

    val pendingInboxCount: StateFlow<Int> = notificationInboxRepository.getPendingReviewItems()
        .map { it.size }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = 0
        )

    val transactions: StateFlow<List<Transaction>> = transactionRepository.getTransactions()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

    val ledgerSummary: StateFlow<LedgerSummary> = transactionRepository.getLedgerSummary()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = LedgerSummary()
        )

    fun recordTransaction(
        amountInRupees: Double,
        type: TransactionType,
        partyName: String,
        note: String,
        paymentMode: PaymentMode
    ) {
        if (amountInRupees <= 0) return
        val amountInPaise = (amountInRupees * 100).toLong()
        val transaction = Transaction(
            amountInPaise = amountInPaise,
            type = type,
            partyName = partyName.trim(),
            note = note.trim(),
            paymentMode = paymentMode,
            timestamp = System.currentTimeMillis()
        )
        viewModelScope.launch {
            transactionRepository.insertTransaction(transaction)
        }
    }

    fun deleteTransaction(transaction: Transaction) {
        viewModelScope.launch {
            transactionRepository.deleteTransaction(transaction)
        }
    }
}
