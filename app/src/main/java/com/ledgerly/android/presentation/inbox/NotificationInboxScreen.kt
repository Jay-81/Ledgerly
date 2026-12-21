package com.ledgerly.android.presentation.inbox

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Inbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.ledgerly.android.R
import com.ledgerly.android.core.designsystem.components.LedgerlyEmptyState
import com.ledgerly.android.presentation.inbox.components.ConfirmInboxItemDialog
import com.ledgerly.android.presentation.inbox.components.InboxItemCard

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NotificationInboxScreen(
    onNavigateBack: () -> Unit,
    viewModel: NotificationInboxViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current

    val feedbackRes = uiState.feedbackMessageRes
    LaunchedEffect(feedbackRes) {
        if (feedbackRes != null) {
            snackbarHostState.showSnackbar(context.getString(feedbackRes))
            viewModel.clearFeedback()
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = stringResource(R.string.inbox_title),
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold)
                    )
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                )
            )
        },
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            TabRow(
                selectedTabIndex = uiState.selectedTab.ordinal,
                containerColor = MaterialTheme.colorScheme.background,
                contentColor = MaterialTheme.colorScheme.primary
            ) {
                Tab(
                    selected = uiState.selectedTab == InboxTab.PENDING,
                    onClick = { viewModel.selectTab(InboxTab.PENDING) },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                    text = {
                        Text(
                            text = stringResource(R.string.inbox_tab_pending, uiState.pendingCount),
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold)
                        )
                    }
                )
                Tab(
                    selected = uiState.selectedTab == InboxTab.HISTORY,
                    onClick = { viewModel.selectTab(InboxTab.HISTORY) },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                    text = {
                        Text(
                            text = stringResource(R.string.inbox_tab_history),
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold)
                        )
                    }
                )
            }

            if (uiState.isLoading) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator()
                }
            } else {
                val displayedItems = if (uiState.selectedTab == InboxTab.PENDING) {
                    uiState.pendingItems
                } else {
                    uiState.historyItems
                }

                if (displayedItems.isEmpty()) {
                    val isPendingTab = uiState.selectedTab == InboxTab.PENDING
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        LedgerlyEmptyState(
                            icon = if (isPendingTab) Icons.Default.Inbox else Icons.Default.History,
                            title = stringResource(
                                if (isPendingTab) R.string.inbox_empty_pending_title else R.string.inbox_empty_history_title
                            ),
                            subtitle = stringResource(
                                if (isPendingTab) R.string.inbox_empty_pending_subtitle else R.string.inbox_empty_history_subtitle
                            )
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        items(
                            items = displayedItems,
                            key = { it.item.id }
                        ) { uiModel ->
                            InboxItemCard(
                                uiModel = uiModel,
                                isProcessing = uiModel.item.id in uiState.processingItemIds,
                                onReviewAndConfirm = { viewModel.openConfirmDialog(uiModel) },
                                onDismiss = { viewModel.dismissItem(uiModel.item.id) }
                            )
                        }
                    }
                }
            }
        }
    }

    uiState.selectedItemForConfirm?.let { selectedItem ->
        ConfirmInboxItemDialog(
            uiModel = selectedItem,
            isProcessing = selectedItem.item.id in uiState.processingItemIds,
            onDismiss = { viewModel.dismissConfirmDialog() },
            onConfirm = { party, note, mode ->
                viewModel.confirmItem(
                    inboxId = selectedItem.item.id,
                    customPartyName = party,
                    customNote = note,
                    customPaymentMode = mode
                )
            }
        )
    }
}
