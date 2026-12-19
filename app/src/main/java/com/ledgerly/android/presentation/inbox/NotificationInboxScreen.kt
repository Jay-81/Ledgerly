package com.ledgerly.android.presentation.inbox

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.ledgerly.android.R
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
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = stringResource(R.string.inbox_title),
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold)
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.inbox_navigate_back)
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface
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
            TabRow(selectedTabIndex = uiState.selectedTab.ordinal) {
                Tab(
                    selected = uiState.selectedTab == InboxTab.PENDING,
                    onClick = { viewModel.selectTab(InboxTab.PENDING) },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                    text = {
                        Text(
                            text = stringResource(R.string.inbox_tab_pending, uiState.pendingCount),
                            style = MaterialTheme.typography.titleMedium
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
                            style = MaterialTheme.typography.titleMedium
                        )
                    }
                )
            }

            if (uiState.isLoading) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator()
                }
            } else {
                val displayedItems = when (uiState.selectedTab) {
                    InboxTab.PENDING -> uiState.pendingItems
                    InboxTab.HISTORY -> uiState.historyItems
                }

                if (displayedItems.isEmpty()) {
                    val emptyTitle = if (uiState.selectedTab == InboxTab.PENDING) {
                        R.string.inbox_empty_pending_title
                    } else {
                        R.string.inbox_empty_history_title
                    }
                    val emptySubtitle = if (uiState.selectedTab == InboxTab.PENDING) {
                        R.string.inbox_empty_pending_subtitle
                    } else {
                        R.string.inbox_empty_history_subtitle
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier.padding(32.dp)
                        ) {
                            Text(
                                text = stringResource(emptyTitle),
                                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                                textAlign = TextAlign.Center,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = stringResource(emptySubtitle),
                                style = MaterialTheme.typography.bodyLarge,
                                textAlign = TextAlign.Center,
                                color = MaterialTheme.colorScheme.outline
                            )
                        }
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.weight(1f),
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

    uiState.selectedItemForConfirm?.let { itemToConfirm ->
        ConfirmInboxItemDialog(
            uiModel = itemToConfirm,
            isProcessing = itemToConfirm.item.id in uiState.processingItemIds,
            onDismiss = { viewModel.dismissConfirmDialog() },
            onConfirm = { party, note, mode ->
                viewModel.confirmItem(
                    inboxId = itemToConfirm.item.id,
                    customPartyName = party,
                    customNote = note,
                    customPaymentMode = mode
                )
            }
        )
    }
}
