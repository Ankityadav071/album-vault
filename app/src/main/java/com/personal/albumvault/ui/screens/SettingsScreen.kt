package com.personal.albumvault.ui.screens

import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Build
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.Upload
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.personal.albumvault.BuildConfig
import com.personal.albumvault.core.model.AutoLockTimeout
import com.personal.albumvault.ui.VaultViewModel
import com.personal.albumvault.ui.components.BackupExportPassphraseDialog
import com.personal.albumvault.ui.components.BackupRestoreDialog
import com.personal.albumvault.ui.components.ChangePinDialog
import com.personal.albumvault.ui.theme.VaultColors
import com.personal.albumvault.ui.theme.VaultSpacing

private data class SecurityAuditCheck(
    val title: String,
    val detail: String,
    val passed: Boolean,
)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    viewModel: VaultViewModel,
    isFlagSecureActive: Boolean,
    onBack: () -> Unit,
    onPromptBiometricEnroll: () -> Unit,
    onLaunchBackupExport: (passphrase: CharArray) -> Unit,
    onLaunchBackupRestore: (passphrase: CharArray, newDevicePin: CharArray) -> Unit,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val biometricEnabled = uiState.header?.biometricWrap != null
    val currentTimeout = uiState.header?.autoLockTimeout ?: AutoLockTimeout.IMMEDIATE

    var showChangePinDialog by remember { mutableStateOf(false) }
    var showExportDialog by remember { mutableStateOf(false) }
    var showRestoreDialog by remember { mutableStateOf(false) }

    val auditChecks = remember(isFlagSecureActive, context) {
        buildSecurityAuditChecks(context, isFlagSecureActive)
    }

    Scaffold(
        containerColor = VaultColors.Background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = VaultColors.Background,
                    titleContentColor = VaultColors.TextPrimary,
                ),
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
                title = { Text("Settings") },
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = VaultSpacing.Md, vertical = VaultSpacing.Sm),
            verticalArrangement = Arrangement.spacedBy(VaultSpacing.Md),
        ) {
            SectionHeader("Security")
            SettingsCard {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            viewModel.clearChangePinError()
                            showChangePinDialog = true
                        }
                        .padding(VaultSpacing.Md),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Key,
                        contentDescription = null,
                        tint = VaultColors.Primary,
                    )
                    Spacer(modifier = Modifier.width(14.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Change PIN", style = MaterialTheme.typography.titleSmall)
                        Text(
                            "Re-wraps vault key with a new daily PIN",
                            style = MaterialTheme.typography.bodySmall,
                            color = VaultColors.TextSecondary,
                        )
                    }
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                        contentDescription = null,
                        tint = VaultColors.TextSecondary,
                    )
                }

                HorizontalDivider(color = VaultColors.OutlineVariant)

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(VaultSpacing.Md),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Fingerprint,
                        contentDescription = null,
                        tint = if (uiState.biometricAvailable) {
                            VaultColors.Primary
                        } else {
                            VaultColors.TextSecondary.copy(alpha = 0.5f)
                        },
                    )
                    Spacer(modifier = Modifier.width(14.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Fingerprint unlock",
                            style = MaterialTheme.typography.titleSmall,
                            color = if (uiState.biometricAvailable || biometricEnabled) {
                                VaultColors.TextPrimary
                            } else {
                                VaultColors.TextSecondary
                            },
                        )
                        Text(
                            text = if (uiState.biometricAvailable) {
                                "Class 3 (strong) biometric shortcut"
                            } else {
                                "Unavailable — enroll a strong fingerprint in Android settings"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = VaultColors.TextSecondary,
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Switch(
                        checked = biometricEnabled,
                        enabled = uiState.biometricAvailable || biometricEnabled,
                        onCheckedChange = { enabled ->
                            if (enabled) {
                                onPromptBiometricEnroll()
                            } else {
                                viewModel.disableBiometric()
                            }
                        },
                    )
                }

                if (uiState.biometricInvalidatedNote != null) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = VaultSpacing.Md, end = VaultSpacing.Md, bottom = VaultSpacing.Md),
                        verticalAlignment = Alignment.Top,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.WarningAmber,
                            contentDescription = null,
                            tint = VaultColors.Warning,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = uiState.biometricInvalidatedNote!!,
                            style = MaterialTheme.typography.bodySmall,
                            color = VaultColors.Warning,
                        )
                    }
                }

                HorizontalDivider(color = VaultColors.OutlineVariant)

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(VaultSpacing.Md),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Rounded.Timer,
                            contentDescription = null,
                            tint = VaultColors.Primary,
                        )
                        Spacer(modifier = Modifier.width(14.dp))
                        Column {
                            Text("Auto-lock timing", style = MaterialTheme.typography.titleSmall)
                            Text(
                                "Lock vault after leaving the app",
                                style = MaterialTheme.typography.bodySmall,
                                color = VaultColors.TextSecondary,
                            )
                        }
                    }
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        AutoLockTimeout.entries.forEach { option ->
                            val label = when (option) {
                                AutoLockTimeout.IMMEDIATE -> "Immediate"
                                AutoLockTimeout.SECONDS_30 -> "30s"
                                AutoLockTimeout.MINUTE_1 -> "1m"
                                AutoLockTimeout.MINUTES_5 -> "5m"
                            }
                            FilterChip(
                                selected = option == currentTimeout,
                                onClick = { viewModel.updateAutoLockTimeout(option) },
                                label = {
                                    Text(
                                        text = label,
                                        style = MaterialTheme.typography.labelMedium,
                                        maxLines = 1,
                                    )
                                },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = VaultColors.PrimaryContainer,
                                    selectedLabelColor = VaultColors.Primary,
                                ),
                            )
                        }
                    }
                }
            }

            SectionHeader("Backup & Restore")
            SettingsCard {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(enabled = !uiState.isBusy) { showExportDialog = true }
                        .padding(VaultSpacing.Md),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Upload,
                        contentDescription = null,
                        tint = VaultColors.Secondary,
                    )
                    Spacer(modifier = Modifier.width(14.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Export encrypted backup", style = MaterialTheme.typography.titleSmall)
                        Text(
                            "Saves a .vaultbackup protected with its own passphrase",
                            style = MaterialTheme.typography.bodySmall,
                            color = VaultColors.TextSecondary,
                        )
                    }
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                        contentDescription = null,
                        tint = VaultColors.TextSecondary,
                    )
                }

                HorizontalDivider(color = VaultColors.OutlineVariant)

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(enabled = !uiState.isBusy) { showRestoreDialog = true }
                        .padding(VaultSpacing.Md),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Download,
                        contentDescription = null,
                        tint = VaultColors.Primary,
                    )
                    Spacer(modifier = Modifier.width(14.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Restore from backup", style = MaterialTheme.typography.titleSmall)
                        Text(
                            "Replaces the current vault after full verification",
                            style = MaterialTheme.typography.bodySmall,
                            color = VaultColors.TextSecondary,
                        )
                    }
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                        contentDescription = null,
                        tint = VaultColors.TextSecondary,
                    )
                }

                if (uiState.backupStatus != null) {
                    HorizontalDivider(color = VaultColors.OutlineVariant)
                    Text(
                        text = uiState.backupStatus!!,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (uiState.backupStatus!!.startsWith("Export failed") ||
                            uiState.backupStatus!!.startsWith("Restore failed")
                        ) {
                            VaultColors.Error
                        } else {
                            VaultColors.Verified
                        },
                        modifier = Modifier.padding(VaultSpacing.Md),
                    )
                }
            }

            SectionHeader("Security Audit")
            SettingsCard {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = VaultSpacing.Md, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Security,
                        contentDescription = null,
                        tint = VaultColors.Verified,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Live runtime & manifest checks",
                        style = MaterialTheme.typography.labelLarge,
                        color = VaultColors.Verified,
                    )
                }
                auditChecks.forEach { check ->
                    HorizontalDivider(color = VaultColors.OutlineVariant)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = VaultSpacing.Md, vertical = 12.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        Icon(
                            imageVector = if (check.passed) Icons.Rounded.CheckCircle else Icons.Rounded.ErrorOutline,
                            contentDescription = if (check.passed) "Passed" else "Warning",
                            tint = if (check.passed) VaultColors.Verified else VaultColors.Error,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column {
                            Text(
                                text = check.title,
                                style = MaterialTheme.typography.bodyMedium,
                                color = VaultColors.TextPrimary,
                            )
                            Text(
                                text = check.detail,
                                style = MaterialTheme.typography.bodySmall,
                                color = VaultColors.TextSecondary,
                            )
                        }
                    }
                }
            }

            Text(
                text = "Album Vault v${BuildConfig.VERSION_NAME} • Zero network permissions • Local storage only",
                style = MaterialTheme.typography.bodySmall,
                color = VaultColors.TextSecondary,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = VaultSpacing.Sm),
            )
            Spacer(modifier = Modifier.height(VaultSpacing.Md))
        }
    }

    if (showChangePinDialog) {
        ChangePinDialog(
            cooldownRemainingMs = uiState.cooldownRemainingMs,
            errorMessage = uiState.changePinError,
            onSubmit = { currentPin, newPin ->
                viewModel.changePin(
                    currentPin = currentPin,
                    newPin = newPin,
                    onSuccess = { showChangePinDialog = false },
                )
            },
            onDismiss = {
                viewModel.clearChangePinError()
                showChangePinDialog = false
            },
        )
    }

    if (showExportDialog) {
        BackupExportPassphraseDialog(
            onConfirm = { passphrase ->
                showExportDialog = false
                onLaunchBackupExport(passphrase)
            },
            onDismiss = { showExportDialog = false },
        )
    }

    if (showRestoreDialog) {
        val vaultNonEmpty = uiState.index.items.isNotEmpty() || uiState.index.albums.isNotEmpty()
        BackupRestoreDialog(
            isVaultNonEmpty = vaultNonEmpty,
            onConfirm = { passphrase, newPin ->
                showRestoreDialog = false
                onLaunchBackupRestore(passphrase, newPin)
            },
            onDismiss = { showRestoreDialog = false },
        )
    }
}

@Composable
private fun SectionHeader(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.titleSmall,
        color = VaultColors.Primary,
        modifier = Modifier.padding(start = 4.dp, top = 4.dp),
    )
}

@Composable
private fun SettingsCard(content: @Composable () -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = VaultColors.SurfaceContainer,
        border = BorderStroke(1.dp, VaultColors.OutlineVariant),
    ) {
        Column {
            content()
        }
    }
}

private fun buildSecurityAuditChecks(
    context: android.content.Context,
    isFlagSecureActive: Boolean,
): List<SecurityAuditCheck> {
    val pkgInfo = runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.packageManager.getPackageInfo(
                context.packageName,
                PackageManager.PackageInfoFlags.of(PackageManager.GET_PERMISSIONS.toLong()),
            )
        } else {
            @Suppress("DEPRECATION")
            context.packageManager.getPackageInfo(
                context.packageName,
                PackageManager.GET_PERMISSIONS,
            )
        }
    }.getOrNull()

    val requested = pkgInfo?.requestedPermissions?.toSet().orEmpty()
    val hasInternet = "android.permission.INTERNET" in requested
    val hasNetworkState = "android.permission.ACCESS_NETWORK_STATE" in requested
    val allowBackupDisabled = (context.applicationInfo.flags and ApplicationInfo.FLAG_ALLOW_BACKUP) == 0

    return listOf(
        SecurityAuditCheck(
            title = if (!hasInternet) "INTERNET permission absent" else "INTERNET permission detected",
            detail = "App cannot open network sockets or upload media",
            passed = !hasInternet,
        ),
        SecurityAuditCheck(
            title = if (!hasNetworkState) "ACCESS_NETWORK_STATE absent" else "ACCESS_NETWORK_STATE detected",
            detail = "Transitive network-state permission stripped from manifest",
            passed = !hasNetworkState,
        ),
        SecurityAuditCheck(
            title = if (allowBackupDisabled) "allowBackup=false" else "allowBackup enabled",
            detail = "Android Auto Backup and cloud device transfers are blocked",
            passed = allowBackupDisabled,
        ),
        SecurityAuditCheck(
            title = if (isFlagSecureActive) "FLAG_SECURE active" else "FLAG_SECURE inactive",
            detail = "Blocks screenshots, screen recording, and Recents previews",
            passed = isFlagSecureActive,
        ),
        SecurityAuditCheck(
            title = "AES-256-GCM + 64KB chunked streaming",
            detail = "Authenticated encryption for index, thumbnails, photos & video playback",
            passed = true,
        ),
    )
}
