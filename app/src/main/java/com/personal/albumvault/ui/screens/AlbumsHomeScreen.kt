package com.personal.albumvault.ui.screens

import android.graphics.Bitmap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.personal.albumvault.core.model.PendingDeleteEntry
import com.personal.albumvault.core.model.VaultAlbum
import com.personal.albumvault.ui.VaultViewModel
import com.personal.albumvault.ui.components.AlbumNameDialog
import com.personal.albumvault.ui.theme.VaultColors
import com.personal.albumvault.ui.theme.VaultSpacing

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AlbumsHomeScreen(
    viewModel: VaultViewModel,
    onOpenAlbum: (String) -> Unit,
    onOpenImporter: () -> Unit,
    onOpenSettings: () -> Unit,
    onLock: () -> Unit,
    onLaunchDeleteRequest: (List<PendingDeleteEntry>) -> Unit,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val albums = uiState.index.albums
    val itemsByAlbum = remember(uiState.index.items) {
        uiState.index.items.groupBy { it.albumId }
    }
    var showFabMenu by remember { mutableStateOf(false) }
    var showNewAlbumDialog by remember { mutableStateOf(false) }

    Scaffold(
        containerColor = VaultColors.Background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = VaultColors.Background,
                    titleContentColor = VaultColors.TextPrimary,
                    actionIconContentColor = VaultColors.TextSecondary,
                ),
                title = {
                    Column {
                        Text(
                            text = "Album Vault",
                            style = MaterialTheme.typography.titleLarge,
                        )
                        Text(
                            text = "Offline encrypted",
                            style = MaterialTheme.typography.bodySmall,
                            color = VaultColors.Verified,
                        )
                    }
                },
                actions = {
                    IconButton(onClick = onLock) {
                        Icon(
                            imageVector = Icons.Rounded.Lock,
                            contentDescription = "Lock vault",
                        )
                    }
                    IconButton(onClick = onOpenSettings) {
                        Icon(
                            imageVector = Icons.Rounded.Settings,
                            contentDescription = "Settings",
                        )
                    }
                },
            )
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = { showFabMenu = true },
                containerColor = VaultColors.Primary,
                contentColor = VaultColors.OnPrimary,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Add,
                    contentDescription = "Add album or hide media",
                )
            }
        },
    ) { innerPadding ->
        LazyVerticalGrid(
            columns = GridCells.Fixed(2),
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(
                start = VaultSpacing.Md,
                end = VaultSpacing.Md,
                top = VaultSpacing.Sm,
                bottom = 96.dp,
            ),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (uiState.pendingDeletes.isNotEmpty()) {
                item(span = { GridItemSpan(2) }) {
                    PendingDeleteBanner(
                        count = uiState.pendingDeletes.size,
                        onRemoveOriginals = { onLaunchDeleteRequest(uiState.pendingDeletes) },
                        onDismiss = { viewModel.dismissAllPendingDeletes() },
                    )
                }
            }

            if (albums.isEmpty()) {
                item(span = { GridItemSpan(2) }) {
                    EmptyVaultPlaceholder(
                        onCreateAlbum = { showNewAlbumDialog = true },
                        onHideFromDevice = onOpenImporter,
                    )
                }
            } else {
                items(albums, key = { it.id }) { album ->
                    val albumItems = itemsByAlbum[album.id].orEmpty()
                    val coverId = album.coverMediaId ?: albumItems.firstOrNull()?.id
                    AlbumGridCard(
                        album = album,
                        itemCount = albumItems.size,
                        coverMediaId = coverId,
                        viewModel = viewModel,
                        onClick = { onOpenAlbum(album.id) },
                    )
                }
            }
        }
    }

    if (showFabMenu) {
        AlertDialog(
            onDismissRequest = { showFabMenu = false },
            containerColor = VaultColors.SurfaceContainer,
            title = { Text("Add to Vault") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .clickable {
                                showFabMenu = false
                                showNewAlbumDialog = true
                            },
                        color = VaultColors.SurfaceContainerHigh,
                        shape = RoundedCornerShape(14.dp),
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.CreateNewFolder,
                                contentDescription = null,
                                tint = VaultColors.Primary,
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Column {
                                Text("New album", style = MaterialTheme.typography.titleSmall)
                                Text(
                                    "Organize hidden photos & videos",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = VaultColors.TextSecondary,
                                )
                            }
                        }
                    }
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .clickable {
                                showFabMenu = false
                                onOpenImporter()
                            },
                        color = VaultColors.SurfaceContainerHigh,
                        shape = RoundedCornerShape(14.dp),
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.AddPhotoAlternate,
                                contentDescription = null,
                                tint = VaultColors.Secondary,
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Column {
                                Text("Hide from device", style = MaterialTheme.typography.titleSmall)
                                Text(
                                    "Encrypt & import albums or media",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = VaultColors.TextSecondary,
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { showFabMenu = false }) {
                    Text("Close")
                }
            },
        )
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
}

@Composable
private fun PendingDeleteBanner(
    count: Int,
    onRemoveOriginals: () -> Unit,
    onDismiss: () -> Unit,
) {
    val noun = if (count == 1) "1 original is" else "$count originals are"
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = VaultColors.WarningContainer,
        border = BorderStroke(1.dp, VaultColors.Warning.copy(alpha = 0.45f)),
    ) {
        Column(
            modifier = Modifier.padding(VaultSpacing.Md),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(verticalAlignment = Alignment.Top) {
                Icon(
                    imageVector = Icons.Rounded.DeleteOutline,
                    contentDescription = null,
                    tint = VaultColors.Warning,
                    modifier = Modifier.size(20.dp),
                )
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = "Hidden copies saved. $noun still in your Gallery.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = VaultColors.TextPrimary,
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
            ) {
                TextButton(onClick = onDismiss) {
                    Text("Dismiss", color = VaultColors.TextSecondary)
                }
                Spacer(modifier = Modifier.width(6.dp))
                Button(
                    colors = ButtonDefaults.buttonColors(
                        containerColor = VaultColors.Warning,
                        contentColor = VaultColors.Background,
                    ),
                    onClick = onRemoveOriginals,
                ) {
                    Text("Remove originals now")
                }
            }
        }
    }
}

@Composable
private fun AlbumGridCard(
    album: VaultAlbum,
    itemCount: Int,
    coverMediaId: String?,
    viewModel: VaultViewModel,
    onClick: () -> Unit,
) {
    val bitmap by produceState<Bitmap?>(initialValue = null, key1 = coverMediaId) {
        value = if (coverMediaId != null) viewModel.loadThumbnail(coverMediaId) else null
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(18.dp),
        color = VaultColors.SurfaceContainer,
        border = BorderStroke(1.dp, VaultColors.OutlineVariant),
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1.1f)
                    .background(VaultColors.SurfaceContainerHigh),
                contentAlignment = Alignment.Center,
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
                    Icon(
                        imageVector = Icons.Rounded.PhotoLibrary,
                        contentDescription = null,
                        tint = VaultColors.TextSecondary.copy(alpha = 0.55f),
                        modifier = Modifier.size(36.dp),
                    )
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
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = if (itemCount == 1) "1 item" else "$itemCount items",
                    style = MaterialTheme.typography.bodySmall,
                    color = VaultColors.TextSecondary,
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
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 48.dp),
        shape = RoundedCornerShape(22.dp),
        color = VaultColors.SurfaceContainer,
        border = BorderStroke(1.dp, VaultColors.OutlineVariant),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = VaultSpacing.Lg, vertical = VaultSpacing.Xl),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Icon(
                imageVector = Icons.Rounded.PhotoLibrary,
                contentDescription = null,
                tint = VaultColors.Primary,
                modifier = Modifier.size(44.dp),
            )
            Spacer(modifier = Modifier.height(VaultSpacing.Md))
            Text(
                text = "Your vault is empty",
                style = MaterialTheme.typography.titleLarge,
                color = VaultColors.TextPrimary,
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "Create an album or hide photos and videos directly from your device.",
                style = MaterialTheme.typography.bodyMedium,
                color = VaultColors.TextSecondary,
                textAlign = TextAlign.Center,
            )
            Spacer(modifier = Modifier.height(VaultSpacing.Lg))
            Button(
                modifier = Modifier.fillMaxWidth(),
                onClick = onHideFromDevice,
            ) {
                Icon(Icons.Rounded.AddPhotoAlternate, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("Hide from device")
            }
            Spacer(modifier = Modifier.height(8.dp))
            OutlinedButton(
                modifier = Modifier.fillMaxWidth(),
                onClick = onCreateAlbum,
            ) {
                Icon(Icons.Rounded.CreateNewFolder, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("New album")
            }
        }
    }
}
