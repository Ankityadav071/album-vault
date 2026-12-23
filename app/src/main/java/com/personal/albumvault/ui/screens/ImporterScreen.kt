package com.personal.albumvault.ui.screens

import android.Manifest
import android.content.Context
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
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.SelectAll
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.TabRowDefaults
import androidx.compose.material3.TabRowDefaults.tabIndicatorOffset
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.personal.albumvault.core.model.MediaType
import com.personal.albumvault.core.model.PendingDeleteEntry
import com.personal.albumvault.media.DeviceAlbum
import com.personal.albumvault.media.DeviceMediaItem
import com.personal.albumvault.media.ImportBatchPlanner
import com.personal.albumvault.media.MediaImporter
import com.personal.albumvault.ui.VaultViewModel
import com.personal.albumvault.ui.components.AlbumNameDialog
import com.personal.albumvault.ui.theme.VaultColors
import com.personal.albumvault.ui.theme.VaultSpacing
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

@OptIn(ExperimentalMaterial3Api::class)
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
    var stopRequested = remember { AtomicBoolean(false) }
    var pendingStopLabel by remember { mutableStateOf(false) }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions(),
    ) {
        viewModel.session.endExternalIntent()
        accessLevel = queryMediaAccessLevel(context)
        if (accessLevel != MediaAccessLevel.NONE) {
            scanNonce++
        }
    }

    val appSettingsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult(),
    ) {
        viewModel.session.endExternalIntent()
        accessLevel = queryMediaAccessLevel(context)
        if (accessLevel != MediaAccessLevel.NONE) {
            scanNonce++
        }
    }

    fun requestMediaPermissions() {
        val perms = requiredMediaPermissions()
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
                    if (changed && updated != MediaAccessLevel.NONE && !isImporting) {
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

                if (result.pendingDeletes.isNotEmpty()) {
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

    Scaffold(
        containerColor = VaultColors.Background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = VaultColors.Background,
                    titleContentColor = VaultColors.TextPrimary,
                    actionIconContentColor = VaultColors.TextSecondary,
                ),
                navigationIcon = {
                    IconButton(
                        onClick = {
                            if (activeDeviceBucketId != null) {
                                activeDeviceBucketId = null
                            } else {
                                onBack()
                            }
                        },
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
                title = {
                    Column {
                        Text(
                            text = activeAlbum?.name ?: "Hide from device",
                            style = MaterialTheme.typography.titleLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (activeAlbum != null) {
                            Text(
                                text = if (activeAlbum.items.size == 1) "1 item" else "${activeAlbum.items.size} items",
                                style = MaterialTheme.typography.bodySmall,
                                color = VaultColors.TextSecondary,
                            )
                        }
                    }
                },
                actions = {
                    val scopeItems = when {
                        activeAlbum != null -> activeAlbum.items
                        selectedTab == 1 -> mediaItems
                        else -> emptyList()
                    }
                    if (accessLevel != MediaAccessLevel.NONE && scopeItems.isNotEmpty()) {
                        val scopeUris = scopeItems.map { it.contentUri.toString() }.toSet()
                        val allSelected = scopeUris.isNotEmpty() && scopeUris.all { it in selectedUris }
                        IconButton(
                            onClick = {
                                selectedUris = if (allSelected) {
                                    selectedUris - scopeUris
                                } else {
                                    selectedUris + scopeUris
                                }
                            },
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.SelectAll,
                                contentDescription = if (allSelected) "Deselect all" else "Select all",
                                tint = if (allSelected) VaultColors.Primary else VaultColors.TextSecondary,
                            )
                        }
                    }
                },
            )
        },
        bottomBar = {
            if (accessLevel != MediaAccessLevel.NONE) {
                Surface(
                    color = VaultColors.SurfaceContainer,
                    tonalElevation = 0.dp,
                    border = BorderStroke(1.dp, VaultColors.OutlineVariant),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(horizontal = VaultSpacing.Md, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(VaultColors.SurfaceContainerHigh)
                                .clickable { showTargetAlbumDialog = true }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Folder,
                                contentDescription = null,
                                tint = VaultColors.Primary,
                                modifier = Modifier.size(20.dp),
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Save to vault album",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = VaultColors.TextSecondary,
                                )
                                Text(
                                    text = targetAlbum?.name ?: "Create an album",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = VaultColors.TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Icon(
                                imageVector = Icons.Rounded.KeyboardArrowDown,
                                contentDescription = "Choose vault album",
                                tint = VaultColors.TextSecondary,
                            )
                        }

                        Button(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp),
                            enabled = selectedItems.isNotEmpty() && !isImporting,
                            onClick = { planAndStartImport(selectedItems) },
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Lock,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            val label = if (selectedItems.isEmpty()) {
                                "Select photos or videos"
                            } else {
                                "Hide ${selectedItems.size} ${if (selectedItems.size == 1) "item" else "items"} (${formatFileSize(selectedTotalBytes)})"
                            }
                            Text(
                                text = label,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            if (showCloudTipBanner) {
                CloudBackupTipCard(
                    onDismiss = { viewModel.markCloudTipSeen() },
                    modifier = Modifier.padding(horizontal = VaultSpacing.Md, vertical = VaultSpacing.Sm),
                )
            }

            if (accessLevel == MediaAccessLevel.NONE) {
                PermissionRequiredContent(
                    onRequestPermission = ::requestMediaPermissions,
                    onOpenSettings = ::openAppSettings,
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                )
            } else {
                if (accessLevel == MediaAccessLevel.PARTIAL) {
                    PartialAccessBanner(
                        onAdjustAccess = ::requestMediaPermissions,
                        onOpenSettings = ::openAppSettings,
                        modifier = Modifier.padding(horizontal = VaultSpacing.Md, vertical = VaultSpacing.Sm),
                    )
                }

                if (activeAlbum == null) {
                    TabRow(
                        selectedTabIndex = selectedTab,
                        containerColor = VaultColors.Background,
                        contentColor = VaultColors.Primary,
                        indicator = { tabPositions ->
                            if (selectedTab < tabPositions.size) {
                                TabRowDefaults.SecondaryIndicator(
                                    modifier = Modifier.tabIndicatorOffset(tabPositions[selectedTab]),
                                    color = VaultColors.Primary,
                                )
                            }
                        },
                        divider = { HorizontalDivider(color = VaultColors.OutlineVariant) },
                    ) {
                        Tab(
                            selected = selectedTab == 0,
                            onClick = { selectedTab = 0 },
                            text = { Text("Device Albums") },
                        )
                        Tab(
                            selected = selectedTab == 1,
                            onClick = { selectedTab = 1 },
                            text = { Text("All Media") },
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                ) {
                    when {
                        isScanning && mediaItems.isEmpty() -> {
                            Column(
                                modifier = Modifier.align(Alignment.Center),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                CircularProgressIndicator(color = VaultColors.Primary)
                                Spacer(modifier = Modifier.height(12.dp))
                                Text(
                                    text = "Scanning device media…",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = VaultColors.TextSecondary,
                                )
                            }
                        }

                        mediaItems.isEmpty() -> {
                            Column(
                                modifier = Modifier
                                    .align(Alignment.Center)
                                    .padding(VaultSpacing.Lg),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.PhotoLibrary,
                                    contentDescription = null,
                                    tint = VaultColors.TextSecondary.copy(alpha = 0.6f),
                                    modifier = Modifier.size(48.dp),
                                )
                                Spacer(modifier = Modifier.height(12.dp))
                                Text(
                                    text = "No accessible photos or videos found",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = VaultColors.TextPrimary,
                                    textAlign = TextAlign.Center,
                                )
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = if (accessLevel == MediaAccessLevel.PARTIAL) {
                                        "Grant full photo & video access to browse all device albums."
                                    } else {
                                        "Photos and videos saved on your device will appear here."
                                    },
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = VaultColors.TextSecondary,
                                    textAlign = TextAlign.Center,
                                )
                            }
                        }

                        activeAlbum != null -> {
                            DeviceMediaGrid(
                                items = activeAlbum.items,
                                selectedUris = selectedUris,
                                cache = deviceThumbCache,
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

                        selectedTab == 0 -> {
                            LazyVerticalGrid(
                                columns = GridCells.Fixed(2),
                                modifier = Modifier.fillMaxSize(),
                                contentPadding = PaddingValues(VaultSpacing.Md),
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

    if (showTargetAlbumDialog) {
        TargetVaultAlbumDialog(
            albums = vaultAlbums,
            selectedAlbumId = selectedTargetAlbumId,
            onSelect = { id ->
                selectedTargetAlbumId = id
                showTargetAlbumDialog = false
            },
            onCreateNew = {
                showTargetAlbumDialog = false
                startImportAfterAlbumCreate = false
                showNewAlbumDialog = true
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
        AlertDialog(
            onDismissRequest = { storageErrorText = null },
            containerColor = VaultColors.SurfaceContainer,
            icon = {
                Icon(
                    imageVector = Icons.Rounded.WarningAmber,
                    contentDescription = null,
                    tint = VaultColors.Warning,
                )
            },
            title = { Text("Not enough free space") },
            text = {
                Text(
                    text = msg,
                    style = MaterialTheme.typography.bodyMedium,
                    color = VaultColors.TextSecondary,
                )
            },
            confirmButton = {
                Button(onClick = { storageErrorText = null }) {
                    Text("OK")
                }
            },
        )
    }

    batchPlanConfirm?.let { plan ->
        val totalBatches = plan.batches.size
        val firstBatch = plan.batches.first()
        val remaining = plan.batches.drop(1).flatten()
        AlertDialog(
            onDismissRequest = { batchPlanConfirm = null },
            containerColor = VaultColors.SurfaceContainer,
            icon = {
                Icon(
                    imageVector = Icons.Rounded.WarningAmber,
                    contentDescription = null,
                    tint = VaultColors.Warning,
                )
            },
            title = {
                Text(
                    if (totalBatches > 1) {
                        "Split into $totalBatches safe batches?"
                    } else {
                        "Storage space is tight"
                    },
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Free space: ${formatFileSize(plan.freeBytes)} · Selected: ${formatFileSize(plan.totalBytes)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = VaultColors.TextPrimary,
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
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        batchPlanConfirm = null
                        val albumId = selectedTargetAlbumId ?: return@Button
                        executeBatch(
                            albumId = albumId,
                            batchItems = firstBatch,
                            batchNumber = 1,
                            totalBatches = totalBatches,
                            remainingAfterThis = remaining,
                        )
                    },
                ) {
                    Text(if (totalBatches > 1) "Start batch 1" else "Continue")
                }
            },
            dismissButton = {
                TextButton(onClick = { batchPlanConfirm = null }) {
                    Text("Cancel")
                }
            },
        )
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
        AlertDialog(
            onDismissRequest = { batchSummary = null },
            containerColor = VaultColors.SurfaceContainer,
            title = {
                Text(
                    when {
                        summary.pausedEarly -> "Import paused safely"
                        summary.remainingItems.isNotEmpty() ->
                            "Batch ${summary.batchNumber} of ${summary.totalBatches} complete"
                        else -> "Import finished with errors"
                    },
                )
            },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = "${summary.importedCount} ${if (summary.importedCount == 1) "item" else "items"} encrypted and verified.",
                        style = MaterialTheme.typography.bodyMedium,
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
                            style = MaterialTheme.typography.bodySmall,
                            color = VaultColors.Error,
                        )
                    }
                }
            },
            confirmButton = {
                if (summary.remainingItems.isNotEmpty()) {
                    Button(
                        onClick = {
                            val remaining = summary.remainingItems
                            batchSummary = null
                            planAndStartImport(remaining)
                        },
                    ) {
                        Text(if (summary.pausedEarly) "Resume import" else "Continue next batch")
                    }
                } else {
                    Button(
                        onClick = {
                            batchSummary = null
                            onBack()
                        },
                    ) {
                        Text("Done")
                    }
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        batchSummary = null
                        onBack()
                    },
                ) {
                    Text(if (summary.remainingItems.isNotEmpty()) "Done for now" else "Close")
                }
            },
        )
    }
}

@Composable
private fun CloudBackupTipCard(
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = VaultColors.PrimaryContainer.copy(alpha = 0.45f),
        border = BorderStroke(1.dp, VaultColors.Primary.copy(alpha = 0.35f)),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Rounded.CloudOff,
                    contentDescription = null,
                    tint = VaultColors.Primary,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "About cloud backups",
                    style = MaterialTheme.typography.titleSmall,
                    color = VaultColors.TextPrimary,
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
                TextButton(onClick = onDismiss) {
                    Text("Got it")
                }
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
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = VaultColors.WarningContainer,
        border = BorderStroke(1.dp, VaultColors.Warning.copy(alpha = 0.45f)),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(verticalAlignment = Alignment.Top) {
                Icon(
                    imageVector = Icons.Rounded.Info,
                    contentDescription = null,
                    tint = VaultColors.Warning,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "Limited photo & video access",
                        style = MaterialTheme.typography.titleSmall,
                        color = VaultColors.Warning,
                    )
                    Text(
                        text = "Android is only sharing the items you selected. Allow all photos and videos to browse every device album.",
                        style = MaterialTheme.typography.bodySmall,
                        color = VaultColors.TextPrimary.copy(alpha = 0.9f),
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
            ) {
                TextButton(onClick = onOpenSettings) {
                    Text("App settings")
                }
                Button(onClick = onAdjustAccess) {
                    Text("Select more")
                }
            }
        }
    }
}

@Composable
private fun PermissionRequiredContent(
    onRequestPermission: () -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.padding(VaultSpacing.Lg),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(
            imageVector = Icons.Rounded.PhotoLibrary,
            contentDescription = null,
            tint = VaultColors.Primary,
            modifier = Modifier.size(56.dp),
        )
        Spacer(modifier = Modifier.height(16.dp))
        Text(
            text = "Allow access to your media",
            style = MaterialTheme.typography.headlineSmall,
            color = VaultColors.TextPrimary,
            textAlign = TextAlign.Center,
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = "Album Vault works 100% offline. It only needs scoped media access so you can choose device albums or items to encrypt.",
            style = MaterialTheme.typography.bodyMedium,
            color = VaultColors.TextSecondary,
            textAlign = TextAlign.Center,
        )
        Spacer(modifier = Modifier.height(24.dp))
        Button(onClick = onRequestPermission) {
            Text("Grant media access")
        }
        Spacer(modifier = Modifier.height(8.dp))
        OutlinedButton(onClick = onOpenSettings) {
            Text("Open app settings")
        }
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
    val thumb by produceState<Bitmap?>(initialValue = null, key1 = album.coverUri.toString()) {
        value = if (coverItem != null) {
            loadDeviceThumbnail(context = null, item = coverItem, cache = cache)
        } else {
            null
        }
    }
    // Note: pass real Context safely below via LocalContext.
    val context = LocalContext.current
    val resolvedThumb by produceState<Bitmap?>(
        initialValue = cache.get(album.coverUri.toString()),
        key1 = album.coverUri.toString(),
    ) {
        value = if (coverItem != null) {
            loadDeviceThumbnail(context = context, item = coverItem, cache = cache)
        } else {
            null
        }
    }
    val displayBmp = resolvedThumb ?: thumb

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(16.dp),
        color = VaultColors.SurfaceContainer,
        border = BorderStroke(
            width = if (selectedCount > 0) 1.5.dp else 1.dp,
            color = if (selectedCount > 0) VaultColors.Primary else VaultColors.OutlineVariant,
        ),
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1.1f)
                    .background(VaultColors.SurfaceContainerHigh),
            ) {
                if (displayBmp != null && !displayBmp.isRecycled) {
                    Image(
                        bitmap = displayBmp.asImageBitmap(),
                        contentDescription = album.name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    Icon(
                        imageVector = Icons.Rounded.PhotoLibrary,
                        contentDescription = null,
                        tint = VaultColors.TextSecondary.copy(alpha = 0.55f),
                        modifier = Modifier
                            .size(32.dp)
                            .align(Alignment.Center),
                    )
                }

                if (selectedCount > 0) {
                    Surface(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(8.dp),
                        shape = RoundedCornerShape(10.dp),
                        color = VaultColors.Primary,
                    ) {
                        Text(
                            text = "$selectedCount selected",
                            style = MaterialTheme.typography.labelMedium,
                            color = VaultColors.OnPrimary,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                        )
                    }
                }
            }
            Column(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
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
                    style = MaterialTheme.typography.bodySmall,
                    color = VaultColors.TextSecondary,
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
    onToggleItem: (DeviceMediaItem) -> Unit,
) {
    val context = LocalContext.current
    LazyVerticalGrid(
        columns = GridCells.Fixed(3),
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(3.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        items(items, key = { it.contentUri.toString() }) { item ->
            val selected = item.contentUri.toString() in selectedUris
            val thumb by produceState<Bitmap?>(
                initialValue = cache.get(item.contentUri.toString()),
                key1 = item.contentUri.toString(),
            ) {
                value = loadDeviceThumbnail(context = context, item = item, cache = cache)
            }

            Box(
                modifier = Modifier
                    .aspectRatio(1f)
                    .clip(RoundedCornerShape(4.dp))
                    .background(VaultColors.SurfaceContainerHigh)
                    .clickable { onToggleItem(item) }
                    .then(
                        if (selected) {
                            Modifier.border(2.5.dp, VaultColors.Primary, RoundedCornerShape(4.dp))
                        } else {
                            Modifier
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
                        tint = VaultColors.TextSecondary.copy(alpha = 0.5f),
                        modifier = Modifier
                            .size(28.dp)
                            .align(Alignment.Center),
                    )
                }

                if (selected) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(VaultColors.Primary.copy(alpha = 0.24f)),
                    )
                }

                Icon(
                    imageVector = if (selected) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                    contentDescription = if (selected) "Selected" else "Not selected",
                    tint = if (selected) VaultColors.Primary else Color.White.copy(alpha = 0.85f),
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                        .size(22.dp)
                        .background(Color.Black.copy(alpha = 0.35f), CircleShape),
                )

                if (item.type == MediaType.VIDEO) {
                    Surface(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(5.dp),
                        shape = RoundedCornerShape(6.dp),
                        color = Color.Black.copy(alpha = 0.72f),
                        border = BorderStroke(0.5.dp, Color.White.copy(alpha = 0.15f)),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.PlayArrow,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(12.dp),
                            )
                            Spacer(modifier = Modifier.width(2.dp))
                            Text(
                                text = formatVideoDuration(item.durationMs),
                                style = MaterialTheme.typography.labelMedium,
                                color = Color.White,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TargetVaultAlbumDialog(
    albums: List<com.personal.albumvault.core.model.VaultAlbum>,
    selectedAlbumId: String?,
    onSelect: (String) -> Unit,
    onCreateNew: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = VaultColors.SurfaceContainer,
        title = { Text("Choose vault album") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                if (albums.isEmpty()) {
                    Text(
                        text = "No vault albums yet. Create your first album to hold these hidden items.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = VaultColors.TextSecondary,
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                } else {
                    albums.forEach { album ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { onSelect(album.id) }
                                .padding(vertical = 6.dp, horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(
                                selected = selectedAlbumId == album.id,
                                onClick = { onSelect(album.id) },
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = album.name,
                                style = MaterialTheme.typography.bodyLarge,
                                color = VaultColors.TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    HorizontalDivider(
                        modifier = Modifier.padding(vertical = 6.dp),
                        color = VaultColors.OutlineVariant,
                    )
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .clickable(onClick = onCreateNew)
                        .padding(horizontal = 8.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.CreateNewFolder,
                        contentDescription = null,
                        tint = VaultColors.Primary,
                        modifier = Modifier.size(22.dp),
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Text(
                        text = "+ New album",
                        style = MaterialTheme.typography.titleSmall,
                        color = VaultColors.Primary,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Close")
            }
        },
    )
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
        "Batch $batchNumber of $totalBatches · Encrypting…"
    } else {
        "Encrypting media…"
    }

    AlertDialog(
        onDismissRequest = {},
        properties = DialogProperties(
            dismissOnBackPress = false,
            dismissOnClickOutside = false,
        ),
        containerColor = VaultColors.SurfaceContainer,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "$current / $total",
                        style = MaterialTheme.typography.titleSmall,
                        color = VaultColors.Primary,
                    )
                    Text(
                        text = "${(fraction * 100f).toInt()}%",
                        style = MaterialTheme.typography.bodySmall,
                        color = VaultColors.TextSecondary,
                    )
                }
                LinearProgressIndicator(
                    progress = { fraction },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(RoundedCornerShape(3.dp)),
                    color = VaultColors.Primary,
                    trackColor = VaultColors.SurfaceContainerHighest,
                )
                val fileName = progress?.currentName.orEmpty()
                if (fileName.isNotEmpty()) {
                    Text(
                        text = fileName,
                        style = MaterialTheme.typography.bodyMedium,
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
                    color = VaultColors.TextSecondary,
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = !stopping,
                onClick = onStopAfterCurrent,
            ) {
                Text(if (stopping) "Stopping…" else "Stop after current")
            }
        },
    )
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
    context: Context?,
    item: DeviceMediaItem,
    cache: LruCache<String, Bitmap>,
): Bitmap? {
    if (context == null) return null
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
