package com.personal.albumvault.ui.screens

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.DriveFileMove
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.SelectAll
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.BottomAppBar
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.personal.albumvault.core.model.MediaType
import com.personal.albumvault.core.model.VaultMediaItem
import com.personal.albumvault.ui.VaultViewModel
import com.personal.albumvault.ui.components.AlbumNameDialog
import com.personal.albumvault.ui.components.ConfirmDeleteMediaDialog
import com.personal.albumvault.ui.components.DeleteAlbumDialog
import com.personal.albumvault.ui.components.MoveToAlbumDialog
import com.personal.albumvault.ui.components.UnhideChoiceDialog
import com.personal.albumvault.ui.theme.VaultColors
import com.personal.albumvault.ui.theme.VaultSpacing

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun AlbumDetailScreen(
    albumId: String,
    viewModel: VaultViewModel,
    onBack: () -> Unit,
    onOpenImporter: (String) -> Unit,
    onOpenViewer: (albumId: String, mediaId: String) -> Unit,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val album = uiState.index.albums.firstOrNull { it.id == albumId }
    val items = remember(uiState.index.items, albumId) {
        uiState.index.items
            .filter { it.albumId == albumId }
            .sortedByDescending { it.createdAtMs }
    }
    val otherAlbums = remember(uiState.index.albums, albumId) {
        uiState.index.albums.filterNot { it.id == albumId }
    }

    var selectedIds by remember { mutableStateOf(setOf<String>()) }
    var selectionMode by remember { mutableStateOf(false) }
    var showOverflowMenu by remember { mutableStateOf(false) }
    var showRenameDialog by remember { mutableStateOf(false) }
    var showDeleteAlbumDialog by remember { mutableStateOf(false) }
    var showMoveDialog by remember { mutableStateOf(false) }
    var showUnhideDialog by remember { mutableStateOf(false) }
    var showDeleteMediaDialog by remember { mutableStateOf(false) }

    fun exitSelection() {
        selectionMode = false
        selectedIds = emptySet()
    }

    BackHandler(enabled = selectionMode) {
        exitSelection()
    }

    if (album == null) {
        Scaffold(
            containerColor = VaultColors.Background,
            topBar = {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = VaultColors.Background),
                    title = { Text("Album") },
                    navigationIcon = {
                        IconButton(onClick = onBack) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                        }
                    },
                )
            },
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentAlignment = Alignment.Center,
            ) {
                Text("Album not found.", color = VaultColors.TextSecondary)
            }
        }
        return
    }

    Scaffold(
        containerColor = VaultColors.Background,
        topBar = {
            if (selectionMode) {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = VaultColors.SurfaceContainer,
                        titleContentColor = VaultColors.TextPrimary,
                    ),
                    navigationIcon = {
                        IconButton(onClick = { exitSelection() }) {
                            Icon(Icons.Rounded.Close, contentDescription = "Cancel selection")
                        }
                    },
                    title = { Text("${selectedIds.size} selected") },
                    actions = {
                        val allSelected = items.isNotEmpty() && selectedIds.size == items.size
                        IconButton(
                            onClick = {
                                selectedIds = if (allSelected) {
                                    emptySet()
                                } else {
                                    items.map { it.id }.toSet()
                                }
                            },
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.SelectAll,
                                contentDescription = if (allSelected) "Deselect all" else "Select all",
                                tint = if (allSelected) VaultColors.Primary else VaultColors.TextSecondary,
                            )
                        }
                    },
                )
            } else {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = VaultColors.Background,
                        titleContentColor = VaultColors.TextPrimary,
                        actionIconContentColor = VaultColors.TextSecondary,
                    ),
                    navigationIcon = {
                        IconButton(onClick = onBack) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                        }
                    },
                    title = {
                        Column {
                            Text(
                                text = album.name,
                                style = MaterialTheme.typography.titleLarge,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = if (items.size == 1) "1 item" else "${items.size} items",
                                style = MaterialTheme.typography.bodySmall,
                                color = VaultColors.TextSecondary,
                            )
                        }
                    },
                    actions = {
                        IconButton(onClick = { onOpenImporter(albumId) }) {
                            Icon(Icons.Rounded.Add, contentDescription = "Add media to album")
                        }
                        Box {
                            IconButton(onClick = { showOverflowMenu = true }) {
                                Icon(Icons.Rounded.MoreVert, contentDescription = "Album options")
                            }
                            DropdownMenu(
                                expanded = showOverflowMenu,
                                onDismissRequest = { showOverflowMenu = false },
                            ) {
                                if (items.isNotEmpty()) {
                                    DropdownMenuItem(
                                        text = { Text("Select items") },
                                        onClick = {
                                            showOverflowMenu = false
                                            selectionMode = true
                                        },
                                    )
                                }
                                DropdownMenuItem(
                                    text = { Text("Rename album") },
                                    onClick = {
                                        showOverflowMenu = false
                                        showRenameDialog = true
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text("Delete album", color = VaultColors.Error) },
                                    onClick = {
                                        showOverflowMenu = false
                                        showDeleteAlbumDialog = true
                                    },
                                )
                            }
                        }
                    },
                )
            }
        },
        bottomBar = {
            if (selectionMode && selectedIds.isNotEmpty()) {
                BottomAppBar(
                    containerColor = VaultColors.SurfaceContainer,
                    contentColor = VaultColors.TextPrimary,
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                    ) {
                        TextButton(onClick = { showMoveDialog = true }) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.DriveFileMove,
                                contentDescription = null,
                                modifier = Modifier.size(20.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Move")
                        }
                        TextButton(onClick = { showUnhideDialog = true }) {
                            Icon(
                                imageVector = Icons.Rounded.Visibility,
                                contentDescription = null,
                                modifier = Modifier.size(20.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Unhide")
                        }
                        TextButton(onClick = { showDeleteMediaDialog = true }) {
                            Icon(
                                imageVector = Icons.Rounded.DeleteOutline,
                                contentDescription = null,
                                tint = VaultColors.Error,
                                modifier = Modifier.size(20.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Delete", color = VaultColors.Error)
                        }
                    }
                }
            }
        },
    ) { innerPadding ->
        if (items.isEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .padding(VaultSpacing.Lg),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Image,
                    contentDescription = null,
                    tint = VaultColors.TextSecondary.copy(alpha = 0.6f),
                    modifier = Modifier.size(48.dp),
                )
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = "No hidden media yet",
                    style = MaterialTheme.typography.titleMedium,
                    color = VaultColors.TextPrimary,
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Tap below to encrypt photos or videos into this album.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = VaultColors.TextSecondary,
                )
                Spacer(modifier = Modifier.height(VaultSpacing.Md))
                Button(onClick = { onOpenImporter(albumId) }) {
                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Hide media here")
                }
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Fixed(3),
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentPadding = PaddingValues(3.dp),
                horizontalArrangement = Arrangement.spacedBy(3.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                items(items, key = { it.id }) { item ->
                    val isSelected = item.id in selectedIds
                    MediaThumbnailCell(
                        item = item,
                        selectionMode = selectionMode,
                        selected = isSelected,
                        viewModel = viewModel,
                        modifier = Modifier.combinedClickable(
                            onClick = {
                                if (selectionMode) {
                                    selectedIds = if (isSelected) {
                                        val next = selectedIds - item.id
                                        if (next.isEmpty()) selectionMode = false
                                        next
                                    } else {
                                        selectedIds + item.id
                                    }
                                } else {
                                    onOpenViewer(albumId, item.id)
                                }
                            },
                            onLongClick = {
                                if (!selectionMode) {
                                    selectionMode = true
                                    selectedIds = setOf(item.id)
                                }
                            },
                        ),
                    )
                }
            }
        }
    }

    if (showRenameDialog) {
        AlbumNameDialog(
            title = "Rename album",
            confirmLabel = "Save",
            initialName = album.name,
            onConfirm = { newName ->
                showRenameDialog = false
                viewModel.renameAlbum(albumId, newName)
            },
            onDismiss = { showRenameDialog = false },
        )
    }

    if (showDeleteAlbumDialog) {
        DeleteAlbumDialog(
            albumName = album.name,
            itemCount = items.size,
            otherAlbums = otherAlbums,
            onMoveAndDelete = { targetId ->
                showDeleteAlbumDialog = false
                viewModel.deleteAlbum(albumId, moveItemsToAlbumId = targetId, onDeleted = onBack)
            },
            onDeleteAll = {
                showDeleteAlbumDialog = false
                viewModel.deleteAlbum(albumId, moveItemsToAlbumId = null, onDeleted = onBack)
            },
            onDismiss = { showDeleteAlbumDialog = false },
        )
    }

    if (showMoveDialog) {
        MoveToAlbumDialog(
            itemCount = selectedIds.size,
            albums = uiState.index.albums,
            currentAlbumId = albumId,
            onConfirm = { targetAlbumId ->
                showMoveDialog = false
                val ids = selectedIds
                exitSelection()
                viewModel.moveItems(ids, targetAlbumId)
            },
            onDismiss = { showMoveDialog = false },
        )
    }

    if (showUnhideDialog) {
        val selectedItems = items.filter { it.id in selectedIds }
        UnhideChoiceDialog(
            itemCount = selectedItems.size,
            onMoveBack = {
                showUnhideDialog = false
                exitSelection()
                viewModel.unhideItems(selectedItems, removeFromVault = true)
            },
            onSaveCopy = {
                showUnhideDialog = false
                exitSelection()
                viewModel.unhideItems(selectedItems, removeFromVault = false)
            },
            onDismiss = { showUnhideDialog = false },
        )
    }

    if (showDeleteMediaDialog) {
        ConfirmDeleteMediaDialog(
            itemCount = selectedIds.size,
            onConfirm = {
                showDeleteMediaDialog = false
                val ids = selectedIds
                exitSelection()
                viewModel.deleteItems(ids)
            },
            onDismiss = { showDeleteMediaDialog = false },
        )
    }
}

@Composable
private fun MediaThumbnailCell(
    item: VaultMediaItem,
    selectionMode: Boolean,
    selected: Boolean,
    viewModel: VaultViewModel,
    modifier: Modifier = Modifier,
) {
    val bitmap by produceState<Bitmap?>(initialValue = null, key1 = item.id) {
        value = viewModel.loadThumbnail(item.id)
    }

    Box(
        modifier = modifier
            .aspectRatio(1f)
            .clip(RoundedCornerShape(4.dp))
            .background(VaultColors.SurfaceContainerHigh)
            .then(
                if (selected) {
                    Modifier.border(2.5.dp, VaultColors.Primary, RoundedCornerShape(4.dp))
                } else {
                    Modifier
                },
            ),
    ) {
        val bmp = bitmap
        if (bmp != null) {
            Image(
                bitmap = bmp.asImageBitmap(),
                contentDescription = item.originalDisplayName,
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
                    .background(VaultColors.Primary.copy(alpha = 0.22f)),
            )
        }

        if (selectionMode) {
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
        }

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

fun formatVideoDuration(durationMs: Long): String {
    val totalSeconds = (durationMs / 1_000L).coerceAtLeast(0L)
    val hours = totalSeconds / 3_600L
    val minutes = (totalSeconds % 3_600L) / 60L
    val seconds = totalSeconds % 60L
    return if (hours > 0L) {
        "%d:%02d:%02d".format(hours, minutes, seconds)
    } else {
        "%02d:%02d".format(minutes, seconds)
    }
}
