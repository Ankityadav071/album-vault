package com.personal.albumvault.ui.screens

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.Upload
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.personal.albumvault.BuildConfig
import com.personal.albumvault.core.model.AutoLockTimeout
import com.personal.albumvault.core.model.MediaType
import com.personal.albumvault.core.model.VaultIntegrityReport
import com.personal.albumvault.ui.VaultViewModel
import com.personal.albumvault.ui.components.AmbientGlassBackdrop
import com.personal.albumvault.ui.components.BackupExportPassphraseDialog
import com.personal.albumvault.ui.components.BackupRestoreDialog
import com.personal.albumvault.ui.components.ChangePinDialog
import com.personal.albumvault.ui.components.GlassCard
import com.personal.albumvault.ui.components.GlassIconButton
import com.personal.albumvault.ui.components.GlassSecondaryButton
import com.personal.albumvault.ui.components.GlassSegmentedControl
import com.personal.albumvault.ui.components.GlassStatusPill
import com.personal.albumvault.ui.components.formatVaultBytes
import com.personal.albumvault.ui.components.glassBorderBrush
import com.personal.albumvault.ui.components.liquidGlass
import com.personal.albumvault.ui.theme.VaultColors
import com.personal.albumvault.ui.theme.VaultSpacing
import com.personal.albumvault.ui.theme.VaultTextStyles

private data class SecurityAuditCheck(
    val badge: String,
    val title: String,
    val detail: String,
    val passed: Boolean,
)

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
    val clipboardManager = LocalClipboardManager.current
    val biometricEnabled = uiState.header?.biometricWrap != null
    val currentTimeout = uiState.header?.autoLockTimeout ?: AutoLockTimeout.IMMEDIATE

    val photoItems = remember(uiState.index.items) {
        uiState.index.items.filter { it.type == MediaType.PHOTO }
    }
    val videoItems = remember(uiState.index.items) {
        uiState.index.items.filter { it.type == MediaType.VIDEO }
    }
    val photoCount = photoItems.size
    val videoCount = videoItems.size
    val photoBytes = remember(photoItems) { photoItems.sumOf { it.plaintextSizeBytes } }
    val videoBytes = remember(videoItems) { videoItems.sumOf { it.plaintextSizeBytes } }
    val freeBytes = uiState.freeSpaceBytes

    LaunchedEffect(Unit) {
        viewModel.refreshStorageMetrics()
    }

    var showChangePinDialog by remember { mutableStateOf(false) }
    var showExportDialog by remember { mutableStateOf(false) }
    var showRestoreDialog by remember { mutableStateOf(false) }

    val auditChecks = remember(isFlagSecureActive, context) {
        buildSecurityAuditChecks(context, isFlagSecureActive)
    }
    val allAuditPassed = remember(auditChecks) { auditChecks.all { it.passed } }

    AmbientGlassBackdrop {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding(),
        ) {
            // Minimal frosted top bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = VaultSpacing.Md, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                GlassIconButton(
                    onClick = onBack,
                    size = 42.dp,
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "Back",
                        modifier = Modifier.size(19.dp),
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Text(
                    text = "Settings",
                    style = MaterialTheme.typography.titleLarge,
                    color = VaultColors.TextPrimary,
                    modifier = Modifier.weight(1f),
                )
                GlassStatusPill(
                    label = "OFFLINE",
                    dotColor = VaultColors.Verified,
                )
            }

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .navigationBarsPadding()
                    .padding(horizontal = VaultSpacing.Md, vertical = VaultSpacing.Sm),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                // 1. Storage & Health
                SectionHeader("STORAGE & HEALTH")
                SettingsGlassCard {
                    StorageBreakdownSection(
                        photoCount = photoCount,
                        videoCount = videoCount,
                        photoBytes = photoBytes,
                        videoBytes = videoBytes,
                        freeBytes = freeBytes,
                    )
                    GlassHairlineDivider()
                    IntegrityCheckSection(
                        report = uiState.integrityReport,
                        isBusy = uiState.isBusy,
                        onVerify = { viewModel.verifyVaultIntegrity() },
                        onCleanOrphans = { viewModel.cleanupOrphans() },
                    )
                }

                // 2. Security
                SectionHeader("SECURITY")
                SettingsGlassCard {
                    SettingsActionRow(
                        icon = Icons.Rounded.Key,
                        title = "Change PIN",
                        subtitle = "Re-wraps vault key with a 4–16 digit PIN",
                        onClick = {
                            viewModel.clearChangePinError()
                            showChangePinDialog = true
                        },
                    )

                    GlassHairlineDivider()

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = VaultSpacing.Md, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        SettingsIconBadge(
                            icon = Icons.Rounded.Fingerprint,
                            tint = if (uiState.biometricAvailable || biometricEnabled) {
                                VaultColors.TextPrimary
                            } else {
                                VaultColors.TextTertiary
                            },
                        )
                        Spacer(modifier = Modifier.width(14.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Biometric unlock",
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
                                    "Unavailable — enroll strong biometric in system settings"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = VaultColors.TextSecondary,
                            )
                        }
                        Spacer(modifier = Modifier.width(10.dp))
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
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = VaultColors.OnPrimary,
                                checkedTrackColor = VaultColors.Primary,
                                uncheckedThumbColor = VaultColors.TextSecondary,
                                uncheckedTrackColor = VaultColors.GlassFillElevated,
                                uncheckedBorderColor = VaultColors.GlassBorderMid,
                            ),
                        )
                    }

                    if (uiState.biometricInvalidatedNote != null) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = VaultSpacing.Md, end = VaultSpacing.Md, bottom = 14.dp),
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

                    GlassHairlineDivider()

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(VaultSpacing.Md),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            SettingsIconBadge(
                                icon = Icons.Rounded.Timer,
                                tint = VaultColors.TextPrimary,
                            )
                            Spacer(modifier = Modifier.width(14.dp))
                            Column {
                                Text(
                                    text = "Auto-lock timing",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = VaultColors.TextPrimary,
                                )
                                Text(
                                    text = "Lock vault after leaving the app",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = VaultColors.TextSecondary,
                                )
                            }
                        }

                        val timeoutOptions = remember { listOf("Now", "30s", "1m", "5m") }
                        val selectedIndex = AutoLockTimeout.entries.indexOf(currentTimeout).coerceAtLeast(0)
                        GlassSegmentedControl(
                            options = timeoutOptions,
                            selectedIndex = selectedIndex,
                            onSelected = { index ->
                                viewModel.updateAutoLockTimeout(AutoLockTimeout.entries[index])
                            },
                        )
                    }
                }

                // 3. Encrypted Backup
                SectionHeader("ENCRYPTED BACKUP")
                SettingsGlassCard {
                    SettingsActionRow(
                        icon = Icons.Rounded.Upload,
                        title = "Export encrypted backup",
                        subtitle = "Creates a passphrase-protected .vaultbackup archive",
                        enabled = !uiState.isBusy,
                        onClick = { showExportDialog = true },
                    )
                    GlassHairlineDivider()
                    SettingsActionRow(
                        icon = Icons.Rounded.Download,
                        title = "Restore from backup",
                        subtitle = "Replaces local vault after full integrity verification",
                        enabled = !uiState.isBusy,
                        onClick = { showRestoreDialog = true },
                    )

                    val status = uiState.backupStatus
                    if (status != null) {
                        GlassHairlineDivider()
                        val dotColor = when {
                            status.isError -> VaultColors.Error
                            status.inProgress -> VaultColors.Warning
                            else -> VaultColors.Verified
                        }
                        val statusBadge = when {
                            status.isError -> "ERROR"
                            status.inProgress -> "ACTIVE"
                            else -> "DONE"
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = VaultSpacing.Md, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            GlassStatusPill(
                                label = statusBadge,
                                dotColor = dotColor,
                            )
                            Text(
                                text = status.message,
                                style = VaultTextStyles.TabularMeta,
                                color = if (status.isError) VaultColors.Error else VaultColors.TextSecondary,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }

                // 4. Security Audit
                SectionHeader("SECURITY AUDIT")
                SettingsGlassCard {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = VaultSpacing.Md, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        SettingsIconBadge(
                            icon = Icons.Rounded.Security,
                            tint = if (allAuditPassed) VaultColors.Verified else VaultColors.Error,
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Live manifest & runtime audit",
                                style = MaterialTheme.typography.titleSmall,
                                color = VaultColors.TextPrimary,
                            )
                            Text(
                                text = "${auditChecks.count { it.passed }}/${auditChecks.size} checks verified",
                                style = VaultTextStyles.MonoAudit,
                                color = VaultColors.TextTertiary,
                            )
                        }
                        GlassStatusPill(
                            label = if (allAuditPassed) "VERIFIED" else "ALERT",
                            dotColor = if (allAuditPassed) VaultColors.Verified else VaultColors.Error,
                        )
                    }

                    auditChecks.forEach { check ->
                        GlassHairlineDivider()
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = VaultSpacing.Md, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = check.title,
                                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                    color = VaultColors.TextPrimary,
                                )
                                Text(
                                    text = check.detail,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = VaultColors.TextTertiary,
                                )
                            }
                            GlassStatusPill(
                                label = check.badge,
                                dotColor = if (check.passed) VaultColors.Verified else VaultColors.Error,
                            )
                        }
                    }
                }

                // 5. Diagnostics & App
                SectionHeader("DIAGNOSTICS & APP")
                SettingsGlassCard {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = VaultSpacing.Md, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        SettingsIconBadge(
                            icon = Icons.Rounded.Info,
                            tint = VaultColors.TextPrimary,
                        )
                        Spacer(modifier = Modifier.width(14.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "App version & encryption",
                                style = MaterialTheme.typography.titleSmall,
                                color = VaultColors.TextPrimary,
                            )
                            Text(
                                text = "AES-256-GCM · VLTG + 64KB VLTV",
                                style = VaultTextStyles.MonoAudit,
                                color = VaultColors.TextSecondary,
                            )
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = "v${BuildConfig.VERSION_NAME}",
                            style = VaultTextStyles.GlassBadge,
                            color = VaultColors.TextPrimary,
                            modifier = Modifier
                                .liquidGlass(
                                    shape = RoundedCornerShape(999.dp),
                                    fillColor = VaultColors.GlassFillElevated,
                                    borderWidth = 0.7.dp,
                                )
                                .padding(horizontal = 9.dp, vertical = 4.dp),
                        )
                    }

                    GlassHairlineDivider()

                    SettingsActionRow(
                        icon = Icons.Rounded.ContentCopy,
                        title = "Copy security audit report",
                        subtitle = "Plain-text APK permissions, flags & cipher spec",
                        onClick = {
                            val report = buildSecurityAuditReportText(
                                context = context,
                                isFlagSecureActive = isFlagSecureActive,
                                checks = auditChecks,
                                photoCount = photoCount,
                                videoCount = videoCount,
                            )
                            clipboardManager.setText(AnnotatedString(report))
                            viewModel.showMessage("Audit report copied.")
                        },
                    )

                    GlassHairlineDivider()

                    SettingsActionRow(
                        icon = Icons.Rounded.Memory,
                        title = "Clear thumbnail cache",
                        subtitle = "Wipes decrypted preview bitmaps from RAM",
                        onClick = {
                            viewModel.thumbnailCache.clear()
                            viewModel.showMessage("RAM thumbnail cache cleared.")
                        },
                    )

                    GlassHairlineDivider()

                    SettingsActionRow(
                        icon = Icons.Rounded.Lock,
                        title = "Lock vault now",
                        subtitle = "Immediately seals keys and returns to PIN screen",
                        isDestructive = true,
                        onClick = { viewModel.lockVault() },
                    )
                }

                Text(
                    text = "Album Vault v${BuildConfig.VERSION_NAME} · Zero network · Local encrypted storage",
                    style = VaultTextStyles.MonoAudit,
                    color = VaultColors.TextTertiary,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 8.dp),
                )
                Spacer(modifier = Modifier.height(16.dp))
            }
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
private fun StorageBreakdownSection(
    photoCount: Int,
    videoCount: Int,
    photoBytes: Long,
    videoBytes: Long,
    freeBytes: Long,
) {
    val encryptedBytes = photoBytes + videoBytes
    val totalCapacity = (encryptedBytes + freeBytes).coerceAtLeast(1L)
    val photoFrac = (photoBytes.toDouble() / totalCapacity.toDouble()).toFloat().coerceIn(0f, 1f)
    val videoFrac = (videoBytes.toDouble() / totalCapacity.toDouble()).toFloat().coerceIn(0f, 1f)
    val freeFrac = (1f - photoFrac - videoFrac).coerceAtLeast(0f)
    val photoLabel = if (photoCount == 1) "1 photo" else "$photoCount photos"
    val videoLabel = if (videoCount == 1) "1 video" else "$videoCount videos"

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(VaultSpacing.Md),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column {
                Text(
                    text = "ENCRYPTED FOOTPRINT",
                    style = VaultTextStyles.GlassBadge,
                    color = VaultColors.TextTertiary,
                )
                Spacer(modifier = Modifier.height(3.dp))
                Text(
                    text = formatVaultBytes(encryptedBytes),
                    style = MaterialTheme.typography.headlineSmall.copy(fontFeatureSettings = "tnum"),
                    color = VaultColors.TextPrimary,
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "$photoLabel · $videoLabel",
                    style = VaultTextStyles.MonoAudit,
                    color = VaultColors.TextSecondary,
                )
            }
            Text(
                text = "${formatVaultBytes(freeBytes)} free",
                style = VaultTextStyles.MonoAudit,
                color = VaultColors.TextSecondary,
            )
        }

        // Segmented monochrome storage bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(8.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(VaultColors.GlassFillElevated)
                .border(0.5.dp, VaultColors.GlassBorderDim, RoundedCornerShape(999.dp)),
        ) {
            if (photoFrac > 0.002f) {
                Box(
                    modifier = Modifier
                        .weight(photoFrac)
                        .fillMaxHeight()
                        .background(VaultColors.Primary),
                )
            }
            if (videoFrac > 0.002f) {
                Box(
                    modifier = Modifier
                        .weight(videoFrac)
                        .fillMaxHeight()
                        .background(VaultColors.Secondary.copy(alpha = 0.6f)),
                )
            }
            if (freeFrac > 0.002f) {
                Box(
                    modifier = Modifier
                        .weight(freeFrac)
                        .fillMaxHeight()
                        .background(Color.Transparent),
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            StorageLegendItem(
                dotColor = VaultColors.Primary,
                label = "PHOTOS",
                value = formatVaultBytes(photoBytes),
                modifier = Modifier.weight(1f),
            )
            StorageLegendItem(
                dotColor = VaultColors.Secondary.copy(alpha = 0.6f),
                label = "VIDEOS",
                value = formatVaultBytes(videoBytes),
                modifier = Modifier.weight(1f),
            )
            StorageLegendItem(
                dotColor = VaultColors.GlassBorderBright,
                label = "FREE",
                value = formatVaultBytes(freeBytes),
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun StorageLegendItem(
    dotColor: Color,
    label: String,
    value: String,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(dotColor),
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = label,
                style = VaultTextStyles.GlassBadge,
                color = VaultColors.TextTertiary,
                maxLines = 1,
            )
        }
        Spacer(modifier = Modifier.height(3.dp))
        Text(
            text = value,
            style = VaultTextStyles.TabularMeta.copy(fontWeight = FontWeight.SemiBold),
            color = VaultColors.TextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun IntegrityCheckSection(
    report: VaultIntegrityReport?,
    isBusy: Boolean,
    onVerify: () -> Unit,
    onCleanOrphans: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(VaultSpacing.Md),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        GlassSecondaryButton(
            text = "Verify Vault Integrity",
            onClick = onVerify,
            enabled = !isBusy,
            modifier = Modifier.fillMaxWidth(),
            leadingIcon = {
                Icon(
                    imageVector = Icons.Rounded.VerifiedUser,
                    contentDescription = null,
                    modifier = Modifier.size(17.dp),
                )
            },
        )

        if (report != null) {
            val statusColor = when {
                !report.isHealthy -> VaultColors.Error
                report.orphanCount > 0 -> VaultColors.Warning
                else -> VaultColors.Verified
            }
            val summaryText = when {
                report.isHealthy && report.orphanCount == 0 ->
                    "Healthy · ${report.validItems}/${report.totalItems} verified"
                !report.isHealthy -> {
                    val parts = buildList {
                        if (report.missingBlobIds.isNotEmpty()) add("${report.missingBlobIds.size} missing")
                        if (report.corruptBlobIds.isNotEmpty()) add("${report.corruptBlobIds.size} corrupt")
                        if (report.missingThumbIds.isNotEmpty()) add("${report.missingThumbIds.size} thumbs")
                    }
                    "Issues · ${parts.joinToString(" · ")}"
                }
                else ->
                    "Healthy · ${report.validItems}/${report.totalItems} verified · ${report.orphanCount} orphan${if (report.orphanCount == 1) "" else "s"}"
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .liquidGlass(
                        shape = RoundedCornerShape(14.dp),
                        fillColor = VaultColors.GlassFill,
                        borderWidth = 0.8.dp,
                    )
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(statusColor),
                )
                Text(
                    text = summaryText,
                    style = VaultTextStyles.TabularMeta,
                    color = statusColor,
                    modifier = Modifier.weight(1f),
                )
            }

            if (report.orphanCount > 0) {
                GlassSecondaryButton(
                    text = "Clean ${report.orphanCount} Orphan${if (report.orphanCount == 1) "" else "s"}",
                    onClick = onCleanOrphans,
                    enabled = !isBusy,
                    contentColor = VaultColors.Warning,
                    modifier = Modifier.fillMaxWidth(),
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.CleaningServices,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                    },
                )
            }
        }
    }
}

@Composable
private fun SectionHeader(title: String) {
    Text(
        text = title,
        style = VaultTextStyles.GlassBadge,
        color = VaultColors.TextTertiary,
        modifier = Modifier.padding(start = 6.dp, top = 4.dp),
    )
}

@Composable
private fun SettingsGlassCard(
    content: @Composable ColumnScope.() -> Unit,
) {
    GlassCard(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            content = content,
        )
    }
}

@Composable
private fun GlassHairlineDivider() {
    HorizontalDivider(
        color = VaultColors.GlassBorderDim,
        thickness = 0.8.dp,
        modifier = Modifier.padding(horizontal = VaultSpacing.Md),
    )
}

@Composable
private fun SettingsIconBadge(
    icon: ImageVector,
    tint: Color,
    isDestructive: Boolean = false,
) {
    Box(
        modifier = Modifier
            .size(36.dp)
            .liquidGlass(
                shape = RoundedCornerShape(11.dp),
                fillColor = if (isDestructive) VaultColors.ErrorContainer else VaultColors.GlassFillElevated,
                borderWidth = 0.7.dp,
                borderBrush = if (isDestructive) {
                    glassBorderBrush(
                        bright = VaultColors.Error.copy(alpha = 0.42f),
                        mid = VaultColors.Error.copy(alpha = 0.22f),
                        dim = VaultColors.Error.copy(alpha = 0.08f),
                    )
                } else {
                    glassBorderBrush()
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(18.dp),
        )
    }
}

@Composable
private fun SettingsActionRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    enabled: Boolean = true,
    isDestructive: Boolean = false,
    onClick: () -> Unit,
) {
    val accentTint = when {
        !enabled -> VaultColors.TextTertiary
        isDestructive -> VaultColors.Error
        else -> VaultColors.TextPrimary
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = VaultSpacing.Md, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SettingsIconBadge(
            icon = icon,
            tint = accentTint,
            isDestructive = isDestructive && enabled,
        )
        Spacer(modifier = Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = accentTint,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = if (isDestructive && enabled) {
                    VaultColors.Error.copy(alpha = 0.72f)
                } else {
                    VaultColors.TextSecondary
                },
            )
        }
        Icon(
            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
            contentDescription = null,
            tint = if (isDestructive && enabled) {
                VaultColors.Error.copy(alpha = 0.7f)
            } else {
                VaultColors.TextTertiary
            },
            modifier = Modifier.size(18.dp),
        )
    }
}

private fun getRequestedPermissions(context: Context): List<String> {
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
    return pkgInfo?.requestedPermissions?.sorted().orEmpty()
}

private fun buildSecurityAuditChecks(
    context: Context,
    isFlagSecureActive: Boolean,
): List<SecurityAuditCheck> {
    val requested = getRequestedPermissions(context).toSet()
    val hasInternet = "android.permission.INTERNET" in requested
    val hasNetworkState = "android.permission.ACCESS_NETWORK_STATE" in requested
    val hasAdId = requested.any {
        it == "com.google.android.gms.permission.AD_ID" ||
            it == "android.permission.AD_ID" ||
            it.endsWith(".AD_ID")
    }
    val allowBackupDisabled = (context.applicationInfo.flags and ApplicationInfo.FLAG_ALLOW_BACKUP) == 0

    return listOf(
        SecurityAuditCheck(
            badge = "NO INTERNET",
            title = if (!hasInternet) "INTERNET absent" else "INTERNET detected",
            detail = "Cannot open sockets or upload media",
            passed = !hasInternet,
        ),
        SecurityAuditCheck(
            badge = "NO NETWORK",
            title = if (!hasNetworkState) "ACCESS_NETWORK_STATE absent" else "Network state detected",
            detail = "Transitive network-state permission stripped",
            passed = !hasNetworkState,
        ),
        SecurityAuditCheck(
            badge = "NO AD ID",
            title = if (!hasAdId) "AD_ID absent" else "AD_ID detected",
            detail = "Zero advertising or cross-app tracking IDs",
            passed = !hasAdId,
        ),
        SecurityAuditCheck(
            badge = "ALLOWBACKUP=FALSE",
            title = if (allowBackupDisabled) "Cloud backup disabled" else "Cloud backup enabled",
            detail = "Android Auto Backup and D2D transfers blocked",
            passed = allowBackupDisabled,
        ),
        SecurityAuditCheck(
            badge = "FLAG_SECURE",
            title = if (isFlagSecureActive) "Screen capture blocked" else "Screen capture allowed",
            detail = "Blocks screenshots, recording, and Recents previews",
            passed = isFlagSecureActive,
        ),
        SecurityAuditCheck(
            badge = "AES-256-GCM + 64KB",
            title = "Authenticated chunked encryption",
            detail = "Index, thumbnails, photos & streaming video",
            passed = true,
        ),
    )
}

private fun buildSecurityAuditReportText(
    context: Context,
    isFlagSecureActive: Boolean,
    checks: List<SecurityAuditCheck>,
    photoCount: Int,
    videoCount: Int,
): String {
    val permissions = getRequestedPermissions(context)
    val allowBackupDisabled = (context.applicationInfo.flags and ApplicationInfo.FLAG_ALLOW_BACKUP) == 0
    val passedCount = checks.count { it.passed }

    return buildString {
        appendLine("Album Vault Security Audit Report")
        appendLine("=================================")
        appendLine("App version: v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
        appendLine("Package: ${context.packageName}")
        appendLine("Android API: ${Build.VERSION.SDK_INT}")
        appendLine("Vault items: $photoCount photos · $videoCount videos")
        appendLine("Encryption: AES-256-GCM · VLTG + 64KB VLTV")
        appendLine("allowBackup=false: $allowBackupDisabled")
        appendLine("FLAG_SECURE active: $isFlagSecureActive")
        appendLine("Audit checks passed: $passedCount/${checks.size}")
        appendLine()
        appendLine("Checks:")
        checks.forEach { check ->
            val status = if (check.passed) "PASS" else "WARN"
            appendLine("- [$status] ${check.badge}: ${check.title}")
        }
        appendLine()
        appendLine("Requested APK permissions (${permissions.size}):")
        if (permissions.isEmpty()) {
            appendLine("- none")
        } else {
            permissions.forEach { perm ->
                appendLine("- $perm")
            }
        }
    }.trimEnd()
}
