package com.personal.albumvault.ui.screens

import android.graphics.Bitmap
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items as rowItems
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.personal.albumvault.core.model.MediaType
import com.personal.albumvault.core.model.PendingDeleteEntry
import com.personal.albumvault.core.model.VaultAlbum
import com.personal.albumvault.core.model.VaultMediaItem
import com.personal.albumvault.ui.VaultViewModel
import com.personal.albumvault.ui.components.AlbumNameDialog
import com.personal.albumvault.ui.components.AmbientGlassBackdrop
import com.personal.albumvault.ui.components.DeleteAlbumDialog
import com.personal.albumvault.ui.components.GlassBottomDock
import com.personal.albumvault.ui.components.GlassCard
import com.personal.albumvault.ui.components.GlassFilterPill
import com.personal.albumvault.ui.components.GlassIconButton
import com.personal.albumvault.ui.components.GlassSecondaryButton
import com.personal.albumvault.ui.components.GlassStatusPill
import com.personal.albumvault.ui.components.VercelPrimaryButton
import com.personal.albumvault.ui.components.formatDurationBadge
import com.personal.albumvault.ui.components.formatVaultBytes
import com.personal.albumvault.ui.components.glassBorderBrush
import com.personal.albumvault.ui.components.liquidGlass
import com.personal.albumvault.ui.navigation.VaultSpecialAlbums
import com.personal.albumvault.ui.theme.VaultColors
import com.personal.albumvault.ui.theme.VaultSpacing
import com.personal.albumvault.ui.theme.VaultTextStyles

private enum class HomeFilterTab {
    ALBUMS,
    ALL,
    FAVORITES,
    VIDEOS,
}

@Composable
fun AlbumsHomeScreen(
    viewModel: VaultViewModel,
    onOpenAlbum: (String) -> Unit,
    onOpenViewer: (albumId: String, mediaId: String) -> Unit,
    onOpenImporter: () -> Unit,
    onOpenSettings: () -> Unit,
    onLock: () -> Unit,
    onLaunchDeleteRequest: (List<PendingDeleteEntry>) -> Unit,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val albums = uiState.index.albums
    val allItems = uiState.index.items

    val albumNamesById = remember(albums) {
        albums.associate { it.id to it.name }
    }
    val itemsByAlbum = remember(allItems) {
        allItems.groupBy { it.albumId }
    }
    val favoriteItems = remember(allItems) {
        allItems.filter { it.isFavorite }.sortedByDescending { it.createdAtMs }
    }
    val videoItems = remember(allItems) {
        allItems.filter { it.type == MediaType.VIDEO }.sortedByDescending { it.createdAtMs }
    }
    val sortedAllItems = remember(allItems) {
        allItems.sortedByDescending { it.createdAtMs }
    }
    val recentItems = remember(allItems) {
        allItems.sortedByDescending { it.importedAtMs }.take(8)
    }

    val photoCount = remember(allItems) { allItems.count { it.type == MediaType.PHOTO } }
    val videoCount = remember(allItems) { allItems.count { it.type == MediaType.VIDEO } }
    val totalBytes = remember(allItems) { allItems.sumOf { it.plaintextSizeBytes } }

    var activeTab by remember { mutableStateOf(HomeFilterTab.ALBUMS) }
    var searchQuery by remember { mutableStateOf("") }
    var showNewAlbumDialog by remember { mutableStateOf(false) }
    var quickActionAlbum by remember { mutableStateOf<VaultAlbum?>(null) }
    var renameTargetAlbum by remember { mutableStateOf<VaultAlbum?>(null) }
    var deleteTargetAlbum by remember { mutableStateOf<VaultAlbum?>(null) }

    val trimmedQuery = searchQuery.trim()
    val isSearching = trimmedQuery.isNotEmpty()

    val matchingAlbums = remember(albums, trimmedQuery) {
        if (trimmedQuery.isEmpty()) albums
        else albums.filter { it.name.contains(trimmedQuery, ignoreCase = true) }
    }
    val matchingMedia = remember(allItems, albumNamesById, trimmedQuery) {
        if (trimmedQuery.isEmpty()) emptyList()
        else allItems.filter { item ->
            item.originalDisplayName.contains(trimmedQuery, ignoreCase = true) ||
                albumNamesById[item.albumId]?.contains(trimmedQuery, ignoreCase = true) == true
        }.sortedByDescending { it.createdAtMs }
    }

    AmbientGlassBackdrop {
        LazyVerticalGrid(
            columns = GridCells.Fixed(6),
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding(),
            contentPadding = PaddingValues(
                start = VaultSpacing.Md,
                end = VaultSpacing.Md,
                top = 12.dp,
                bottom = 112.dp,
            ),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            // Crisp minimal header
            item(span = { GridItemSpan(6) }) {
                HomeHeader(
                    onLock = onLock,
                    onOpenSettings = onOpenSettings,
                )
            }

            // Vercel-style Vault Overview strip
            item(span = { GridItemSpan(6) }) {
                VaultOverviewStrip(
                    itemCount = allItems.size,
                    totalBytes = totalBytes,
                    albumCount = albums.size,
                    photoCount = photoCount,
                    videoCount = videoCount,
                    favoriteCount = favoriteItems.size,
                )
            }

            // Pending-delete banner
            if (uiState.pendingDeletes.isNotEmpty()) {
                item(span = { GridItemSpan(6) }) {
                    PendingDeleteBanner(
                        count = uiState.pendingDeletes.size,
                        onRemoveOriginals = { onLaunchDeleteRequest(uiState.pendingDeletes) },
                        onDismiss = { viewModel.dismissAllPendingDeletes() },
                    )
                }
            }

            // Translucent Liquid Glass Search bar
            item(span = { GridItemSpan(6) }) {
                GlassSearchBar(
                    query = searchQuery,
                    onQueryChange = { searchQuery = it },
                )
            }

            if (isSearching) {
                if (matchingAlbums.isEmpty() && matchingMedia.isEmpty()) {
                    item(span = { GridItemSpan(6) }) {
                        InlineEmptyCard(
                            icon = Icons.Rounded.Search,
                            title = "No matches found",
                            subtitle = "Nothing matched \"$trimmedQuery\" in your encrypted vault.",
                        )
                    }
                } else {
                    if (matchingAlbums.isNotEmpty()) {
                        item(span = { GridItemSpan(6) }) {
                            HomeSectionHeader(
                                label = "ALBUMS",
                                count = matchingAlbums.size,
                            )
                        }
                        items(
                            items = matchingAlbums,
                            key = { "search-album-${it.id}" },
                            span = { GridItemSpan(3) },
                        ) { album ->
                            val albumItems = itemsByAlbum[album.id].orEmpty()
                            val coverId = album.coverMediaId ?: albumItems.firstOrNull()?.id
                            val albumBytes = remember(albumItems) {
                                albumItems.sumOf { it.plaintextSizeBytes }
                            }
                            AlbumGlassCard(
                                album = album,
                                itemCount = albumItems.size,
                                sizeBytes = albumBytes,
                                coverMediaId = coverId,
                                viewModel = viewModel,
                                onClick = { onOpenAlbum(album.id) },
                                onLongClick = { quickActionAlbum = album },
                            )
                        }
                    }

                    if (matchingMedia.isNotEmpty()) {
                        item(span = { GridItemSpan(6) }) {
                            HomeSectionHeader(
                                label = "MEDIA",
                                count = matchingMedia.size,
                                actionLabel = "Open All",
                                onAction = { onOpenAlbum(VaultSpecialAlbums.ALL) },
                            )
                        }
                        items(
                            items = matchingMedia,
                            key = { "search-media-${it.id}" },
                            span = { GridItemSpan(2) },
                        ) { item ->
                            HomeMediaTile(
                                item = item,
                                viewModel = viewModel,
                                onClick = { onOpenViewer(VaultSpecialAlbums.ALL, item.id) },
                            )
                        }
                    }
                }
            } else {
                // Quick Glass Filter Pills row
                item(span = { GridItemSpan(6) }) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(vertical = 2.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        GlassFilterPill(
                            label = "Albums",
                            count = albums.size,
                            selected = activeTab == HomeFilterTab.ALBUMS,
                            onClick = { activeTab = HomeFilterTab.ALBUMS },
                        )
                        GlassFilterPill(
                            label = "All",
                            count = allItems.size,
                            selected = activeTab == HomeFilterTab.ALL,
                            onClick = { activeTab = HomeFilterTab.ALL },
                        )
                        GlassFilterPill(
                            label = "Favorites",
                            count = favoriteItems.size,
                            selected = activeTab == HomeFilterTab.FAVORITES,
                            onClick = { activeTab = HomeFilterTab.FAVORITES },
                        )
                        GlassFilterPill(
                            label = "Videos",
                            count = videoItems.size,
                            selected = activeTab == HomeFilterTab.VIDEOS,
                            onClick = { activeTab = HomeFilterTab.VIDEOS },
                        )
                    }
                }

                when (activeTab) {
                    HomeFilterTab.ALBUMS -> {
                        if (recentItems.isNotEmpty()) {
                            item(span = { GridItemSpan(6) }) {
                                RecentlyHiddenStrip(
                                    items = recentItems,
                                    viewModel = viewModel,
                                    onItemClick = { item ->
                                        onOpenViewer(VaultSpecialAlbums.ALL, item.id)
                                    },
                                    onSeeAll = { activeTab = HomeFilterTab.ALL },
                                )
                            }
                        }

                        if (albums.isEmpty()) {
                            item(span = { GridItemSpan(6) }) {
                                EmptyVaultPlaceholder(
                                    onCreateAlbum = { showNewAlbumDialog = true },
                                    onHideFromDevice = onOpenImporter,
                                )
                            }
                        } else {
                            if (recentItems.isNotEmpty()) {
                                item(span = { GridItemSpan(6) }) {
                                    HomeSectionHeader(
                                        label = "ALBUMS",
                                        count = albums.size,
                                    )
                                }
                            }
                            items(
                                items = albums,
                                key = { "album-${it.id}" },
                                span = { GridItemSpan(3) },
                            ) { album ->
                                val albumItems = itemsByAlbum[album.id].orEmpty()
                                val coverId = album.coverMediaId ?: albumItems.firstOrNull()?.id
                                val albumBytes = remember(albumItems) {
                                    albumItems.sumOf { it.plaintextSizeBytes }
                                }
                                AlbumGlassCard(
                                    album = album,
                                    itemCount = albumItems.size,
                                    sizeBytes = albumBytes,
                                    coverMediaId = coverId,
                                    viewModel = viewModel,
                                    onClick = { onOpenAlbum(album.id) },
                                    onLongClick = { quickActionAlbum = album },
                                )
                            }
                        }
                    }

                    HomeFilterTab.ALL -> {
                        if (sortedAllItems.isEmpty()) {
                            item(span = { GridItemSpan(6) }) {
                                InlineEmptyCard(
                                    icon = Icons.Rounded.PhotoLibrary,
                                    title = "No encrypted media",
                                    subtitle = "Hide photos or videos from your device to view them here.",
                                )
                            }
                        } else {
                            item(span = { GridItemSpan(6) }) {
                                HomeSectionHeader(
                                    label = "ALL MEDIA",
                                    count = sortedAllItems.size,
                                    actionLabel = "Full view",
                                    onAction = { onOpenAlbum(VaultSpecialAlbums.ALL) },
                                )
                            }
                            items(
                                items = sortedAllItems,
                                key = { "all-${it.id}" },
                                span = { GridItemSpan(2) },
                            ) { item ->
                                HomeMediaTile(
                                    item = item,
                                    viewModel = viewModel,
                                    onClick = { onOpenViewer(VaultSpecialAlbums.ALL, item.id) },
                                )
                            }
                        }
                    }

                    HomeFilterTab.FAVORITES -> {
                        if (favoriteItems.isEmpty()) {
                            item(span = { GridItemSpan(6) }) {
                                InlineEmptyCard(
                                    icon = Icons.Rounded.Star,
                                    title = "No favorites yet",
                                    subtitle = "Star any hidden photo or video to pin it here for instant access.",
                                )
                            }
                        } else {
                            item(span = { GridItemSpan(6) }) {
                                HomeSectionHeader(
                                    label = "FAVORITES",
                                    count = favoriteItems.size,
                                    actionLabel = "Full view",
                                    onAction = { onOpenAlbum(VaultSpecialAlbums.FAVORITES) },
                                )
                            }
                            items(
                                items = favoriteItems,
                                key = { "fav-${it.id}" },
                                span = { GridItemSpan(2) },
                            ) { item ->
                                HomeMediaTile(
                                    item = item,
                                    viewModel = viewModel,
                                    onClick = { onOpenViewer(VaultSpecialAlbums.FAVORITES, item.id) },
                                )
                            }
                        }
                    }

                    HomeFilterTab.VIDEOS -> {
                        if (videoItems.isEmpty()) {
                            item(span = { GridItemSpan(6) }) {
                                InlineEmptyCard(
                                    icon = Icons.Rounded.Videocam,
                                    title = "No videos hidden",
                                    subtitle = "Encrypted videos with chunked AES-256-GCM playback appear here.",
                                )
                            }
                        } else {
                            item(span = { GridItemSpan(6) }) {
                                HomeSectionHeader(
                                    label = "VIDEOS",
                                    count = videoItems.size,
                                    actionLabel = "Full view",
                                    onAction = { onOpenAlbum(VaultSpecialAlbums.VIDEOS) },
                                )
                            }
                            items(
                                items = videoItems,
                                key = { "vid-${it.id}" },
                                span = { GridItemSpan(2) },
                            ) { item ->
                                HomeMediaTile(
                                    item = item,
                                    viewModel = viewModel,
                                    onClick = { onOpenViewer(VaultSpecialAlbums.VIDEOS, item.id) },
                                )
                            }
                        }
                    }
                }
            }
        }

        // Floating Liquid Glass Bottom Dock
        GlassBottomDock(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier
                    .height(42.dp)
                    .liquidGlass(
                        shape = RoundedCornerShape(999.dp),
                        fillColor = VaultColors.GlassFillElevated,
                        borderWidth = 0.8.dp,
                    )
                    .clickable { showNewAlbumDialog = true }
                    .padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Add,
                    contentDescription = null,
                    tint = VaultColors.TextPrimary,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "Album",
                    style = VaultTextStyles.TabularMeta.copy(fontWeight = FontWeight.SemiBold),
                    color = VaultColors.TextPrimary,
                )
            }

            Row(
                modifier = Modifier
                    .height(42.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(VaultColors.Primary)
                    .clickable(onClick = onOpenImporter)
                    .padding(horizontal = 20.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = Icons.Rounded.AddPhotoAlternate,
                    contentDescription = null,
                    tint = VaultColors.OnPrimary,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "Hide",
                    style = VaultTextStyles.TabularMeta.copy(fontWeight = FontWeight.SemiBold),
                    color = VaultColors.OnPrimary,
                )
            }

            GlassIconButton(
                onClick = onOpenSettings,
                size = 42.dp,
                fillColor = VaultColors.GlassFill,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Settings,
                    contentDescription = "Settings",
                    modifier = Modifier.size(19.dp),
                )
            }
        }
    }

    if (showNewAlbumDialog) {
        AlbumNameDialog(
            title = "New album",
            confirmLabel = "Create",
            onConfirm = { name ->
                showNewAlbumDialog = false
                viewModel.createAlbum(name)
            },
            onDismiss = { showNewAlbumDialog = false },
        )
    }

    quickActionAlbum?.let { target ->
        val targetItems = itemsByAlbum[target.id].orEmpty()
        val targetBytes = targetItems.sumOf { it.plaintextSizeBytes }
        AlbumQuickActionsDialog(
            album = target,
            itemCount = targetItems.size,
            sizeBytes = targetBytes,
            onOpen = {
                quickActionAlbum = null
                onOpenAlbum(target.id)
            },
            onRename = {
                quickActionAlbum = null
                renameTargetAlbum = target
            },
            onDelete = {
                quickActionAlbum = null
                deleteTargetAlbum = target
            },
            onDismiss = { quickActionAlbum = null },
        )
    }

    renameTargetAlbum?.let { target ->
        AlbumNameDialog(
            title = "Rename album",
            confirmLabel = "Save",
            initialName = target.name,
            onConfirm = { newName ->
                renameTargetAlbum = null
                viewModel.renameAlbum(target.id, newName)
            },
            onDismiss = { renameTargetAlbum = null },
        )
    }

    deleteTargetAlbum?.let { target ->
        val targetItems = itemsByAlbum[target.id].orEmpty()
        val otherAlbums = albums.filter { it.id != target.id }
        DeleteAlbumDialog(
            albumName = target.name,
            itemCount = targetItems.size,
            otherAlbums = otherAlbums,
            onMoveAndDelete = { destinationId ->
                deleteTargetAlbum = null
                viewModel.deleteAlbum(target.id, moveItemsToAlbumId = destinationId)
            },
            onDeleteAll = {
                deleteTargetAlbum = null
                viewModel.deleteAlbum(target.id, moveItemsToAlbumId = null)
            },
            onDismiss = { deleteTargetAlbum = null },
        )
    }
}

@Composable
private fun HomeHeader(
    onLock: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "Album Vault",
                style = MaterialTheme.typography.headlineMedium,
                color = VaultColors.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(modifier = Modifier.height(6.dp))
            GlassStatusPill(
                label = "OFFLINE",
                dotColor = VaultColors.Verified,
            )
        }
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            GlassIconButton(
                onClick = onLock,
                size = 44.dp,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Lock,
                    contentDescription = "Lock vault",
                    modifier = Modifier.size(19.dp),
                )
            }
            GlassIconButton(
                onClick = onOpenSettings,
                size = 44.dp,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Settings,
                    contentDescription = "Settings",
                    modifier = Modifier.size(19.dp),
                )
            }
        }
    }
}

@Composable
private fun VaultOverviewStrip(
    itemCount: Int,
    totalBytes: Long,
    albumCount: Int,
    photoCount: Int,
    videoCount: Int,
    favoriteCount: Int,
) {
    val photoRatio = if (itemCount > 0) photoCount.toFloat() / itemCount.toFloat() else 0f
    val videoRatio = if (itemCount > 0) videoCount.toFloat() / itemCount.toFloat() else 0f

    GlassCard(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OverviewMetric(
                    label = "ITEMS",
                    value = itemCount.toString(),
                    modifier = Modifier.weight(1f),
                )
                Box(
                    modifier = Modifier
                        .width(1.dp)
                        .height(30.dp)
                        .background(VaultColors.GlassBorderMid),
                )
                OverviewMetric(
                    label = "ENCRYPTED",
                    value = formatVaultBytes(totalBytes),
                    modifier = Modifier.weight(1.25f),
                )
                Box(
                    modifier = Modifier
                        .width(1.dp)
                        .height(30.dp)
                        .background(VaultColors.GlassBorderMid),
                )
                OverviewMetric(
                    label = "ALBUMS",
                    value = albumCount.toString(),
                    modifier = Modifier.weight(1f),
                )
            }

            // Thin monochrome Photo / Video ratio bar
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(VaultColors.GlassFillElevated),
                ) {
                    if (photoRatio > 0f) {
                        Box(
                            modifier = Modifier
                                .weight(photoRatio)
                                .fillMaxHeight()
                                .background(VaultColors.Primary),
                        )
                    }
                    if (videoRatio > 0f) {
                        Box(
                            modifier = Modifier
                                .weight(videoRatio)
                                .fillMaxHeight()
                                .background(VaultColors.TextSecondary.copy(alpha = 0.45f)),
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "$photoCount PHOTOS · $videoCount VIDEOS",
                        style = VaultTextStyles.MonoAudit,
                        color = VaultColors.TextTertiary,
                    )
                    if (favoriteCount > 0) {
                        Text(
                            text = "$favoriteCount STARRED",
                            style = VaultTextStyles.MonoAudit,
                            color = VaultColors.Favorite.copy(alpha = 0.9f),
                        )
                    } else {
                        Text(
                            text = "AES-256-GCM",
                            style = VaultTextStyles.MonoAudit,
                            color = VaultColors.TextTertiary,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun OverviewMetric(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.padding(horizontal = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = label,
            style = VaultTextStyles.GlassBadge,
            color = VaultColors.TextTertiary,
            maxLines = 1,
        )
        Spacer(modifier = Modifier.height(3.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.titleLarge.copy(
                fontFeatureSettings = "tnum",
            ),
            color = VaultColors.TextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun GlassSearchBar(
    query: String,
    onQueryChange: (String) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(46.dp)
            .liquidGlass(
                shape = RoundedCornerShape(999.dp),
                fillColor = VaultColors.GlassFill,
                sheenTopColor = Color.White.copy(alpha = 0.10f),
                borderWidth = 0.85.dp,
            )
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = Icons.Rounded.Search,
            contentDescription = "Search vault",
            tint = VaultColors.TextTertiary,
            modifier = Modifier.size(18.dp),
        )
        Spacer(modifier = Modifier.width(10.dp))
        Box(modifier = Modifier.weight(1f)) {
            if (query.isEmpty()) {
                Text(
                    text = "Search albums or media…",
                    style = MaterialTheme.typography.bodyMedium,
                    color = VaultColors.TextTertiary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            BasicTextField(
                value = query,
                onValueChange = onQueryChange,
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyMedium.copy(
                    color = VaultColors.TextPrimary,
                ),
                cursorBrush = SolidColor(VaultColors.Primary),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (query.isNotEmpty()) {
            Spacer(modifier = Modifier.width(6.dp))
            Box(
                modifier = Modifier
                    .size(24.dp)
                    .clip(CircleShape)
                    .background(VaultColors.GlassFillElevated)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = { onQueryChange("") },
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = "Clear search",
                    tint = VaultColors.TextSecondary,
                    modifier = Modifier.size(14.dp),
                )
            }
        }
    }
}

@Composable
private fun PendingDeleteBanner(
    count: Int,
    onRemoveOriginals: () -> Unit,
    onDismiss: () -> Unit,
) {
    val noun = if (count == 1) "1 original is" else "$count originals are"
    GlassCard(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        elevated = true,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(VaultColors.Warning),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "ORIGINALS STILL IN GALLERY",
                    style = VaultTextStyles.GlassBadge,
                    color = VaultColors.Warning,
                )
            }
            Text(
                text = "Encrypted copies are safe. $noun still visible outside the vault.",
                style = MaterialTheme.typography.bodyMedium,
                color = VaultColors.TextSecondary,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    modifier = Modifier
                        .height(34.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .clickable(onClick = onDismiss)
                        .padding(horizontal = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Dismiss",
                        style = VaultTextStyles.TabularMeta,
                        color = VaultColors.TextSecondary,
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Row(
                    modifier = Modifier
                        .height(34.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(VaultColors.WarningContainer)
                        .border(0.8.dp, VaultColors.Warning.copy(alpha = 0.45f), RoundedCornerShape(999.dp))
                        .clickable(onClick = onRemoveOriginals)
                        .padding(horizontal = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Remove",
                        style = VaultTextStyles.TabularMeta.copy(fontWeight = FontWeight.SemiBold),
                        color = VaultColors.Warning,
                    )
                }
            }
        }
    }
}

@Composable
private fun HomeSectionHeader(
    label: String,
    count: Int,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 6.dp, start = 2.dp, end = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = "$label · $count",
            style = VaultTextStyles.GlassBadge,
            color = VaultColors.TextTertiary,
        )
        if (actionLabel != null && onAction != null) {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .clickable(onClick = onAction)
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = actionLabel,
                    style = VaultTextStyles.TabularMeta,
                    color = VaultColors.TextSecondary,
                )
                Spacer(modifier = Modifier.width(4.dp))
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                    contentDescription = null,
                    tint = VaultColors.TextSecondary,
                    modifier = Modifier.size(13.dp),
                )
            }
        }
    }
}

@Composable
private fun RecentlyHiddenStrip(
    items: List<VaultMediaItem>,
    viewModel: VaultViewModel,
    onItemClick: (VaultMediaItem) -> Unit,
    onSeeAll: () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        HomeSectionHeader(
            label = "RECENT",
            count = items.size,
            actionLabel = "See all",
            onAction = onSeeAll,
        )
        LazyRow(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            rowItems(
                items = items,
                key = { "recent-${it.id}" },
            ) { item ->
                RecentMediaTile(
                    item = item,
                    viewModel = viewModel,
                    onClick = { onItemClick(item) },
                )
            }
        }
    }
}

@Composable
private fun RecentMediaTile(
    item: VaultMediaItem,
    viewModel: VaultViewModel,
    onClick: () -> Unit,
) {
    val bitmap by produceState<Bitmap?>(initialValue = null, key1 = item.id) {
        value = viewModel.loadThumbnail(item.id)
    }

    Box(
        modifier = Modifier
            .size(72.dp)
            .liquidGlass(
                shape = RoundedCornerShape(14.dp),
                fillColor = VaultColors.SurfaceContainer,
                borderWidth = 0.75.dp,
            )
            .clickable(onClick = onClick),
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
                imageVector = if (item.type == MediaType.VIDEO) Icons.Rounded.PlayArrow else Icons.Rounded.PhotoLibrary,
                contentDescription = null,
                tint = VaultColors.TextTertiary,
                modifier = Modifier
                    .size(20.dp)
                    .align(Alignment.Center),
            )
        }

        if (item.isFavorite) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(4.dp)
                    .size(16.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.62f))
                    .border(0.5.dp, Color.White.copy(alpha = 0.14f), CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Star,
                    contentDescription = "Favorite",
                    tint = VaultColors.Favorite,
                    modifier = Modifier.size(10.dp),
                )
            }
        }

        if (item.type == MediaType.VIDEO) {
            Row(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(4.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(Color.Black.copy(alpha = 0.72f))
                    .border(0.5.dp, Color.White.copy(alpha = 0.18f), RoundedCornerShape(999.dp))
                    .padding(
                        horizontal = if (item.durationMs > 0L) 5.dp else 3.dp,
                        vertical = 2.dp,
                    ),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = Icons.Rounded.PlayArrow,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(8.dp),
                )
                if (item.durationMs > 0L) {
                    Spacer(modifier = Modifier.width(1.5.dp))
                    Text(
                        text = formatDurationBadge(item.durationMs),
                        style = VaultTextStyles.GlassBadge.copy(
                            fontSize = 8.5.sp,
                            lineHeight = 10.sp,
                            letterSpacing = 0.1.sp,
                        ),
                        color = Color.White,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

@Composable
private fun AlbumQuickActionsDialog(
    album: VaultAlbum,
    itemCount: Int,
    sizeBytes: Long,
    onOpen: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit,
) {
    val countLabel = if (itemCount == 1) "1 item" else "$itemCount items"
    val metaLine = if (sizeBytes > 0L) "$countLabel · ${formatVaultBytes(sizeBytes)}" else countLabel

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp)
                .widthIn(max = 380.dp)
                .liquidGlass(
                    shape = RoundedCornerShape(26.dp),
                    fillColor = VaultColors.GlassFillDark,
                    sheenTopColor = Color.White.copy(alpha = 0.14f),
                    borderWidth = 1.dp,
                    borderBrush = glassBorderBrush(
                        bright = Color.White.copy(alpha = 0.28f),
                        mid = Color.White.copy(alpha = 0.12f),
                        dim = Color.White.copy(alpha = 0.06f),
                    ),
                )
                .padding(vertical = 18.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = album.name,
                        style = MaterialTheme.typography.titleLarge,
                        color = VaultColors.TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = metaLine,
                        style = VaultTextStyles.MonoAudit,
                        color = VaultColors.TextTertiary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                GlassIconButton(
                    onClick = onDismiss,
                    size = 34.dp,
                    fillColor = VaultColors.GlassFill,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Close",
                        modifier = Modifier.size(16.dp),
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))
            HorizontalDivider(
                color = VaultColors.GlassBorderDim,
                thickness = 0.8.dp,
                modifier = Modifier.padding(horizontal = 20.dp),
            )
            Spacer(modifier = Modifier.height(8.dp))

            QuickActionRow(
                icon = Icons.Rounded.FolderOpen,
                label = "Open",
                subtitle = "View photos and videos inside",
                tint = VaultColors.TextPrimary,
                onClick = onOpen,
            )
            QuickActionRow(
                icon = Icons.Rounded.Edit,
                label = "Rename",
                subtitle = "Update album display name",
                tint = VaultColors.TextPrimary,
                onClick = onRename,
            )
            QuickActionRow(
                icon = Icons.Rounded.DeleteOutline,
                label = "Delete",
                subtitle = if (itemCount == 0) "Remove empty album" else "Move or delete $countLabel",
                tint = VaultColors.Error,
                onClick = onDelete,
            )
        }
    }
}

@Composable
private fun QuickActionRow(
    icon: ImageVector,
    label: String,
    subtitle: String,
    tint: Color,
    onClick: () -> Unit,
) {
    val isDestructive = tint == VaultColors.Error
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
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
                            bright = VaultColors.Error.copy(alpha = 0.4f),
                            mid = VaultColors.Error.copy(alpha = 0.2f),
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
        Spacer(modifier = Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                color = tint,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = VaultColors.TextSecondary,
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun AlbumGlassCard(
    album: VaultAlbum,
    itemCount: Int,
    sizeBytes: Long,
    coverMediaId: String?,
    viewModel: VaultViewModel,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    val bitmap by produceState<Bitmap?>(initialValue = null, key1 = coverMediaId) {
        value = if (coverMediaId != null) viewModel.loadThumbnail(coverMediaId) else null
    }
    val haptic = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.968f else 1f,
        animationSpec = spring(dampingRatio = 0.65f, stiffness = Spring.StiffnessMediumLow),
        label = "albumCardScale",
    )

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(0.95f)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .liquidGlass(
                shape = RoundedCornerShape(22.dp),
                fillColor = if (pressed) VaultColors.GlassFillPressed else VaultColors.GlassFill,
            )
            .combinedClickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
                onLongClickLabel = "Album options",
                onLongClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onLongClick()
                },
            ),
    ) {
        val bmp = bitmap
        if (bmp != null) {
            Image(
                bitmap = bmp.asImageBitmap(),
                contentDescription = album.name,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(VaultColors.SurfaceContainer),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .liquidGlass(shape = CircleShape, fillColor = VaultColors.GlassFillElevated),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PhotoLibrary,
                        contentDescription = null,
                        tint = VaultColors.TextTertiary,
                        modifier = Modifier.size(22.dp),
                    )
                }
            }
        }

        // Subtle dark bottom scrim for crisp typography over cover images
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.55f)
                .align(Alignment.BottomCenter)
                .background(
                    Brush.verticalGradient(
                        0f to Color.Transparent,
                        0.5f to Color.Black.copy(alpha = 0.45f),
                        1f to Color.Black.copy(alpha = 0.86f),
                    ),
                ),
        )

        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .padding(horizontal = 13.dp, vertical = 12.dp),
        ) {
            Text(
                text = album.name,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                color = VaultColors.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(modifier = Modifier.height(2.dp))
            val countLabel = if (itemCount == 1) "1 item" else "$itemCount items"
            Text(
                text = if (sizeBytes > 0L) "$countLabel · ${formatVaultBytes(sizeBytes)}" else countLabel,
                style = VaultTextStyles.TabularMeta,
                color = VaultColors.TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun HomeMediaTile(
    item: VaultMediaItem,
    viewModel: VaultViewModel,
    onClick: () -> Unit,
) {
    val bitmap by produceState<Bitmap?>(initialValue = null, key1 = item.id) {
        value = viewModel.loadThumbnail(item.id)
    }

    Box(
        modifier = Modifier
            .aspectRatio(1f)
            .clip(RoundedCornerShape(12.dp))
            .background(VaultColors.SurfaceContainer)
            .border(0.6.dp, VaultColors.GlassBorderDim, RoundedCornerShape(12.dp))
            .clickable(onClick = onClick),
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
                imageVector = if (item.type == MediaType.VIDEO) Icons.Rounded.PlayArrow else Icons.Rounded.PhotoLibrary,
                contentDescription = null,
                tint = VaultColors.TextTertiary,
                modifier = Modifier
                    .size(22.dp)
                    .align(Alignment.Center),
            )
        }

        if (item.isFavorite) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(6.dp)
                    .size(20.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.58f)),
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
                    text = formatDurationBadge(item.durationMs),
                    style = VaultTextStyles.GlassBadge.copy(letterSpacing = 0.2.sp),
                    color = Color.White,
                )
            }
        }
    }
}

@Composable
private fun EmptyVaultPlaceholder(
    onCreateAlbum: () -> Unit,
    onHideFromDevice: () -> Unit,
) {
    GlassCard(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 12.dp),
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
                    .size(62.dp)
                    .liquidGlass(shape = CircleShape, fillColor = VaultColors.GlassFillElevated),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Lock,
                    contentDescription = null,
                    tint = VaultColors.TextPrimary,
                    modifier = Modifier.size(26.dp),
                )
            }
            Spacer(modifier = Modifier.height(18.dp))
            Text(
                text = "Your vault is sealed",
                style = MaterialTheme.typography.titleLarge,
                color = VaultColors.TextPrimary,
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "Encrypt albums, photos, and videos locally with AES-256-GCM. Zero network permissions.",
                style = MaterialTheme.typography.bodyMedium,
                color = VaultColors.TextSecondary,
                textAlign = TextAlign.Center,
            )
            Spacer(modifier = Modifier.height(VaultSpacing.Lg))
            VercelPrimaryButton(
                text = "Hide First Album",
                onClick = onHideFromDevice,
                modifier = Modifier.fillMaxWidth(),
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Rounded.AddPhotoAlternate,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                },
            )
            Spacer(modifier = Modifier.height(10.dp))
            GlassSecondaryButton(
                text = "Create Empty Album",
                onClick = onCreateAlbum,
                modifier = Modifier.fillMaxWidth(),
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Rounded.CreateNewFolder,
                        contentDescription = null,
                        modifier = Modifier.size(17.dp),
                    )
                },
            )
        }
    }
}

@Composable
private fun InlineEmptyCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
) {
    GlassCard(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp),
        shape = RoundedCornerShape(24.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = VaultSpacing.Lg, vertical = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .liquidGlass(shape = CircleShape, fillColor = VaultColors.GlassFillElevated),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = VaultColors.TextSecondary,
                    modifier = Modifier.size(22.dp),
                )
            }
            Spacer(modifier = Modifier.height(14.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = VaultColors.TextPrimary,
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = VaultColors.TextSecondary,
                textAlign = TextAlign.Center,
            )
        }
    }
}
