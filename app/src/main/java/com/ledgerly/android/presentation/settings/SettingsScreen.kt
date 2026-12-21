package com.ledgerly.android.presentation.settings

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.BrightnessAuto
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.ledgerly.android.BuildConfig
import com.ledgerly.android.R
import com.ledgerly.android.core.backup.BackupFormat
import com.ledgerly.android.core.designsystem.LedgerlyTheme
import com.ledgerly.android.core.designsystem.components.LedgerlyStatusBadge
import com.ledgerly.android.core.notification.NotificationPermissionHelper
import com.ledgerly.android.domain.model.AppThemeMode
import com.ledgerly.android.presentation.inbox.BankSmsCaptureSection
import java.text.SimpleDateFormat
import java.util.Arrays
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    onNavigateToLanguageSelection: () -> Unit,
    viewModel: SettingsViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val themeMode by viewModel.themeMode.collectAsState()
    val selectedLanguage by viewModel.selectedLanguage.collectAsState()
    val isNotificationAccessGranted by viewModel.isNotificationAccessGranted.collectAsState()
    val isListenerConnected by viewModel.isListenerConnected.collectAsState()
    val backupState by viewModel.backupState.collectAsState()

    var showCreatePasswordDialog by remember { mutableStateOf(false) }
    var pendingExportPassword by remember { mutableStateOf<CharArray?>(null) }
    var pendingRestoreUri by remember { mutableStateOf<Uri?>(null) }

    val createBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri ->
        val password = pendingExportPassword
        pendingExportPassword = null
        if (uri != null && password != null) {
            viewModel.exportBackup(uri, password, context.contentResolver)
        } else if (password != null) {
            Arrays.fill(password, '\u0000')
        }
    }

    val openBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            pendingRestoreUri = uri
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            pendingExportPassword?.let { Arrays.fill(it, '\u0000') }
            pendingExportPassword = null
        }
    }

    LaunchedEffect(Unit) {
        viewModel.refreshNotificationAccess(context)
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.refreshNotificationAccess(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = stringResource(R.string.nav_settings),
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold)
                    )
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                )
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // 1. Appearance (System Default / Light / Dark)
            SettingsSectionCard(title = stringResource(R.string.settings_appearance_title)) {
                Text(
                    text = stringResource(R.string.settings_appearance_subtitle),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(10.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val options = listOf(
                        Triple(AppThemeMode.SYSTEM, R.string.settings_theme_system, Icons.Default.BrightnessAuto),
                        Triple(AppThemeMode.LIGHT, R.string.settings_theme_light, Icons.Default.LightMode),
                        Triple(AppThemeMode.DARK, R.string.settings_theme_dark, Icons.Default.DarkMode)
                    )
                    options.forEach { (mode, labelRes, icon) ->
                        val selected = themeMode == mode
                        FilterChip(
                            selected = selected,
                            onClick = { viewModel.setThemeMode(mode) },
                            label = {
                                Text(
                                    text = stringResource(labelRes),
                                    style = MaterialTheme.typography.labelLarge
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = icon,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                            },
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                selectedLeadingIconColor = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        )
                    }
                }
            }

            // 2. Language
            SettingsSectionCard(title = stringResource(R.string.settings_language)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp)
                        .clickable { onNavigateToLanguageSelection() }
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.Language,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column {
                            Text(
                                text = selectedLanguage.nativeName,
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = selectedLanguage.englishName,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // 3. Payment Capture (Notification Access + Flavor-gated Bank SMS Capture)
            SettingsSectionCard(title = stringResource(R.string.settings_capture_title)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f).padding(end = 8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.NotificationsActive,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column {
                            Text(
                                text = stringResource(R.string.settings_notification_access_title),
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            val (statusText, bg, fg) = if (isNotificationAccessGranted) {
                                val text = if (isListenerConnected) {
                                    stringResource(R.string.settings_notification_access_active)
                                } else {
                                    stringResource(R.string.notification_permission_status_granted)
                                }
                                Triple(text, LedgerlyTheme.colors.incomeContainer, LedgerlyTheme.colors.onIncomeContainer)
                            } else {
                                Triple(
                                    stringResource(R.string.settings_notification_access_off),
                                    LedgerlyTheme.colors.neutralBadgeBg,
                                    LedgerlyTheme.colors.neutralBadgeFg
                                )
                            }
                            LedgerlyStatusBadge(text = statusText, backgroundColor = bg, contentColor = fg)
                        }
                    }

                    OutlinedButton(
                        onClick = {
                            context.startActivity(
                                NotificationPermissionHelper.createNotificationListenerSettingsIntent(context)
                            )
                        },
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.settings_manage_action),
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                }

                // Reuses existing BankSmsCaptureSection (automatically hidden in standard flavor)
                if (BuildConfig.SMS_CAPTURE_SUPPORTED) {
                    Spacer(modifier = Modifier.height(12.dp))
                    BankSmsCaptureSection(horizontalPadding = 0.dp)
                }
            }

            // 4. Encrypted Backup & Restore (.ledgerly)
            BackupRestoreSectionCard(
                backupState = backupState,
                onCreateBackupClick = {
                    viewModel.clearBackupState()
                    showCreatePasswordDialog = true
                },
                onRestoreBackupClick = {
                    viewModel.clearBackupState()
                    openBackupLauncher.launch(arrayOf("application/octet-stream", "*/*"))
                },
                onDismissStatus = { viewModel.clearBackupState() }
            )

            // 5. Offline & Privacy Guarantee
            SettingsSectionCard(title = stringResource(R.string.settings_privacy_title)) {
                Row(verticalAlignment = Alignment.Top) {
                    Icon(
                        imageVector = Icons.Default.Lock,
                        contentDescription = null,
                        tint = LedgerlyTheme.colors.income,
                        modifier = Modifier.padding(top = 2.dp)
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = stringResource(R.string.settings_privacy_body),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = stringResource(R.string.settings_version_format, BuildConfig.VERSION_NAME),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.outline
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))
        }
    }

    if (showCreatePasswordDialog) {
        CreateBackupPasswordDialog(
            onDismiss = { showCreatePasswordDialog = false },
            onConfirm = { passwordChars ->
                showCreatePasswordDialog = false
                pendingExportPassword?.let { Arrays.fill(it, '\u0000') }
                pendingExportPassword = passwordChars
                val stamp = SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date())
                createBackupLauncher.launch("ledgerly_backup_$stamp.${BackupFormat.FILE_EXTENSION}")
            }
        )
    }

    pendingRestoreUri?.let { uri ->
        RestoreBackupDialog(
            onDismiss = { pendingRestoreUri = null },
            onConfirm = { passwordChars, mode ->
                pendingRestoreUri = null
                viewModel.restoreBackup(uri, passwordChars, mode, context.contentResolver)
            }
        )
    }
}

@Composable
private fun SettingsSectionCard(
    title: String,
    content: @Composable () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.primary
            )
            Spacer(modifier = Modifier.height(10.dp))
            content()
        }
    }
}
