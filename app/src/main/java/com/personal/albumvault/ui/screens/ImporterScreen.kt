package com.personal.albumvault.ui.screens

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.util.LruCache
import android.util.Size
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SelectAll
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.personal.albumvault.core.model.MediaType
import com.personal.albumvault.core.model.PendingDeleteEntry
import com.personal.albumvault.core.model.VaultAlbum
import com.personal.albumvault.media.DeviceAlbum
import com.personal.albumvault.media.DeviceMediaItem
import com.personal.albumvault.media.ImportBatchPlanner
import com.personal.albumvault.media.MediaImporter
import com.personal.albumvault.ui.VaultViewModel
import com.personal.albumvault.ui.components.AlbumNameDialog
import com.personal.albumvault.ui.components.AmbientGlassBackdrop
import com.personal.albumvault.ui.components.GlassCard
import com.personal.albumvault.ui.components.GlassIconButton
import com.personal.albumvault.ui.components.GlassSecondaryButton
import com.personal.albumvault.ui.components.GlassSegmentedControl
import com.personal.albumvault.ui.components.GlassStatusPill
import com.personal.albumvault.ui.components.VercelPrimaryButton
import com.personal.albumvault.ui.components.formatDurationBadge
import com.personal.albumvault.ui.components.formatVaultBytes
import com.personal.albumvault.ui.components.glassBorderBrush
import com.personal.albumvault.ui.components.liquidGlass
import com.personal.albumvault.ui.theme.VaultColors
import com.personal.albumvault.ui.theme.VaultSpacing
import com.personal.albumvault.ui.theme.VaultTextStyles
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean

private enum class MediaAccessLevel {
    NONE,
    PARTIAL,
    FULL,
}

private data class BatchPlanConfirm(
    val batches: List<List<DeviceMediaItem>>,
    val freeBytes: Long,
    val totalBytes: Long,
    val isTight: Boolean,
)

private data class BatchSummaryState(
    val batchNumber: Int,
    val totalBatches: Int,
    val importedCount: Int,
    val failedNames: List<String>,
    val pausedEarly: Boolean,
    val remainingItems: List<DeviceMediaItem>,
)

@Composable
fun ImporterScreen(
    targetAlbumId: String?,
    viewModel: VaultViewModel,
    onBack: () -> Unit,
    onLaunchDeleteRequest: (List<PendingDeleteEntry>) -> Unit,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()

    val deviceThumbCache = remember {
        object : LruCache<String, Bitmap>(4 * 1024 * 1024) {
            override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount.coerceAtLeast(1)
        }
    }
    DisposableEffect(Unit) {
        onDispose {
            deviceThumbCache.evictAll()
        }
    }

    var accessLevel by remember { mutableStateOf(queryMediaAccessLevel(context)) }
    var permissionRequestedOnce by remember { mutableStateOf(false) }
    var permissionPermanentlyDenied by remember { mutableStateOf(false) }
    var mediaItems by remember { mutableStateOf<List<DeviceMediaItem>>(emptyList()) }
    var deviceAlbums by remember { mutableStateOf<List<DeviceAlbum>>(emptyList()) }
    var isScanning by remember { mutableStateOf(false) }
    var scanNonce by remember { mutableIntStateOf(0) }

    var selectedTab by remember { mutableIntStateOf(0) }
    var activeDeviceBucketId by remember { mutableStateOf<String?>(null) }
    var selectedUris by remember { mutableStateOf<Set<String>>(emptySet()) }

    val vaultAlbums = uiState.index.albums
    var selectedTargetAlbumId by remember(targetAlbumId) {
        mutableStateOf(targetAlbumId)
    }
    LaunchedEffect(vaultAlbums, targetAlbumId) {
        val current = selectedTargetAlbumId
        if (current == null || vaultAlbums.none { it.id == current }) {
            selectedTargetAlbumId = when {
                targetAlbumId != null && vaultAlbums.any { it.id == targetAlbumId } -> targetAlbumId
                else -> vaultAlbums.firstOrNull()?.id
            }
        }
    }

    var showTargetAlbumDialog by remember { mutableStateOf(false) }
    var showNewAlbumDialog by remember { mutableStateOf(false) }
    var startImportAfterAlbumCreate by remember { mutableStateOf(false) }

    var storageErrorText by remember { mutableStateOf<String?>(null) }
    var batchPlanConfirm by remember { mutableStateOf<BatchPlanConfirm?>(null) }
    var batchSummary by remember { mutableStateOf<BatchSummaryState?>(null) }

    var isImporting by remember { mutableStateOf(false) }
    var activeBatchIndex by remember { mutableIntStateOf(0) }
    var activeBatchCount by remember { mutableIntStateOf(0) }
    val stopRequested = remember { AtomicBoolean(false) }
    var pendingStopLabel by remember { mutableStateOf(false) }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions(),
    ) { results ->
        viewModel.session.endExternalIntent()
        permissionRequestedOnce = true
        val updated = queryMediaAccessLevel(context)
        accessLevel = updated
        if (updated != MediaAccessLevel.NONE) {
            permissionPermanentlyDenied = false
            scanNonce++
        } else {
            val activity = context.findActivity()
            val requestedPerms = if (results.isNotEmpty()) {
                results.keys.toTypedArray()
            } else {
                requiredMediaPermissions()
            }
            val anyRationale = activity != null && requestedPerms.any { perm ->
                ActivityCompat.shouldShowRequestPermissionRationale(activity, perm)
            }
            permissionPermanentlyDenied = activity != null && !anyRationale
            viewModel.showMessage(mediaPermissionCopy().deniedFeedback)
        }
    }

    val appSettingsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult(),
    ) {
        viewModel.session.endExternalIntent()
        val updated = queryMediaAccessLevel(context)
        accessLevel = updated
        permissionPermanentlyDenied = false
        if (updated != MediaAccessLevel.NONE) {
            scanNonce++
        }
    }

    fun requestMediaPermissions() {
        val perms = requiredMediaPermissions()
        permissionRequestedOnce = true
        viewModel.session.beginExternalIntent()
        try {
            permissionLauncher.launch(perms)
        } catch (e: Exception) {
            viewModel.session.endExternalIntent()
            viewModel.showMessage(e.message ?: "Unable to request media permissions.")
        }
    }

    fun openAppSettings() {
        val intent = Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.fromParts("package", context.packageName, null),
        )
        viewModel.session.beginExternalIntent()
        try {
            appSettingsLauncher.launch(intent)
        } catch (e: Exception) {
            viewModel.session.endExternalIntent()
            viewModel.showMessage(e.message ?: "Unable to open app settings.")
        }
    }

    // Stop import gracefully after current item if the app is backgrounded,
    // and refresh permissions / media list when returning from settings.
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_STOP -> {
                    if (isImporting) {
                        stopRequested.set(true)
                        pendingStopLabel = true
                    }
                }
                Lifecycle.Event.ON_RESUME -> {
                    val updated = queryMediaAccessLevel(context)
                    val changed = updated != accessLevel
                    accessLevel = updated
                    if (updated != MediaAccessLevel.NONE) {
                        permissionPermanentlyDenied = false
                    }
                    if ((changed || updated == MediaAccessLevel.PARTIAL) && updated != MediaAccessLevel.NONE && !isImporting) {
                        scanNonce++
                    }
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    LaunchedEffect(accessLevel, scanNonce) {
        if (accessLevel == MediaAccessLevel.NONE) {
            mediaItems = emptyList()
            deviceAlbums = emptyList()
            return@LaunchedEffect
        }
        isScanning = true
        try {
            val scanned = withContext(Dispatchers.IO) {
                val items = viewModel.deviceMediaScanner.loadDeviceMedia()
                val albums = viewModel.deviceMediaScanner.groupIntoAlbums(items)
                items to albums
            }
            mediaItems = scanned.first
            deviceAlbums = scanned.second
            val availableUris = scanned.first.map { it.contentUri.toString() }.toSet()
            selectedUris = selectedUris.intersect(availableUris)
            if (activeDeviceBucketId != null && scanned.second.none { it.bucketId == activeDeviceBucketId }) {
                activeDeviceBucketId = null
            }
        } finally {
            isScanning = false
        }
    }

    BackHandler(enabled = activeDeviceBucketId != null && !isImporting) {
        activeDeviceBucketId = null
    }

    fun executeBatch(
        albumId: String,
        batchItems: List<DeviceMediaItem>,
        batchNumber: Int,
        totalBatches: Int,
        remainingAfterThis: List<DeviceMediaItem>,
    ) {
        stopRequested.set(false)
        pendingStopLabel = false
        isImporting = true
        activeBatchIndex = batchNumber
        activeBatchCount = totalBatches
        scope.launch {
            try {
                val result = viewModel.runImportBatch(
                    albumId = albumId,
                    items = batchItems,
                    shouldStop = { stopRequested.get() },
                )
                val importedCount = result.imported.size
                if (importedCount > 0) {
                    val importedUris = result.pendingDeletes.map { it.contentUri }.toSet()
                    selectedUris = selectedUris - importedUris
                    val remainingMedia = mediaItems.filterNot { it.contentUri.toString() in importedUris }
                    mediaItems = remainingMedia
                    deviceAlbums = withContext(Dispatchers.Default) {
                        viewModel.deviceMediaScanner.groupIntoAlbums(remainingMedia)
                    }
                }

                if (result.pendingDeletes.isNotEmpty() &&
                    viewModel.session.isUnlocked &&
                    lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
                ) {
                    onLaunchDeleteRequest(result.pendingDeletes)
                }

                val needsSummary = result.pausedEarly ||
                    result.failedNames.isNotEmpty() ||
                    remainingAfterThis.isNotEmpty()

                if (needsSummary) {
                    val unprocessedInBatch = if (result.pausedEarly) {
                        val processedCount = (result.imported.size + result.failedNames.size)
                            .coerceIn(0, batchItems.size)
                        batchItems.drop(processedCount)
                    } else {
                        emptyList()
                    }
                    batchSummary = BatchSummaryState(
                        batchNumber = batchNumber,
                        totalBatches = totalBatches,
                        importedCount = importedCount,
                        failedNames = result.failedNames,
                        pausedEarly = result.pausedEarly,
                        remainingItems = unprocessedInBatch + remainingAfterThis,
                    )
                } else {
                    viewModel.showMessage(
                        "Encrypted $importedCount ${if (importedCount == 1) "item" else "items"}.",
                    )
                    onBack()
                }
            } finally {
                isImporting = false
                pendingStopLabel = false
            }
        }
    }

    fun planAndStartImport(itemsToImport: List<DeviceMediaItem>) {
        if (itemsToImport.isEmpty()) return
        val albumId = selectedTargetAlbumId
        if (albumId == null) {
            startImportAfterAlbumCreate = true
            showNewAlbumDialog = true
            return
        }
        scope.launch {
            val freeBytes = withContext(Dispatchers.IO) { viewModel.freeSpaceBytes() }
            val sizes = itemsToImport.map { it.sizeBytes.coerceAtLeast(0L) }
            val totalBytes = sizes.sum()
            val batchIndices = try {
                ImportBatchPlanner.splitIntoBatches(
                    sizesBytes = sizes,
                    freeBytes = freeBytes,
                )
            } catch (e: IllegalArgumentException) {
                storageErrorText = buildStorageErrorMessage(
                    freeBytes = freeBytes,
                    totalBytes = totalBytes,
                    maxItemBytes = sizes.maxOrNull() ?: 0L,
                    rawMessage = e.message,
                )
                return@launch
            }

            val batches = batchIndices.map { group -> group.map { idx -> itemsToImport[idx] } }
            val tightSpace = (freeBytes - totalBytes) < TIGHT_SPACE_WARNING_BYTES
            if (batches.size > 1 || tightSpace) {
                batchPlanConfirm = BatchPlanConfirm(
                    batches = batches,
                    freeBytes = freeBytes,
                    totalBytes = totalBytes,
                    isTight = tightSpace,
                )
            } else {
                executeBatch(
                    albumId = albumId,
                    batchItems = batches.first(),
                    batchNumber = 1,
                    totalBatches = 1,
                    remainingAfterThis = emptyList(),
                )
            }
        }
    }

    val activeAlbum = remember(deviceAlbums, activeDeviceBucketId) {
        activeDeviceBucketId?.let { id -> deviceAlbums.firstOrNull { it.bucketId == id } }
    }
    val selectedItems = remember(mediaItems, selectedUris) {
        mediaItems.filter { it.contentUri.toString() in selectedUris }
    }
    val selectedTotalBytes = remember(selectedItems) {
        selectedItems.sumOf { it.sizeBytes.coerceAtLeast(0L) }
    }
    val targetAlbum = remember(vaultAlbums, selectedTargetAlbumId) {
        vaultAlbums.firstOrNull { it.id == selectedTargetAlbumId }
    }

    val showCloudTipBanner = uiState.header?.seenCloudTip == false
    val scopeItems = when {
        activeAlbum != null -> activeAlbum.items
        selectedTab == 1 -> mediaItems
        else -> emptyList()
    }
    val scopeUris = remember(scopeItems) { scopeItems.map { it.contentUri.toString() }.toSet() }
    val allScopeSelected = scopeUris.isNotEmpty() && scopeUris.all { it in selectedUris }
    val navBottomPadding = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val listBottomPadding = if (accessLevel != MediaAccessLevel.NONE) {
        navBottomPadding + 168.dp
    } else {
        navBottomPadding + 24.dp
    }

    AmbientGlassBackdrop {
        Box(modifier = Modifier.fillMaxSize()) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Crisp frosted top header
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(
                                    Color.Black.copy(alpha = 0.88f),
                                    Color.Black.copy(alpha = 0.56f),
                                    Color.Transparent,
                                ),
                            ),
                        )
                        .statusBarsPadding()
                        .padding(horizontal = VaultSpacing.Md, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        GlassIconButton(
                            onClick = {
                                if (activeDeviceBucketId != null) {
                                    activeDeviceBucketId = null
                                } else {
                                    onBack()
                                }
                            },
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = "Back",
                                modifier = Modifier.size(20.dp),
                            )
                        }

                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = activeAlbum?.name ?: "Hide from device",
                                style = MaterialTheme.typography.titleLarge,
                                color = VaultColors.TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = when {
                                    activeAlbum != null -> {
                                        val count = activeAlbum.items.size
                                        if (count == 1) "1 item on device" else "$count items on device"
                                    }
                                    accessLevel == MediaAccessLevel.NONE -> "Media access required"
                                    isScanning && mediaItems.isEmpty() -> "Scanning device library…"
                                    else -> {
                                        val count = mediaItems.size
                                        if (count == 1) "1 item available" else "$count items available"
                                    }
                                },
                                style = VaultTextStyles.TabularMeta,
                                color = VaultColors.TextTertiary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }

                        if (selectedItems.isNotEmpty()) {
                            GlassStatusPill(
                                label = "${selectedItems.size} SEL",
                                dotColor = VaultColors.Primary,
                                textColor = VaultColors.TextPrimary,
                            )
                        }

                        if (accessLevel != MediaAccessLevel.NONE && scopeItems.isNotEmpty()) {
                            GlassIconButton(
                                fillColor = if (allScopeSelected) VaultColors.Primary else VaultColors.GlassFillElevated,
                                contentColor = if (allScopeSelected) VaultColors.OnPrimary else VaultColors.TextPrimary,
                                onClick = {
                                    selectedUris = if (allScopeSelected) {
                                        selectedUris - scopeUris
                                    } else {
                                        selectedUris + scopeUris
                                    }
                                },
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.SelectAll,
                                    contentDescription = if (allScopeSelected) "Deselect all" else "Select all",
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }
                    }

                    AnimatedVisibility(visible = accessLevel != MediaAccessLevel.NONE && activeAlbum == null) {
                        GlassSegmentedControl(
                            options = listOf("Device Albums", "All Media"),
                            selectedIndex = selectedTab,
                            onSelected = { selectedTab = it },
                        )
                    }
                }

                AnimatedVisibility(visible = showCloudTipBanner) {
                    CloudBackupTipCard(
                        onDismiss = { viewModel.markCloudTipSeen() },
                        modifier = Modifier.padding(horizontal = VaultSpacing.Md, vertical = 6.dp),
                    )
                }

                if (accessLevel == MediaAccessLevel.NONE) {
                    PermissionRequiredContent(
                        permissionRequestedOnce = permissionRequestedOnce,
                        permissionPermanentlyDenied = permissionPermanentlyDenied,
                        onRequestPermission = ::requestMediaPermissions,
                        onOpenSettings = ::openAppSettings,
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .navigationBarsPadding(),
                    )
                } else {
                    AnimatedVisibility(visible = accessLevel == MediaAccessLevel.PARTIAL) {
                        PartialAccessBanner(
                            onAdjustAccess = ::requestMediaPermissions,
                            onOpenSettings = ::openAppSettings,
                            modifier = Modifier.padding(horizontal = VaultSpacing.Md, vertical = 6.dp),
                        )
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                    ) {
                        when {
                            isScanning && mediaItems.isEmpty() -> {
                                Column(
                                    modifier = Modifier
                                        .align(Alignment.Center)
                                        .padding(bottom = 120.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                ) {
                                    CircularProgressIndicator(
                                        color = VaultColors.Primary,
                                        strokeWidth = 2.dp,
                                        modifier = Modifier.size(28.dp),
                                    )
                                    Spacer(modifier = Modifier.height(14.dp))
                                    Text(
                                        text = "Scanning device media…",
                                        style = VaultTextStyles.TabularMeta,
                                        color = VaultColors.TextSecondary,
                                    )
                                }
                            }

                            mediaItems.isEmpty() -> {
                                val permissionCopy = mediaPermissionCopy()
                                Column(
                                    modifier = Modifier
                                        .align(Alignment.Center)
                                        .padding(horizontal = VaultSpacing.Lg)
                                        .padding(bottom = 120.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(64.dp)
                                            .liquidGlass(
                                                shape = CircleShape,
                                                fillColor = VaultColors.GlassFillElevated,
                                            ),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.PhotoLibrary,
                                            contentDescription = null,
                                            tint = VaultColors.TextSecondary,
                                            modifier = Modifier.size(28.dp),
                                        )
                                    }
                                    Spacer(modifier = Modifier.height(16.dp))
                                    Text(
                                        text = "No accessible media found",
                                        style = MaterialTheme.typography.titleMedium,
                                        color = VaultColors.TextPrimary,
                                        textAlign = TextAlign.Center,
                                    )
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Text(
                                        text = if (accessLevel == MediaAccessLevel.PARTIAL) {
                                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                                                "No items are currently shared with Album Vault. Select more items, allow full ${permissionCopy.settingsLabel} access in Settings, or refresh."
                                            } else {
                                                "Grant full ${permissionCopy.settingsLabel} access to browse every device album, or refresh to scan again."
                                            }
                                        } else {
                                            "Photos and videos saved on your device will appear here. If you just added media or changed permissions, tap Refresh."
                                        },
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = VaultColors.TextSecondary,
                                        textAlign = TextAlign.Center,
                                    )
                                    Spacer(modifier = Modifier.height(18.dp))
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        GlassSecondaryButton(
                                            text = "Refresh",
                                            onClick = {
                                                val updated = queryMediaAccessLevel(context)
                                                accessLevel = updated
                                                if (updated != MediaAccessLevel.NONE) {
                                                    permissionPermanentlyDenied = false
                                                    scanNonce++
                                                }
                                            },
                                            modifier = Modifier.height(40.dp),
                                            leadingIcon = {
                                                Icon(
                                                    imageVector = Icons.Rounded.Refresh,
                                                    contentDescription = null,
                                                    modifier = Modifier.size(16.dp),
                                                )
                                            },
                                        )
                                        if (accessLevel == MediaAccessLevel.PARTIAL) {
                                            VercelPrimaryButton(
                                                text = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                                                    "Select more"
                                                } else {
                                                    "Grant access"
                                                },
                                                onClick = ::requestMediaPermissions,
                                                modifier = Modifier.height(40.dp),
                                            )
                                        }
                                    }
                                }
                            }

                            else -> {
                                val viewKey = when {
                                    activeAlbum != null -> "bucket:${activeAlbum.bucketId}"
                                    selectedTab == 0 -> "albums"
                                    else -> "all"
                                }
                                AnimatedContent(
                                    targetState = viewKey,
                                    transitionSpec = {
                                        fadeIn(tween(180)) togetherWith fadeOut(tween(140))
                                    },
                                    label = "importerViewMode",
                                ) { state ->
                                    when {
                                        activeAlbum != null && state.startsWith("bucket:") -> {
                                            DeviceMediaGrid(
                                                items = activeAlbum.items,
                                                selectedUris = selectedUris,
                                                cache = deviceThumbCache,
                                                bottomPadding = listBottomPadding,
                                                onToggleItem = { item ->
                                                    val key = item.contentUri.toString()
                                                    selectedUris = if (key in selectedUris) {
                                                        selectedUris - key
                                                    } else {
                                                        selectedUris + key
                                                    }
                                                },
                                            )
                                        }

                                        state == "albums" -> {
                                            LazyVerticalGrid(
                                                columns = GridCells.Fixed(2),
                                                modifier = Modifier.fillMaxSize(),
                                                contentPadding = PaddingValues(
                                                    start = VaultSpacing.Md,
                                                    end = VaultSpacing.Md,
                                                    top = 10.dp,
                                                    bottom = listBottomPadding,
                                                ),
                                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                                verticalArrangement = Arrangement.spacedBy(12.dp),
                                            ) {
                                                items(deviceAlbums, key = { it.bucketId }) { album ->
                                                    val selectedCount = album.items.count {
                                                        it.contentUri.toString() in selectedUris
                                                    }
                                                    DeviceAlbumCard(
                                                        album = album,
                                                        selectedCount = selectedCount,
                                                        cache = deviceThumbCache,
                                                        onClick = { activeDeviceBucketId = album.bucketId },
                                                    )
                                                }
                                            }
                                        }

                                        else -> {
                                            DeviceMediaGrid(
                                                items = mediaItems,
                                                selectedUris = selectedUris,
                                                cache = deviceThumbCache,
                                                bottomPadding = listBottomPadding,
                                                onToggleItem = { item ->
                                                    val key = item.contentUri.toString()
                                                    selectedUris = if (key in selectedUris) {
                                                        selectedUris - key
                                                    } else {
                                                        selectedUris + key
                                                    }
                                                },
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Floating Liquid Glass bottom import dock
            if (accessLevel != MediaAccessLevel.NONE) {
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = VaultSpacing.Md, vertical = 12.dp)
                        .liquidGlass(
                            shape = RoundedCornerShape(28.dp),
                            fillColor = VaultColors.GlassFillDark,
                            sheenTopColor = Color.White.copy(alpha = 0.14f),
                            borderWidth = 1.dp,
                            borderBrush = glassBorderBrush(
                                bright = Color.White.copy(alpha = 0.28f),
                                mid = Color.White.copy(alpha = 0.12f),
                                dim = Color.White.copy(alpha = 0.06f),
                            ),
                        )
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    // Target vault album pill
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .liquidGlass(
                                shape = RoundedCornerShape(999.dp),
                                fillColor = VaultColors.GlassFillElevated,
                                sheenTopColor = Color.White.copy(alpha = 0.10f),
                                borderWidth = 0.8.dp,
                            )
                            .clickable { showTargetAlbumDialog = true }
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Folder,
                            contentDescription = null,
                            tint = VaultColors.Primary,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = "Save to",
                            style = VaultTextStyles.TabularMeta,
                            color = VaultColors.TextTertiary,
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = targetAlbum?.name ?: "Create album",
                            style = VaultTextStyles.TabularMeta.copy(fontWeight = FontWeight.SemiBold),
                            color = VaultColors.TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        Icon(
                            imageVector = Icons.Rounded.KeyboardArrowDown,
                            contentDescription = "Switch vault album",
                            tint = VaultColors.TextSecondary,
                            modifier = Modifier.size(18.dp),
                        )
                    }

                    // Selection summary + crisp Vercel primary Hide CTA
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(1.dp),
                        ) {
                            Text(
                                text = when (selectedItems.size) {
                                    0 -> "Nothing selected"
                                    1 -> "1 item selected"
                                    else -> "${selectedItems.size} items selected"
                                },
                                style = MaterialTheme.typography.titleSmall,
                                color = if (selectedItems.isEmpty()) VaultColors.TextSecondary else VaultColors.TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = if (selectedItems.isEmpty()) {
                                    "AES-256-GCM · Offline"
                                } else {
                                    "${formatVaultBytes(selectedTotalBytes)} total"
                                },
                                style = VaultTextStyles.MonoAudit,
                                color = VaultColors.TextTertiary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }

                        Spacer(modifier = Modifier.width(12.dp))

                        VercelPrimaryButton(
                            text = if (selectedItems.isEmpty()) "Hide" else "Hide ${selectedItems.size}",
                            enabled = selectedItems.isNotEmpty() && !isImporting,
                            onClick = { planAndStartImport(selectedItems) },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Rounded.Lock,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                            },
                        )
                    }
                }
            }
        }
    }

    if (showTargetAlbumDialog) {
        TargetVaultAlbumDialog(
            albums = vaultAlbums,
            selectedAlbumId = selectedTargetAlbumId,
            onSelect = { id ->
                selectedTargetAlbumId = id
                showTargetAlbumDialog = false
            },
            onCreateInline = { name ->
                showTargetAlbumDialog = false
                viewModel.createAlbum(name) { created ->
                    selectedTargetAlbumId = created.id
                }
            },
            onDismiss = { showTargetAlbumDialog = false },
        )
    }

    if (showNewAlbumDialog) {
        AlbumNameDialog(
            title = "New vault album",
            confirmLabel = "Create",
            onConfirm = { name ->
                showNewAlbumDialog = false
                val autoStart = startImportAfterAlbumCreate
                startImportAfterAlbumCreate = false
                viewModel.createAlbum(name) { created ->
                    selectedTargetAlbumId = created.id
                    if (autoStart && selectedItems.isNotEmpty()) {
                        planAndStartImport(selectedItems)
                    }
                }
            },
            onDismiss = {
                showNewAlbumDialog = false
                startImportAfterAlbumCreate = false
            },
        )
    }

    storageErrorText?.let { msg ->
        GlassDialogShell(onDismissRequest = { storageErrorText = null }) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.WarningAmber,
                    contentDescription = null,
                    tint = VaultColors.Warning,
                    modifier = Modifier.size(22.dp),
                )
                Text(
                    text = "Not enough free space",
                    style = MaterialTheme.typography.titleMedium,
                    color = VaultColors.TextPrimary,
                )
            }
            Text(
                text = msg,
                style = MaterialTheme.typography.bodyMedium,
                color = VaultColors.TextSecondary,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
            ) {
                VercelPrimaryButton(
                    text = "OK",
                    onClick = { storageErrorText = null },
                )
            }
        }
    }

    batchPlanConfirm?.let { plan ->
        val totalBatches = plan.batches.size
        val firstBatch = plan.batches.first()
        val remaining = plan.batches.drop(1).flatten()
        GlassDialogShell(onDismissRequest = { batchPlanConfirm = null }) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.WarningAmber,
                    contentDescription = null,
                    tint = VaultColors.Warning,
                    modifier = Modifier.size(22.dp),
                )
                Text(
                    text = if (totalBatches > 1) {
                        "Split into $totalBatches safe batches?"
                    } else {
                        "Storage space is tight"
                    },
                    style = MaterialTheme.typography.titleMedium,
                    color = VaultColors.TextPrimary,
                )
            }
            GlassStatusPill(
                label = "FREE ${formatVaultBytes(plan.freeBytes)} · SEL ${formatVaultBytes(plan.totalBytes)}",
                dotColor = VaultColors.Warning,
            )
            Text(
                text = if (totalBatches > 1) {
                    "To keep at least 200 MB of free headroom while encrypting and verifying copies, Album Vault will run $totalBatches batches. After each batch completes, you can confirm removing its originals to free space before starting the next batch."
                } else {
                    "Importing these items will leave less than 400 MB of free space on your device. Album Vault verifies every encrypted copy before asking to delete originals."
                },
                style = MaterialTheme.typography.bodyMedium,
                color = VaultColors.TextSecondary,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End),
            ) {
                GlassSecondaryButton(
                    text = "Cancel",
                    onClick = { batchPlanConfirm = null },
                )
                VercelPrimaryButton(
                    text = if (totalBatches > 1) "Start batch 1" else "Continue",
                    onClick = {
                        batchPlanConfirm = null
                        val albumId = selectedTargetAlbumId ?: return@VercelPrimaryButton
                        executeBatch(
                            albumId = albumId,
                            batchItems = firstBatch,
                            batchNumber = 1,
                            totalBatches = totalBatches,
                            remainingAfterThis = remaining,
                        )
                    },
                )
            }
        }
    }

    if (isImporting) {
        val progress = uiState.importProgress
        ImportProgressDialog(
            progress = progress,
            batchNumber = activeBatchIndex,
            totalBatches = activeBatchCount,
            stopping = pendingStopLabel,
            onStopAfterCurrent = {
                stopRequested.set(true)
                pendingStopLabel = true
            },
        )
    }

    batchSummary?.let { summary ->
        GlassDialogShell(onDismissRequest = { batchSummary = null }) {
            GlassStatusPill(
                label = when {
                    summary.pausedEarly -> "PAUSED SAFELY"
                    summary.remainingItems.isNotEmpty() -> "BATCH ${summary.batchNumber} / ${summary.totalBatches}"
                    else -> "FINISHED WITH ERRORS"
                },
                dotColor = when {
                    summary.failedNames.isNotEmpty() && summary.importedCount == 0 -> VaultColors.Error
                    summary.pausedEarly || summary.remainingItems.isNotEmpty() -> VaultColors.Warning
                    else -> VaultColors.Verified
                },
            )
            Text(
                text = when {
                    summary.pausedEarly -> "Import paused safely"
                    summary.remainingItems.isNotEmpty() ->
                        "Batch ${summary.batchNumber} of ${summary.totalBatches} complete"
                    else -> "Import finished with errors"
                },
                style = MaterialTheme.typography.titleMedium,
                color = VaultColors.TextPrimary,
            )
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = "${summary.importedCount} ${if (summary.importedCount == 1) "item" else "items"} encrypted and verified.",
                    style = VaultTextStyles.TabularMeta,
                    color = VaultColors.Verified,
                )
                if (summary.pausedEarly) {
                    Text(
                        text = "Stopped after the current item finished. ${summary.remainingItems.size} remaining ${if (summary.remainingItems.size == 1) "item was" else "items were"} not imported yet.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = VaultColors.TextSecondary,
                    )
                } else if (summary.remainingItems.isNotEmpty()) {
                    Text(
                        text = "After confirming removal of the encrypted originals to free space, continue to import the remaining ${summary.remainingItems.size} ${if (summary.remainingItems.size == 1) "item" else "items"}.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = VaultColors.TextSecondary,
                    )
                }
                if (summary.failedNames.isNotEmpty()) {
                    Text(
                        text = "Failed (${summary.failedNames.size}): " +
                            summary.failedNames.take(5).joinToString(", ") +
                            if (summary.failedNames.size > 5) "…" else "",
                        style = VaultTextStyles.MonoAudit,
                        color = VaultColors.Error,
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End),
            ) {
                GlassSecondaryButton(
                    text = if (summary.remainingItems.isNotEmpty()) "Later" else "Close",
                    onClick = {
                        batchSummary = null
                        onBack()
                    },
                )
                if (summary.remainingItems.isNotEmpty()) {
                    VercelPrimaryButton(
                        text = if (summary.pausedEarly) "Resume" else "Next batch",
                        onClick = {
                            val remaining = summary.remainingItems
                            batchSummary = null
                            planAndStartImport(remaining)
                        },
                    )
                } else {
                    VercelPrimaryButton(
                        text = "Done",
                        onClick = {
                            batchSummary = null
                            onBack()
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun GlassDialogShell(
    onDismissRequest: () -> Unit,
    properties: DialogProperties = DialogProperties(),
    content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit,
) {
    Dialog(
        onDismissRequest = onDismissRequest,
        properties = properties,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 380.dp)
                .liquidGlass(
                    shape = RoundedCornerShape(26.dp),
                    fillColor = VaultColors.GlassFillDark,
                    sheenTopColor = Color.White.copy(alpha = 0.14f),
                    borderWidth = 1.dp,
                    borderBrush = glassBorderBrush(
                        bright = Color.White.copy(alpha = 0.30f),
                        mid = Color.White.copy(alpha = 0.12f),
                        dim = Color.White.copy(alpha = 0.05f),
                    ),
                )
                .padding(22.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            content = content,
        )
    }
}

@Composable
private fun CloudBackupTipCard(
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    GlassCard(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        elevated = true,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.CloudOff,
                        contentDescription = null,
                        tint = VaultColors.TextPrimary,
                        modifier = Modifier.size(17.dp),
                    )
                    Text(
                        text = "About cloud backups",
                        style = MaterialTheme.typography.titleSmall,
                        color = VaultColors.TextPrimary,
                    )
                }
                GlassStatusPill(
                    label = "HEADS UP",
                    dotColor = VaultColors.InfoTint,
                )
            }
            Text(
                text = "Hiding media encrypts it in Album Vault and removes the device copy. Apps like Google Photos keep copies already uploaded to the cloud until you remove them there.",
                style = MaterialTheme.typography.bodySmall,
                color = VaultColors.TextSecondary,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
            ) {
                GlassSecondaryButton(
                    text = "Got it",
                    onClick = onDismiss,
                    modifier = Modifier.height(36.dp),
                )
            }
        }
    }
}

@Composable
private fun PartialAccessBanner(
    onAdjustAccess: () -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val (pillLabel, title, message, primaryLabel) = when {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE -> listOf(
            "LIMITED",
            "Limited photo & video access",
            "Android is only sharing the items you selected. Allow all photos and videos to browse every device album.",
            "Select more",
        )
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU -> listOf(
            "PARTIAL",
            "Partial media access",
            "Only photos or videos access was granted. Allow both photos and videos to browse your entire library.",
            "Allow both",
        )
        else -> listOf(
            "READ ONLY",
            "Write access required",
            "Only storage read access was granted. Allow storage write permission so originals can be removed after encrypting.",
            "Grant access",
        )
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .liquidGlass(
                shape = RoundedCornerShape(20.dp),
                fillColor = VaultColors.WarningContainer,
                sheenTopColor = Color.White.copy(alpha = 0.08f),
                borderWidth = 0.9.dp,
                borderBrush = glassBorderBrush(
                    bright = VaultColors.Warning.copy(alpha = 0.50f),
                    mid = VaultColors.Warning.copy(alpha = 0.25f),
                    dim = VaultColors.Warning.copy(alpha = 0.12f),
                ),
            )
            .padding(14.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Info,
                        contentDescription = null,
                        tint = VaultColors.Warning,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleSmall,
                        color = VaultColors.TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                GlassStatusPill(
                    label = pillLabel,
                    dotColor = VaultColors.Warning,
                )
            }
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = VaultColors.TextPrimary.copy(alpha = 0.86f),
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
            ) {
                GlassSecondaryButton(
                    text = "Settings",
                    onClick = onOpenSettings,
                    modifier = Modifier.height(38.dp),
                )
                VercelPrimaryButton(
                    text = primaryLabel,
                    onClick = onAdjustAccess,
                    modifier = Modifier.height(38.dp),
                )
            }
        }
    }
}

@Composable
private fun PermissionRequiredContent(
    permissionRequestedOnce: Boolean,
    permissionPermanentlyDenied: Boolean,
    onRequestPermission: () -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val copy = mediaPermissionCopy()

    Box(
        modifier = modifier
            .verticalScroll(rememberScrollState())
            .padding(VaultSpacing.Lg),
        contentAlignment = Alignment.Center,
    ) {
        GlassCard(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 360.dp),
            shape = RoundedCornerShape(28.dp),
            elevated = true,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(28.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    modifier = Modifier
                        .size(64.dp)
                        .liquidGlass(
                            shape = CircleShape,
                            fillColor = if (permissionPermanentlyDenied) {
                                VaultColors.WarningContainer
                            } else {
                                VaultColors.GlassFillActive
                            },
                            borderBrush = if (permissionPermanentlyDenied) {
                                glassBorderBrush(
                                    bright = VaultColors.Warning.copy(alpha = 0.50f),
                                    mid = VaultColors.Warning.copy(alpha = 0.25f),
                                    dim = VaultColors.Warning.copy(alpha = 0.12f),
                                )
                            } else {
                                glassBorderBrush()
                            },
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = if (permissionPermanentlyDenied) {
                            Icons.Rounded.WarningAmber
                        } else {
                            Icons.Rounded.PhotoLibrary
                        },
                        contentDescription = null,
                        tint = if (permissionPermanentlyDenied) {
                            VaultColors.Warning
                        } else {
                            VaultColors.Primary
                        },
                        modifier = Modifier.size(30.dp),
                    )
                }
                Spacer(modifier = Modifier.height(16.dp))
                GlassStatusPill(
                    label = if (permissionPermanentlyDenied) "BLOCKED BY ANDROID" else "100% OFFLINE",
                    dotColor = if (permissionPermanentlyDenied) VaultColors.Warning else VaultColors.Verified,
                )
                Spacer(modifier = Modifier.height(14.dp))
                Text(
                    text = if (permissionPermanentlyDenied) {
                        "Enable access in Settings"
                    } else {
                        "Allow access to your media"
                    },
                    style = MaterialTheme.typography.headlineSmall,
                    color = VaultColors.TextPrimary,
                    textAlign = TextAlign.Center,
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = if (permissionPermanentlyDenied) {
                        "Android stopped showing the permission dialog for ${copy.settingsLabel}. Follow these 3 steps to grant access:"
                    } else {
                        copy.subtitle
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = VaultColors.TextSecondary,
                    textAlign = TextAlign.Center,
                )
                if (permissionPermanentlyDenied) {
                    Spacer(modifier = Modifier.height(16.dp))
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .liquidGlass(
                                shape = RoundedCornerShape(18.dp),
                                fillColor = VaultColors.WarningContainer,
                                sheenTopColor = Color.White.copy(alpha = 0.06f),
                                borderWidth = 0.8.dp,
                                borderBrush = glassBorderBrush(
                                    bright = VaultColors.Warning.copy(alpha = 0.45f),
                                    mid = VaultColors.Warning.copy(alpha = 0.22f),
                                    dim = VaultColors.Warning.copy(alpha = 0.10f),
                                ),
                            )
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        PermissionStepRow(
                            step = "1",
                            text = "Tap Open app settings below",
                        )
                        PermissionStepRow(
                            step = "2",
                            text = copy.step2,
                        )
                        PermissionStepRow(
                            step = "3",
                            text = copy.step3,
                        )
                    }
                    Spacer(modifier = Modifier.height(22.dp))
                    VercelPrimaryButton(
                        text = "Open app settings",
                        onClick = onOpenSettings,
                        modifier = Modifier.fillMaxWidth(),
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Rounded.Settings,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                        },
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    GlassSecondaryButton(
                        text = "Try dialog again",
                        onClick = onRequestPermission,
                        modifier = Modifier.fillMaxWidth(),
                    )
                } else {
                    if (permissionRequestedOnce) {
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = "Access wasn't granted yet. Try again below, or open Settings to allow ${copy.settingsLabel} manually.",
                            style = MaterialTheme.typography.bodySmall,
                            color = VaultColors.Warning.copy(alpha = 0.92f),
                            textAlign = TextAlign.Center,
                        )
                    }
                    Spacer(modifier = Modifier.height(24.dp))
                    VercelPrimaryButton(
                        text = "Grant media access",
                        onClick = onRequestPermission,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    GlassSecondaryButton(
                        text = "Open app settings",
                        onClick = onOpenSettings,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }
}

@Composable
private fun PermissionStepRow(
    step: String,
    text: String,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            modifier = Modifier
                .size(22.dp)
                .liquidGlass(
                    shape = CircleShape,
                    fillColor = VaultColors.Warning.copy(alpha = 0.18f),
                    sheenTopColor = Color.White.copy(alpha = 0.08f),
                    borderWidth = 0.8.dp,
                    borderBrush = glassBorderBrush(
                        bright = VaultColors.Warning.copy(alpha = 0.55f),
                        mid = VaultColors.Warning.copy(alpha = 0.30f),
                        dim = VaultColors.Warning.copy(alpha = 0.15f),
                    ),
                ),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = step,
                style = VaultTextStyles.TabularMeta.copy(fontWeight = FontWeight.SemiBold),
                color = VaultColors.Warning,
            )
        }
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = VaultColors.TextPrimary.copy(alpha = 0.92f),
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun DeviceAlbumCard(
    album: DeviceAlbum,
    selectedCount: Int,
    cache: LruCache<String, Bitmap>,
    onClick: () -> Unit,
) {
    val coverItem = album.items.firstOrNull()
    val context = LocalContext.current
    val displayBmp by produceState<Bitmap?>(
        initialValue = cache.get(album.coverUri.toString()),
        key1 = album.coverUri.toString(),
    ) {
        value = if (coverItem != null) {
            loadDeviceThumbnail(context = context, item = coverItem, cache = cache)
        } else {
            null
        }
    }

    val shape = RoundedCornerShape(20.dp)
    GlassCard(
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (selectedCount > 0) {
                    Modifier.border(1.4.dp, VaultColors.Primary, shape)
                } else {
                    Modifier
                },
            ),
        shape = shape,
        elevated = selectedCount > 0,
        onClick = onClick,
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1.08f)
                    .padding(6.dp)
                    .clip(RoundedCornerShape(15.dp))
                    .background(VaultColors.SurfaceContainerHigh),
            ) {
                val bmp = displayBmp
                if (bmp != null && !bmp.isRecycled) {
                    Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = album.name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    Icon(
                        imageVector = Icons.Rounded.PhotoLibrary,
                        contentDescription = null,
                        tint = VaultColors.TextTertiary,
                        modifier = Modifier
                            .size(28.dp)
                            .align(Alignment.Center),
                    )
                }

                if (selectedCount > 0) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(8.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(VaultColors.Primary)
                            .padding(horizontal = 9.dp, vertical = 4.dp),
                    ) {
                        Text(
                            text = "$selectedCount",
                            style = VaultTextStyles.MonoAudit.copy(fontWeight = FontWeight.Bold),
                            color = VaultColors.OnPrimary,
                        )
                    }
                }
            }
            Column(
                modifier = Modifier.padding(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 12.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = album.name,
                    style = MaterialTheme.typography.titleSmall,
                    color = VaultColors.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = if (album.items.size == 1) "1 item" else "${album.items.size} items",
                    style = VaultTextStyles.TabularMeta,
                    color = VaultColors.TextTertiary,
                )
            }
        }
    }
}

@Composable
private fun DeviceMediaGrid(
    items: List<DeviceMediaItem>,
    selectedUris: Set<String>,
    cache: LruCache<String, Bitmap>,
    bottomPadding: Dp,
    onToggleItem: (DeviceMediaItem) -> Unit,
) {
    val context = LocalContext.current
    LazyVerticalGrid(
        columns = GridCells.Fixed(3),
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = 10.dp,
            end = 10.dp,
            top = 8.dp,
            bottom = bottomPadding,
        ),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        items(items, key = { it.contentUri.toString() }) { item ->
            val selected = item.contentUri.toString() in selectedUris
            val thumb by produceState<Bitmap?>(
                initialValue = cache.get(item.contentUri.toString()),
                key1 = item.contentUri.toString(),
            ) {
                value = loadDeviceThumbnail(context = context, item = item, cache = cache)
            }
            val scale by animateFloatAsState(
                targetValue = if (selected) 0.94f else 1f,
                animationSpec = spring(dampingRatio = 0.7f, stiffness = Spring.StiffnessMedium),
                label = "thumbSelectScale",
            )
            val shape = RoundedCornerShape(12.dp)

            Box(
                modifier = Modifier
                    .aspectRatio(1f)
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                    }
                    .clip(shape)
                    .background(VaultColors.SurfaceContainerHigh)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = { onToggleItem(item) },
                    )
                    .then(
                        if (selected) {
                            Modifier.border(2.dp, VaultColors.Primary, shape)
                        } else {
                            Modifier.border(0.6.dp, Color.White.copy(alpha = 0.08f), shape)
                        },
                    ),
            ) {
                val bmp = thumb
                if (bmp != null && !bmp.isRecycled) {
                    Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = item.displayName,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    Icon(
                        imageVector = if (item.type == MediaType.VIDEO) Icons.Rounded.PlayArrow else Icons.Rounded.Image,
                        contentDescription = null,
                        tint = VaultColors.TextTertiary,
                        modifier = Modifier
                            .size(26.dp)
                            .align(Alignment.Center),
                    )
                }

                if (selected) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color.White.copy(alpha = 0.14f)),
                    )
                }

                if (selected) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(6.dp)
                            .size(22.dp)
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.35f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.CheckCircle,
                            contentDescription = "Selected",
                            tint = VaultColors.Primary,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                } else {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(7.dp)
                            .size(20.dp)
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.28f))
                            .border(1.3.dp, Color.White.copy(alpha = 0.78f), CircleShape),
                    )
                }

                if (item.type == MediaType.VIDEO) {
                    Row(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(6.dp)
                            .liquidGlass(
                                shape = RoundedCornerShape(999.dp),
                                fillColor = Color.Black.copy(alpha = 0.64f),
                                sheenTopColor = Color.White.copy(alpha = 0.12f),
                                borderWidth = 0.6.dp,
                            )
                            .padding(horizontal = 6.dp, vertical = 2.5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PlayArrow,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(11.dp),
                        )
                        Spacer(modifier = Modifier.width(2.dp))
                        Text(
                            text = formatDurationBadge(item.durationMs),
                            style = VaultTextStyles.MonoAudit.copy(color = Color.White),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TargetVaultAlbumDialog(
    albums: List<VaultAlbum>,
    selectedAlbumId: String?,
    onSelect: (String) -> Unit,
    onCreateInline: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var creatingInline by remember { mutableStateOf(albums.isEmpty()) }
    var newAlbumName by remember { mutableStateOf("") }

    fun submitNewAlbum() {
        val trimmed = newAlbumName.trim()
        if (trimmed.isNotEmpty()) {
            onCreateInline(trimmed)
        }
    }

    GlassDialogShell(onDismissRequest = onDismiss) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = "Save to vault album",
                style = MaterialTheme.typography.titleMedium,
                color = VaultColors.TextPrimary,
            )
            GlassIconButton(
                onClick = onDismiss,
                size = 32.dp,
                fillColor = VaultColors.GlassFill,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = "Close",
                    modifier = Modifier.size(16.dp),
                )
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (albums.isEmpty()) {
                Text(
                    text = "Create your first vault album to store these encrypted items.",
                    style = MaterialTheme.typography.bodySmall,
                    color = VaultColors.TextSecondary,
                )
            } else {
                albums.forEach { album ->
                    val isSelected = selectedAlbumId == album.id
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .liquidGlass(
                                shape = RoundedCornerShape(14.dp),
                                fillColor = if (isSelected) VaultColors.GlassFillActive else VaultColors.GlassFill,
                                borderWidth = if (isSelected) 1.dp else 0.7.dp,
                                borderBrush = if (isSelected) {
                                    glassBorderBrush(
                                        bright = Color.White.copy(alpha = 0.55f),
                                        mid = Color.White.copy(alpha = 0.28f),
                                        dim = Color.White.copy(alpha = 0.14f),
                                    )
                                } else {
                                    glassBorderBrush()
                                },
                            )
                            .clickable { onSelect(album.id) }
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Folder,
                            contentDescription = null,
                            tint = if (isSelected) VaultColors.Primary else VaultColors.TextSecondary,
                            modifier = Modifier.size(19.dp),
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = album.name,
                            style = MaterialTheme.typography.bodyMedium.copy(
                                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                            ),
                            color = VaultColors.TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        if (isSelected) {
                            Icon(
                                imageVector = Icons.Rounded.Check,
                                contentDescription = "Selected",
                                tint = VaultColors.Primary,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }
            }

            if (creatingInline) {
                if (albums.isNotEmpty()) {
                    HorizontalDivider(
                        modifier = Modifier.padding(vertical = 6.dp),
                        color = Color.White.copy(alpha = 0.08f),
                    )
                }
                OutlinedTextField(
                    value = newAlbumName,
                    onValueChange = { if (it.length <= 60) newAlbumName = it },
                    singleLine = true,
                    placeholder = { Text("Album name", color = VaultColors.TextTertiary) },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { submitNewAlbum() }),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = VaultColors.Primary,
                        unfocusedBorderColor = Color.White.copy(alpha = 0.18f),
                        focusedTextColor = VaultColors.TextPrimary,
                        unfocusedTextColor = VaultColors.TextPrimary,
                        cursorColor = VaultColors.Primary,
                        focusedContainerColor = VaultColors.GlassFill,
                        unfocusedContainerColor = VaultColors.GlassFill,
                    ),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                ) {
                    if (albums.isNotEmpty()) {
                        GlassSecondaryButton(
                            text = "Cancel",
                            onClick = {
                                creatingInline = false
                                newAlbumName = ""
                            },
                            modifier = Modifier.height(40.dp),
                        )
                    }
                    VercelPrimaryButton(
                        text = "Create",
                        enabled = newAlbumName.trim().isNotEmpty(),
                        onClick = { submitNewAlbum() },
                        modifier = Modifier.height(40.dp),
                    )
                }
            } else {
                Spacer(modifier = Modifier.height(4.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .liquidGlass(
                            shape = RoundedCornerShape(14.dp),
                            fillColor = VaultColors.GlassFillElevated,
                            borderWidth = 0.8.dp,
                        )
                        .clickable { creatingInline = true }
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.CreateNewFolder,
                        contentDescription = null,
                        tint = VaultColors.Primary,
                        modifier = Modifier.size(19.dp),
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = "New album",
                        style = MaterialTheme.typography.titleSmall,
                        color = VaultColors.Primary,
                    )
                }
            }
        }
    }
}

@Composable
private fun ImportProgressDialog(
    progress: MediaImporter.ImportProgress?,
    batchNumber: Int,
    totalBatches: Int,
    stopping: Boolean,
    onStopAfterCurrent: () -> Unit,
) {
    val current = progress?.current ?: 0
    val total = (progress?.total ?: 1).coerceAtLeast(1)
    val fraction = (current.toFloat() / total.toFloat()).coerceIn(0f, 1f)
    val title = if (totalBatches > 1) {
        "Encrypting batch $batchNumber of $totalBatches"
    } else {
        "Encrypting media"
    }

    GlassDialogShell(
        onDismissRequest = {},
        properties = DialogProperties(
            dismissOnBackPress = false,
            dismissOnClickOutside = false,
        ),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            GlassStatusPill(
                label = if (stopping) "STOPPING" else "AES-256-GCM",
                dotColor = if (stopping) VaultColors.Warning else VaultColors.Verified,
            )
            Text(
                text = "${(fraction * 100f).toInt()}%",
                style = VaultTextStyles.MonoAudit,
                color = VaultColors.TextSecondary,
            )
        }

        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = VaultColors.TextPrimary,
            )
            Text(
                text = "$current / $total",
                style = VaultTextStyles.TabularMeta,
                color = VaultColors.TextSecondary,
            )
        }

        LinearProgressIndicator(
            progress = { fraction },
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(RoundedCornerShape(999.dp)),
            color = VaultColors.Primary,
            trackColor = Color.White.copy(alpha = 0.14f),
        )

        val fileName = progress?.currentName.orEmpty()
        if (fileName.isNotEmpty()) {
            Text(
                text = fileName,
                style = VaultTextStyles.MonoAudit,
                color = VaultColors.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        Text(
            text = if (stopping) {
                "Finishing the current item, then stopping safely…"
            } else {
                "Each file is encrypted and verified before you are asked to remove its Gallery original."
            },
            style = MaterialTheme.typography.bodySmall,
            color = VaultColors.TextTertiary,
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
        ) {
            GlassSecondaryButton(
                text = if (stopping) "Stopping…" else "Stop after current",
                enabled = !stopping,
                onClick = onStopAfterCurrent,
                modifier = Modifier.height(42.dp),
            )
        }
    }
}

private data class MediaPermissionCopy(
    val settingsLabel: String,
    val subtitle: String,
    val step2: String,
    val step3: String,
    val deniedFeedback: String,
)

private fun mediaPermissionCopy(): MediaPermissionCopy = when {
    Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE -> MediaPermissionCopy(
        settingsLabel = "Photos and videos",
        subtitle = "Album Vault only requests Photos and videos access so you can choose device albums or items to encrypt locally.",
        step2 = "Tap Permissions → Photos and videos",
        step3 = "Choose Allow all",
        deniedFeedback = "Permission not granted — open Settings → Permissions → Photos and videos → Allow all.",
    )
    Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU -> MediaPermissionCopy(
        settingsLabel = "Photos and videos",
        subtitle = "Album Vault only requests Photos and videos access so you can choose device albums or items to encrypt locally.",
        step2 = "Tap Permissions → Photos and videos",
        step3 = "Choose Allow",
        deniedFeedback = "Permission not granted — open Settings → Permissions → Photos and videos → Allow.",
    )
    Build.VERSION.SDK_INT <= Build.VERSION_CODES.P -> MediaPermissionCopy(
        settingsLabel = "Storage read & write",
        subtitle = "Album Vault requests Storage read & write access so you can choose device albums or items to encrypt locally.",
        step2 = "Tap Permissions → Storage",
        step3 = "Allow Storage read & write",
        deniedFeedback = "Permission not granted — open Settings → Permissions → Storage → Allow.",
    )
    else -> MediaPermissionCopy(
        settingsLabel = "Files and media / Storage",
        subtitle = "Album Vault only requests Files and media / Storage access so you can choose device albums or items to encrypt locally.",
        step2 = "Tap Permissions → Files and media / Storage",
        step3 = "Choose Allow",
        deniedFeedback = "Permission not granted — open Settings → Permissions → Files and media / Storage → Allow.",
    )
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

private fun requiredMediaPermissions(): Array<String> = when {
    Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE -> arrayOf(
        Manifest.permission.READ_MEDIA_IMAGES,
        Manifest.permission.READ_MEDIA_VIDEO,
        Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED,
    )
    Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU -> arrayOf(
        Manifest.permission.READ_MEDIA_IMAGES,
        Manifest.permission.READ_MEDIA_VIDEO,
    )
    Build.VERSION.SDK_INT <= Build.VERSION_CODES.P -> arrayOf(
        Manifest.permission.READ_EXTERNAL_STORAGE,
        Manifest.permission.WRITE_EXTERNAL_STORAGE,
    )
    else -> arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
}

private fun queryMediaAccessLevel(context: Context): MediaAccessLevel {
    fun granted(permission: String): Boolean =
        ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

    return when {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE -> {
            val fullImages = granted(Manifest.permission.READ_MEDIA_IMAGES)
            val fullVideo = granted(Manifest.permission.READ_MEDIA_VIDEO)
            val partial = granted(Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED)
            when {
                fullImages && fullVideo -> MediaAccessLevel.FULL
                fullImages || fullVideo || partial -> MediaAccessLevel.PARTIAL
                else -> MediaAccessLevel.NONE
            }
        }
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU -> {
            val images = granted(Manifest.permission.READ_MEDIA_IMAGES)
            val video = granted(Manifest.permission.READ_MEDIA_VIDEO)
            when {
                images && video -> MediaAccessLevel.FULL
                images || video -> MediaAccessLevel.PARTIAL
                else -> MediaAccessLevel.NONE
            }
        }
        Build.VERSION.SDK_INT <= Build.VERSION_CODES.P -> {
            val read = granted(Manifest.permission.READ_EXTERNAL_STORAGE)
            val write = granted(Manifest.permission.WRITE_EXTERNAL_STORAGE)
            when {
                read && write -> MediaAccessLevel.FULL
                read -> MediaAccessLevel.PARTIAL
                else -> MediaAccessLevel.NONE
            }
        }
        else -> {
            if (granted(Manifest.permission.READ_EXTERNAL_STORAGE)) {
                MediaAccessLevel.FULL
            } else {
                MediaAccessLevel.NONE
            }
        }
    }
}

private suspend fun loadDeviceThumbnail(
    context: Context,
    item: DeviceMediaItem,
    cache: LruCache<String, Bitmap>,
): Bitmap? {
    val key = item.contentUri.toString()
    cache.get(key)?.takeIf { !it.isRecycled }?.let { return it }

    return withContext(Dispatchers.IO) {
        val loaded = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            runCatching {
                context.contentResolver.loadThumbnail(item.contentUri, Size(320, 320), null)
            }.getOrNull()
        } else {
            null
        } ?: decodeFallbackDeviceThumbnail(context, item, 320)

        if (loaded != null && !loaded.isRecycled) {
            cache.put(key, loaded)
        }
        loaded
    }
}

private fun decodeFallbackDeviceThumbnail(
    context: Context,
    item: DeviceMediaItem,
    maxEdgePx: Int,
): Bitmap? = try {
    if (item.type == MediaType.VIDEO) {
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(context, item.contentUri)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                retriever.getScaledFrameAtTime(
                    -1L,
                    MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
                    maxEdgePx,
                    maxEdgePx,
                )
            } else {
                retriever.getFrameAtTime(-1L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
            }
        } finally {
            runCatching { retriever.release() }
        }
    } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        val source = ImageDecoder.createSource(context.contentResolver, item.contentUri)
        ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
            val srcW = info.size.width.coerceAtLeast(1)
            val srcH = info.size.height.coerceAtLeast(1)
            val scale = minOf(maxEdgePx.toFloat() / srcW, maxEdgePx.toFloat() / srcH, 1f)
            decoder.setTargetSize(
                (srcW * scale).toInt().coerceAtLeast(1),
                (srcH * scale).toInt().coerceAtLeast(1),
            )
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        }
    } else {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(item.contentUri)?.use { input ->
            BitmapFactory.decodeStream(input, null, bounds)
        }
        val srcW = bounds.outWidth
        val srcH = bounds.outHeight
        if (srcW <= 0 || srcH <= 0) {
            null
        } else {
            var inSampleSize = 1
            while ((srcH / 2) / inSampleSize >= maxEdgePx && (srcW / 2) / inSampleSize >= maxEdgePx) {
                inSampleSize *= 2
            }
            val opts = BitmapFactory.Options().apply {
                this.inSampleSize = inSampleSize
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            context.contentResolver.openInputStream(item.contentUri)?.use { input ->
                BitmapFactory.decodeStream(input, null, opts)
            }
        }
    }
} catch (_: IOException) {
    null
} catch (_: SecurityException) {
    null
} catch (_: RuntimeException) {
    null
}

private fun buildStorageErrorMessage(
    freeBytes: Long,
    totalBytes: Long,
    maxItemBytes: Long,
    rawMessage: String?,
): String {
    val usable = (freeBytes - ImportBatchPlanner.DEFAULT_RESERVE_BYTES).coerceAtLeast(0L)
    return when {
        freeBytes < ImportBatchPlanner.DEFAULT_RESERVE_BYTES ->
            "Available storage is ${formatFileSize(freeBytes)}, which is below the 200 MB safety reserve needed to encrypt safely. Free up space on your device and try again."
        maxItemBytes > usable ->
            "The largest selected item (${formatFileSize(maxItemBytes)}) exceeds usable free space (${formatFileSize(usable)} after keeping a 200 MB reserve). Free up space or skip that item."
        else ->
            rawMessage ?: "Unable to fit ${formatFileSize(totalBytes)} into ${formatFileSize(freeBytes)} of free space."
    }
}

internal fun formatFileSize(bytes: Long): String {
    val safe = bytes.coerceAtLeast(0L)
    return when {
        safe < 1024L -> "$safe B"
        safe < 1024L * 1024L -> String.format(Locale.US, "%.1f KB", safe / 1024.0)
        safe < 1024L * 1024L * 1024L -> String.format(Locale.US, "%.1f MB", safe / (1024.0 * 1024.0))
        else -> String.format(Locale.US, "%.2f GB", safe / (1024.0 * 1024.0 * 1024.0))
    }
}

private const val TIGHT_SPACE_WARNING_BYTES: Long = 400L * 1024L * 1024L
