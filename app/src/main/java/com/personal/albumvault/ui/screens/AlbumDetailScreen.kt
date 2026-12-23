package com.personal.albumvault.ui.screens

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.DriveFileMove
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.personal.albumvault.core.model.MediaType
import com.personal.albumvault.core.model.VaultMediaItem
import com.personal.albumvault.ui.VaultViewModel
import com.personal.albumvault.ui.components.AlbumNameDialog
import com.personal.albumvault.ui.components.AmbientGlassBackdrop
import com.personal.albumvault.ui.components.ConfirmDeleteMediaDialog
import com.personal.albumvault.ui.components.DeleteAlbumDialog
import com.personal.albumvault.ui.components.GlassBottomDock
import com.personal.albumvault.ui.components.GlassCard
import com.personal.albumvault.ui.components.GlassFilterPill
import com.personal.albumvault.ui.components.GlassIconButton
import com.personal.albumvault.ui.components.MoveToAlbumDialog
import com.personal.albumvault.ui.components.UnhideChoiceDialog
import com.personal.albumvault.ui.components.VercelPrimaryButton
import com.personal.albumvault.ui.components.formatVaultBytes
import com.personal.albumvault.ui.components.liquidGlass
import com.personal.albumvault.ui.navigation.VaultSpecialAlbums
import com.personal.albumvault.ui.theme.VaultColors
import com.personal.albumvault.ui.theme.VaultSpacing
import com.personal.albumvault.ui.theme.VaultTextStyles

private enum class DetailFilter(val label: String) {
    ALL("All"),
    FAVORITES("Favorites"),
    PHOTOS("Photos"),
    VIDEOS("Videos"),
}

private enum class DetailSort(val label: String) {
    NEWEST("Newest"),
    OLDEST("Oldest"),
    NAME("Name"),
    LARGEST("Largest"),
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun AlbumDetailScreen(
    albumId: String,
    viewModel: VaultViewModel,
    onBack: () -> Unit,
    onOpenImporter: (String) -> Unit,
    onOpenViewer: (albumId: String, mediaId: String) -> Unit,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    val isAll = albumId == VaultSpecialAlbums.ALL
    val isFavorites = albumId == VaultSpecialAlbums.FAVORITES
    val isVideos = albumId == VaultSpecialAlbums.VIDEOS
    val isVirtual = isAll || isFavorites || isVideos

    val album = if (isVirtual) null else uiState.index.albums.firstOrNull { it.id == albumId }
    val baseItems = remember(uiState.index.items, albumId, isAll, isFavorites, isVideos) {
        when {
            isAll -> uiState.index.items
            isFavorites -> uiState.index.items.filter { it.isFavorite }
            isVideos -> uiState.index.items.filter { it.type == MediaType.VIDEO }
            else -> uiState.index.items.filter { it.albumId == albumId }
        }
    }
    val otherAlbums = remember(uiState.index.albums, albumId, isVirtual) {
        if (isVirtual) uiState.index.albums else uiState.index.albums.filterNot { it.id == albumId }
    }

    var activeFilter by remember { mutableStateOf(DetailFilter.ALL) }
    var activeSort by remember { mutableStateOf(DetailSort.NEWEST) }
    var showSortMenu by remember { mutableStateOf(false) }

    val favoriteCount = remember(baseItems) { baseItems.count { it.isFavorite } }
    val photoCount = remember(baseItems) { baseItems.count { it.type == MediaType.PHOTO } }
    val videoCount = remember(baseItems) { baseItems.count { it.type == MediaType.VIDEO } }

    val displayedItems = remember(baseItems, activeFilter, activeSort) {
        val filtered = when (activeFilter) {
            DetailFilter.ALL -> baseItems
            DetailFilter.FAVORITES -> baseItems.filter { it.isFavorite }
            DetailFilter.PHOTOS -> baseItems.filter { it.type == MediaType.PHOTO }
            DetailFilter.VIDEOS -> baseItems.filter { it.type == MediaType.VIDEO }
        }
        when (activeSort) {
            DetailSort.NEWEST -> filtered.sortedByDescending { it.createdAtMs }
            DetailSort.OLDEST -> filtered.sortedBy { it.createdAtMs }
            DetailSort.NAME -> filtered.sortedBy { it.originalDisplayName.lowercase() }
            DetailSort.LARGEST -> filtered.sortedByDescending { it.plaintextSizeBytes }
        }
    }

    val totalSizeBytes = remember(displayedItems) {
        displayedItems.sumOf { it.plaintextSizeBytes }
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

    if (!isVirtual && album == null) {
        AmbientGlassBackdrop {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .padding(horizontal = VaultSpacing.Md, vertical = 12.dp),
            ) {
                GlassIconButton(onClick = onBack, size = 42.dp) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "Back",
                        modifier = Modifier.size(19.dp),
                    )
                }
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    GlassCard(shape = RoundedCornerShape(24.dp)) {
                        Column(
                            modifier = Modifier.padding(horizontal = 28.dp, vertical = 24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Text(
                                text = "Album not found",
                                style = MaterialTheme.typography.titleMedium,
                                color = VaultColors.TextPrimary,
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = "This album may have been removed.",
                                style = MaterialTheme.typography.bodySmall,
                                color = VaultColors.TextSecondary,
                            )
                        }
                    }
                }
            }
        }
        return
    }

    val title = when {
        isAll -> "All Media"
        isFavorites -> "Favorites"
        isVideos -> "Videos"
        else -> album!!.name
    }

    val selectedItems = remember(displayedItems, selectedIds) {
        displayedItems.filter { it.id in selectedIds }
    }
    val allSelectedAreFavorites = selectedItems.isNotEmpty() && selectedItems.all { it.isFavorite }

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
                if (selectionMode) {
                    GlassIconButton(
                        onClick = { exitSelection() },
                        size = 42.dp,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Cancel selection",
                            modifier = Modifier.size(19.dp),
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "${selectedIds.size} selected",
                            style = MaterialTheme.typography.titleLarge.copy(fontFeatureSettings = "tnum"),
                            color = VaultColors.TextPrimary,
                        )
                        val selectedBytes = selectedItems.sumOf { it.plaintextSizeBytes }
                        Text(
                            text = formatVaultBytes(selectedBytes),
                            style = VaultTextStyles.TabularMeta,
                            color = VaultColors.TextSecondary,
                        )
                    }
                    val allSelected = displayedItems.isNotEmpty() && selectedIds.size == displayedItems.size
                    Row(
                        modifier = Modifier
                            .height(34.dp)
                            .liquidGlass(
                                shape = RoundedCornerShape(999.dp),
                                fillColor = if (allSelected) VaultColors.Primary else VaultColors.GlassFillElevated,
                                borderWidth = 0.8.dp,
                            )
                            .clickable {
                                selectedIds = if (allSelected) {
                                    emptySet()
                                } else {
                                    displayedItems.map { it.id }.toSet()
                                }
                            }
                            .padding(horizontal = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = if (allSelected) "Clear" else "All",
                            style = VaultTextStyles.TabularMeta.copy(fontWeight = FontWeight.SemiBold),
                            color = if (allSelected) VaultColors.OnPrimary else VaultColors.TextPrimary,
                        )
                    }
                } else {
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
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.titleLarge,
                            color = VaultColors.TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        val itemNoun = if (displayedItems.size == 1) "item" else "items"
                        Text(
                            text = if (totalSizeBytes > 0L) {
                                "${displayedItems.size} $itemNoun · ${formatVaultBytes(totalSizeBytes)}"
                            } else {
                                "${displayedItems.size} $itemNoun"
                            },
                            style = VaultTextStyles.TabularMeta,
                            color = VaultColors.TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (displayedItems.isNotEmpty()) {
                            Row(
                                modifier = Modifier
                                    .height(34.dp)
                                    .liquidGlass(
                                        shape = RoundedCornerShape(999.dp),
                                        fillColor = VaultColors.GlassFillElevated,
                                        borderWidth = 0.8.dp,
                                    )
                                    .clickable { selectionMode = true }
                                    .padding(horizontal = 13.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = "Select",
                                    style = VaultTextStyles.TabularMeta.copy(fontWeight = FontWeight.Medium),
                                    color = VaultColors.TextPrimary,
                                )
                            }
                        }

                        if (!isVirtual) {
                            GlassIconButton(
                                onClick = { onOpenImporter(albumId) },
                                size = 40.dp,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Add,
                                    contentDescription = "Add media",
                                    modifier = Modifier.size(20.dp),
                                )
                            }

                            Box {
                                GlassIconButton(
                                    onClick = { showOverflowMenu = true },
                                    size = 40.dp,
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.MoreVert,
                                        contentDescription = "Album options",
                                        modifier = Modifier.size(19.dp),
                                    )
                                }
                                DropdownMenu(
                                    expanded = showOverflowMenu,
                                    onDismissRequest = { showOverflowMenu = false },
                                    containerColor = VaultColors.SurfaceContainer,
                                ) {
                                    DropdownMenuItem(
                                        text = {
                                            Text("Rename album", color = VaultColors.TextPrimary)
                                        },
                                        onClick = {
                                            showOverflowMenu = false
                                            showRenameDialog = true
                                        },
                                    )
                                    DropdownMenuItem(
                                        text = {
                                            Text("Delete album", color = VaultColors.Error)
                                        },
                                        onClick = {
                                            showOverflowMenu = false
                                            showDeleteAlbumDialog = true
                                        },
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Filter & Sort strip
            if (baseItems.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = VaultSpacing.Md, end = VaultSpacing.Md, bottom = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        GlassFilterPill(
                            label = DetailFilter.ALL.label,
                            count = baseItems.size,
                            selected = activeFilter == DetailFilter.ALL,
                            onClick = { activeFilter = DetailFilter.ALL },
                        )
                        GlassFilterPill(
                            label = DetailFilter.FAVORITES.label,
                            count = favoriteCount,
                            selected = activeFilter == DetailFilter.FAVORITES,
                            onClick = { activeFilter = DetailFilter.FAVORITES },
                        )
                        GlassFilterPill(
                            label = DetailFilter.PHOTOS.label,
                            count = photoCount,
                            selected = activeFilter == DetailFilter.PHOTOS,
                            onClick = { activeFilter = DetailFilter.PHOTOS },
                        )
                        GlassFilterPill(
                            label = DetailFilter.VIDEOS.label,
                            count = videoCount,
                            selected = activeFilter == DetailFilter.VIDEOS,
                            onClick = { activeFilter = DetailFilter.VIDEOS },
                        )
                    }

                    Box {
                        Row(
                            modifier = Modifier
                                .height(34.dp)
                                .liquidGlass(
                                    shape = RoundedCornerShape(999.dp),
                                    fillColor = VaultColors.GlassFillElevated,
                                    borderWidth = 0.8.dp,
                                )
                                .clickable { showSortMenu = true }
                                .padding(horizontal = 11.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.SwapVert,
                                contentDescription = "Sort media",
                                tint = VaultColors.TextSecondary,
                                modifier = Modifier.size(14.dp),
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = activeSort.label,
                                style = VaultTextStyles.TabularMeta,
                                color = VaultColors.TextPrimary,
                                maxLines = 1,
                            )
                        }
                        DropdownMenu(
                            expanded = showSortMenu,
                            onDismissRequest = { showSortMenu = false },
                            containerColor = VaultColors.SurfaceContainer,
                        ) {
                            DetailSort.entries.forEach { sortOption ->
                                val isCurrent = sortOption == activeSort
                                DropdownMenuItem(
                                    text = {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        ) {
                                            Text(
                                                text = sortOption.label,
                                                color = if (isCurrent) VaultColors.Primary else VaultColors.TextSecondary,
                                            )
                                            if (isCurrent) {
                                                Icon(
                                                    imageVector = Icons.Rounded.Check,
                                                    contentDescription = null,
                                                    tint = VaultColors.Primary,
                                                    modifier = Modifier.size(16.dp),
                                                )
                                            }
                                        }
                                    },
                                    onClick = {
                                        activeSort = sortOption
                                        showSortMenu = false
                                    },
                                )
                            }
                        }
                    }
                }
            }

            // Content grid / empty state
            if (displayedItems.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = VaultSpacing.Lg),
                    contentAlignment = Alignment.Center,
                ) {
                    GlassCard(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(26.dp),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = VaultSpacing.Lg, vertical = VaultSpacing.Xl),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(54.dp)
                                    .liquidGlass(shape = CircleShape, fillColor = VaultColors.GlassFillElevated),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = if (isFavorites || activeFilter == DetailFilter.FAVORITES) {
                                        Icons.Rounded.Star
                                    } else {
                                        Icons.Rounded.Image
                                    },
                                    contentDescription = null,
                                    tint = VaultColors.TextSecondary,
                                    modifier = Modifier.size(24.dp),
                                )
                            }
                            Spacer(modifier = Modifier.height(14.dp))
                            Text(
                                text = when {
                                    activeFilter != DetailFilter.ALL -> "No matching media"
                                    isFavorites -> "No favorites yet"
                                    isVideos -> "No videos yet"
                                    else -> "No hidden media yet"
                                },
                                style = MaterialTheme.typography.titleMedium,
                                color = VaultColors.TextPrimary,
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = when {
                                    activeFilter != DetailFilter.ALL -> "Switch the filter pill above to see other encrypted items."
                                    isFavorites -> "Select items and tap Star to pin them here."
                                    isVideos -> "Hide videos from your device to watch them encrypted offline."
                                    else -> "Encrypt photos or videos directly into this album."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = VaultColors.TextSecondary,
                                textAlign = TextAlign.Center,
                            )
                            if (activeFilter == DetailFilter.ALL && !isFavorites && !isVideos) {
                                Spacer(modifier = Modifier.height(VaultSpacing.Md))
                                VercelPrimaryButton(
                                    text = "Hide media here",
                                    onClick = { onOpenImporter(albumId) },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = Icons.Rounded.Add,
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp),
                                        )
                                    },
                                )
                            }
                        }
                    }
                }
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(3),
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        start = 10.dp,
                        end = 10.dp,
                        top = 2.dp,
                        bottom = 112.dp,
                    ),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    items(displayedItems, key = { it.id }) { item ->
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

        // Floating Liquid Glass Multi-Select Dock
        AnimatedVisibility(
            visible = selectionMode && selectedIds.isNotEmpty(),
            enter = fadeIn() + slideInVertically { it / 2 },
            exit = fadeOut() + slideOutVertically { it / 2 },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 16.dp, start = 16.dp, end = 16.dp),
        ) {
            GlassBottomDock(
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                DockActionPill(
                    icon = if (allSelectedAreFavorites) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                    label = if (allSelectedAreFavorites) "Unstar" else "Star",
                    tint = if (allSelectedAreFavorites) VaultColors.Favorite else VaultColors.TextPrimary,
                    onClick = {
                        val ids = selectedIds
                        viewModel.setFavorite(ids, !allSelectedAreFavorites)
                        exitSelection()
                    },
                )
                DockActionPill(
                    icon = Icons.AutoMirrored.Rounded.DriveFileMove,
                    label = "Move",
                    tint = VaultColors.TextPrimary,
                    onClick = { showMoveDialog = true },
                )
                DockActionPill(
                    icon = Icons.Rounded.Visibility,
                    label = "Unhide",
                    tint = VaultColors.TextPrimary,
                    onClick = { showUnhideDialog = true },
                )
                DockActionPill(
                    icon = Icons.Rounded.DeleteOutline,
                    label = "Delete",
                    tint = VaultColors.Error,
                    onClick = { showDeleteMediaDialog = true },
                )
            }
        }
    }

    if (showRenameDialog && album != null) {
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

    if (showDeleteAlbumDialog && album != null) {
        DeleteAlbumDialog(
            albumName = album.name,
            itemCount = baseItems.size,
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
            currentAlbumId = if (isVirtual) "" else albumId,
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
private fun DockActionPill(
    icon: ImageVector,
    label: String,
    tint: Color,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .height(42.dp)
            .clip(RoundedCornerShape(999.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = tint,
            modifier = Modifier.size(17.dp),
        )
        Spacer(modifier = Modifier.width(5.dp))
        Text(
            text = label,
            style = VaultTextStyles.TabularMeta.copy(fontWeight = FontWeight.Medium),
            color = tint,
            maxLines = 1,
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

    val shape = RoundedCornerShape(12.dp)
    Box(
        modifier = modifier
            .aspectRatio(1f)
            .clip(shape)
            .background(VaultColors.SurfaceContainer)
            .border(
                width = if (selected) 2.dp else 0.6.dp,
                color = if (selected) VaultColors.Primary else VaultColors.GlassBorderDim,
                shape = shape,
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
                tint = VaultColors.TextTertiary,
                modifier = Modifier
                    .size(24.dp)
                    .align(Alignment.Center),
            )
        }

        if (selected) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.White.copy(alpha = 0.16f)),
            )
        }

        if (item.isFavorite) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(6.dp)
                    .size(20.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.60f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Star,
                    contentDescription = "Favorite",
                    tint = VaultColors.Favorite,
                    modifier = Modifier.size(12.dp),
                )
            }
        }

        if (selectionMode) {
            if (selected) {
                Icon(
                    imageVector = Icons.Rounded.CheckCircle,
                    contentDescription = "Selected",
                    tint = VaultColors.Primary,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                        .size(22.dp)
                        .background(VaultColors.Background.copy(alpha = 0.65f), CircleShape),
                )
            } else {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                        .size(22.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.35f))
                        .border(1.5.dp, Color.White.copy(alpha = 0.85f), CircleShape),
                )
            }
        }

        if (item.type == MediaType.VIDEO) {
            Row(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(5.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(Color.Black.copy(alpha = 0.68f))
                    .border(0.5.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(999.dp))
                    .padding(horizontal = 6.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = Icons.Rounded.PlayArrow,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(10.dp),
                )
                Spacer(modifier = Modifier.width(2.dp))
                Text(
                    text = formatVideoDuration(item.durationMs),
                    style = VaultTextStyles.GlassBadge.copy(letterSpacing = 0.2.sp),
                    color = Color.White,
                )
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
