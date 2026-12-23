package com.personal.albumvault.ui.screens

import android.graphics.Bitmap
import android.net.Uri
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.DriveFileMove
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material.icons.rounded.BrokenImage
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.personal.albumvault.core.model.MediaType
import com.personal.albumvault.core.model.VaultMediaItem
import com.personal.albumvault.media.EncryptedChunkDataSource
import com.personal.albumvault.ui.ScreenState
import com.personal.albumvault.ui.VaultViewModel
import com.personal.albumvault.ui.components.ConfirmDeleteMediaDialog
import com.personal.albumvault.ui.components.GlassBottomDock
import com.personal.albumvault.ui.components.GlassIconButton
import com.personal.albumvault.ui.components.GlassSecondaryButton
import com.personal.albumvault.ui.components.GlassStatusPill
import com.personal.albumvault.ui.components.MoveToAlbumDialog
import com.personal.albumvault.ui.components.UnhideChoiceDialog
import com.personal.albumvault.ui.components.VercelPrimaryButton
import com.personal.albumvault.ui.components.formatDurationBadge
import com.personal.albumvault.ui.components.formatVaultBytes
import com.personal.albumvault.ui.components.glassBorderBrush
import com.personal.albumvault.ui.components.liquidGlass
import com.personal.albumvault.ui.navigation.VaultSpecialAlbums
import com.personal.albumvault.ui.theme.VaultColors
import com.personal.albumvault.ui.theme.VaultTextStyles
import kotlinx.coroutines.delay
import java.io.IOException
import java.text.DateFormat
import java.util.Date
import kotlin.math.abs

@kotlin.OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ViewerScreen(
    albumId: String,
    initialMediaId: String,
    viewModel: VaultViewModel,
    onBack: () -> Unit,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val items = remember(uiState.index.items, albumId) {
        val filtered = when (albumId) {
            VaultSpecialAlbums.ALL -> uiState.index.items
            VaultSpecialAlbums.FAVORITES -> uiState.index.items.filter { it.isFavorite }
            VaultSpecialAlbums.VIDEOS -> uiState.index.items.filter { it.type == MediaType.VIDEO }
            else -> uiState.index.items.filter { it.albumId == albumId }
        }
        filtered.sortedByDescending { it.createdAtMs }
    }

    var hadItems by remember { mutableStateOf(false) }
    LaunchedEffect(items.isNotEmpty()) {
        if (items.isNotEmpty()) {
            hadItems = true
        } else if (hadItems) {
            onBack()
        }
    }

    if (items.isEmpty()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(VaultColors.Background),
            contentAlignment = Alignment.Center,
        ) {
            if (!hadItems) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Text(
                        text = "No media in this view",
                        style = MaterialTheme.typography.titleMedium,
                        color = VaultColors.TextPrimary,
                    )
                    GlassSecondaryButton(
                        text = "Go back",
                        onClick = onBack,
                    )
                }
            }
        }
        return
    }

    val initialIndex = remember(initialMediaId) {
        items.indexOfFirst { it.id == initialMediaId }.coerceAtLeast(0)
    }
    val pagerState = rememberPagerState(
        initialPage = initialIndex.coerceIn(0, items.lastIndex),
        pageCount = { items.size },
    )

    LaunchedEffect(items.size) {
        if (pagerState.currentPage > items.lastIndex) {
            pagerState.scrollToPage(items.lastIndex)
        }
    }

    var chromeVisible by remember { mutableStateOf(true) }
    var isMuted by remember { mutableStateOf(false) }

    var showUnhideDialog by remember { mutableStateOf(false) }
    var showMoveDialog by remember { mutableStateOf(false) }
    var showInfoDialog by remember { mutableStateOf(false) }
    var showDeleteDialog by remember { mutableStateOf(false) }

    val safeIndex = pagerState.currentPage.coerceIn(0, items.lastIndex)
    val currentItem = items[safeIndex]
    val isUnlocked = uiState.screenState == ScreenState.UNLOCKED && viewModel.session.isUnlocked

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(VaultColors.Background),
    ) {
        HorizontalPager(
            state = pagerState,
            beyondViewportPageCount = 0,
            key = { page -> items[page].id },
            modifier = Modifier.fillMaxSize(),
        ) { page ->
            val item = items[page]
            val isPageSettled = pagerState.settledPage == page
            val isDragging = pagerState.isScrollInProgress

            if (item.type == MediaType.VIDEO) {
                VideoViewerPage(
                    item = item,
                    isActive = isPageSettled && isUnlocked,
                    isDragging = isDragging,
                    isMuted = isMuted,
                    chromeVisible = chromeVisible,
                    viewModel = viewModel,
                    onToggleChrome = { chromeVisible = !chromeVisible },
                    onToggleMute = { isMuted = !isMuted },
                )
            } else {
                PhotoViewerPage(
                    item = item,
                    isActive = isPageSettled,
                    viewModel = viewModel,
                    onToggleChrome = { chromeVisible = !chromeVisible },
                )
            }
        }

        // Top floating Liquid Glass chrome
        AnimatedVisibility(
            visible = chromeVisible,
            enter = fadeIn(tween(180)),
            exit = fadeOut(tween(160)),
            modifier = Modifier.align(Alignment.TopCenter),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(Color.Black.copy(alpha = 0.72f), Color.Transparent),
                        ),
                    )
                    .statusBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
            ) {
                GlassIconButton(
                    onClick = onBack,
                    fillColor = VaultColors.GlassFillDark,
                    modifier = Modifier.align(Alignment.CenterStart),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "Back",
                        modifier = Modifier.size(20.dp),
                    )
                }

                // Centered tabular index pill
                Box(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .liquidGlass(
                            shape = RoundedCornerShape(999.dp),
                            fillColor = VaultColors.GlassFillDark,
                            sheenTopColor = Color.White.copy(alpha = 0.14f),
                            borderWidth = 0.9.dp,
                            borderBrush = glassBorderBrush(
                                bright = Color.White.copy(alpha = 0.28f),
                                mid = Color.White.copy(alpha = 0.12f),
                                dim = Color.White.copy(alpha = 0.05f),
                            ),
                        )
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "${safeIndex + 1} / ${items.size}",
                        style = VaultTextStyles.TabularMeta.copy(fontWeight = FontWeight.SemiBold),
                        color = VaultColors.TextPrimary,
                        maxLines = 1,
                    )
                }

                // Favorite star action
                GlassIconButton(
                    onClick = { viewModel.setFavorite(setOf(currentItem.id), !currentItem.isFavorite) },
                    fillColor = VaultColors.GlassFillDark,
                    contentColor = if (currentItem.isFavorite) VaultColors.Favorite else VaultColors.TextPrimary,
                    modifier = Modifier.align(Alignment.CenterEnd),
                ) {
                    Icon(
                        imageVector = if (currentItem.isFavorite) {
                            Icons.Filled.Star
                        } else {
                            Icons.Outlined.StarBorder
                        },
                        contentDescription = if (currentItem.isFavorite) "Remove favorite" else "Favorite",
                        modifier = Modifier.size(21.dp),
                    )
                }
            }
        }

        // Bottom floating Liquid Glass dock
        AnimatedVisibility(
            visible = chromeVisible,
            enter = fadeIn(tween(180)),
            exit = fadeOut(tween(160)),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 14.dp),
        ) {
            GlassBottomDock {
                ViewerDockButton(
                    icon = Icons.Rounded.Visibility,
                    label = "Unhide",
                    onClick = { showUnhideDialog = true },
                )
                ViewerDockButton(
                    icon = Icons.AutoMirrored.Rounded.DriveFileMove,
                    label = "Move",
                    onClick = { showMoveDialog = true },
                )
                ViewerDockButton(
                    icon = Icons.Rounded.Info,
                    label = "Info",
                    onClick = { showInfoDialog = true },
                )
                ViewerDockButton(
                    icon = Icons.Rounded.DeleteOutline,
                    label = "Delete",
                    tint = VaultColors.Error,
                    onClick = { showDeleteDialog = true },
                )
            }
        }
    }

    if (showUnhideDialog) {
        val target = currentItem
        UnhideChoiceDialog(
            itemCount = 1,
            onMoveBack = {
                showUnhideDialog = false
                viewModel.unhideItems(listOf(target), removeFromVault = true)
            },
            onSaveCopy = {
                showUnhideDialog = false
                viewModel.unhideItems(listOf(target), removeFromVault = false)
            },
            onDismiss = { showUnhideDialog = false },
        )
    }

    if (showMoveDialog) {
        val targetId = currentItem.id
        MoveToAlbumDialog(
            itemCount = 1,
            albums = uiState.index.albums,
            currentAlbumId = currentItem.albumId,
            onConfirm = { destinationAlbumId ->
                showMoveDialog = false
                viewModel.moveItems(setOf(targetId), destinationAlbumId)
            },
            onDismiss = { showMoveDialog = false },
        )
    }

    if (showInfoDialog) {
        val currentAlbum = uiState.index.albums.firstOrNull { it.id == currentItem.albumId }
        val isCover = currentAlbum?.coverMediaId == currentItem.id
        MediaInfoDialog(
            item = currentItem,
            isAlbumCover = isCover,
            onSetAsCover = if (currentAlbum != null && !isCover) {
                { viewModel.setAlbumCover(currentAlbum.id, currentItem.id) }
            } else {
                null
            },
            onDismiss = { showInfoDialog = false },
        )
    }

    if (showDeleteDialog) {
        val targetId = currentItem.id
        ConfirmDeleteMediaDialog(
            itemCount = 1,
            onConfirm = {
                showDeleteDialog = false
                viewModel.deleteItems(setOf(targetId))
            },
            onDismiss = { showDeleteDialog = false },
        )
    }
}

@Composable
private fun ViewerDockButton(
    icon: ImageVector,
    label: String,
    tint: Color = VaultColors.TextPrimary,
    onClick: () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.92f else 1f,
        animationSpec = spring(dampingRatio = 0.65f, stiffness = Spring.StiffnessMedium),
        label = "dockBtnScale",
    )

    Column(
        modifier = Modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(RoundedCornerShape(999.dp))
            .background(if (pressed) VaultColors.GlassFillPressed else Color.Transparent)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
            )
            .padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = tint,
            modifier = Modifier.size(20.dp),
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = tint,
            maxLines = 1,
        )
    }
}

@Composable
private fun PhotoViewerPage(
    item: VaultMediaItem,
    isActive: Boolean,
    viewModel: VaultViewModel,
    onToggleChrome: () -> Unit,
) {
    var bitmap by remember(item.id) { mutableStateOf<Bitmap?>(null) }
    var isLoading by remember(item.id) { mutableStateOf(true) }
    var decodeFailed by remember(item.id) { mutableStateOf(false) }

    var scale by remember(item.id) { mutableFloatStateOf(1f) }
    var offset by remember(item.id) { mutableStateOf(Offset.Zero) }

    LaunchedEffect(isActive) {
        if (!isActive) {
            scale = 1f
            offset = Offset.Zero
        }
    }

    DisposableEffect(item.id) {
        onDispose {
            bitmap = null
        }
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(VaultColors.Background)
            .clipToBounds(),
        contentAlignment = Alignment.Center,
    ) {
        val maxDecodeW = constraints.maxWidth.coerceIn(720, 2560)
        val maxDecodeH = constraints.maxHeight.coerceIn(720, 2560)
        val containerW = constraints.maxWidth.toFloat().coerceAtLeast(1f)
        val containerH = constraints.maxHeight.toFloat().coerceAtLeast(1f)

        LaunchedEffect(item.id, maxDecodeW, maxDecodeH) {
            isLoading = true
            decodeFailed = false
            val loaded = viewModel.loadVaultPhoto(
                item = item,
                maxWidth = maxDecodeW,
                maxHeight = maxDecodeH,
            )
            if (loaded != null) {
                bitmap = loaded
            } else {
                decodeFailed = true
            }
            isLoading = false
        }

        // Clamp panning strictly inside the actual fitted image display rectangle
        // so zoomed photos cannot be dragged into empty black letterbox bars.
        fun clampOffset(candidate: Offset, targetScale: Float): Offset {
            if (targetScale <= 1.01f) return Offset.Zero
            val bmp = bitmap
            val (displayW, displayH) = if (bmp != null && !bmp.isRecycled && bmp.width > 0 && bmp.height > 0) {
                val bmpAspect = bmp.width.toFloat() / bmp.height.toFloat()
                val containerAspect = containerW / containerH
                if (bmpAspect > containerAspect) {
                    containerW to (containerW / bmpAspect)
                } else {
                    (containerH * bmpAspect) to containerH
                }
            } else {
                containerW to containerH
            }
            val maxX = (((displayW * targetScale) - containerW) / 2f).coerceAtLeast(0f)
            val maxY = (((displayH * targetScale) - containerH) / 2f).coerceAtLeast(0f)
            return Offset(
                x = candidate.x.coerceIn(-maxX, maxX),
                y = candidate.y.coerceIn(-maxY, maxY),
            )
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(item.id, containerW, containerH) {
                    detectTapGestures(
                        onTap = { onToggleChrome() },
                        onDoubleTap = { tapOffset ->
                            if (scale > 1.05f) {
                                scale = 1f
                                offset = Offset.Zero
                            } else {
                                val target = 2.5f
                                val center = Offset(containerW / 2f, containerH / 2f)
                                val delta = (center - tapOffset) * (target - 1f)
                                scale = target
                                offset = clampOffset(delta, target)
                            }
                        },
                    )
                }
                .pointerInput(item.id, containerW, containerH) {
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false)
                        do {
                            val event = awaitPointerEvent()
                            val pressedCount = event.changes.count { it.pressed }
                            if (pressedCount >= 2) {
                                val zoomChange = event.calculateZoom()
                                val panChange = event.calculatePan()
                                if (zoomChange != 1f || panChange != Offset.Zero) {
                                    val newScale = (scale * zoomChange).coerceIn(1f, 5f)
                                    val newOffset = if (newScale <= 1.01f) {
                                        Offset.Zero
                                    } else {
                                        clampOffset(offset + panChange, newScale)
                                    }
                                    scale = newScale
                                    offset = newOffset
                                    event.changes.forEach { change ->
                                        if (change.positionChanged()) change.consume()
                                    }
                                }
                            } else if (pressedCount == 1 && scale > 1.01f) {
                                val panChange = event.calculatePan()
                                if (panChange != Offset.Zero) {
                                    val next = clampOffset(offset + panChange, scale)
                                    if (abs(next.x - offset.x) > 0.1f || abs(next.y - offset.y) > 0.1f) {
                                        offset = next
                                        event.changes.forEach { change ->
                                            if (change.positionChanged()) change.consume()
                                        }
                                    }
                                }
                            }
                        } while (event.changes.any { it.pressed })
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
            val bmp = bitmap
            when {
                bmp != null && !bmp.isRecycled -> {
                    Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = item.originalDisplayName,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                scaleX = scale
                                scaleY = scale
                                translationX = offset.x
                                translationY = offset.y
                            },
                    )
                }

                isLoading -> {
                    CircularProgressIndicator(
                        color = VaultColors.Primary,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(30.dp),
                    )
                }

                decodeFailed -> {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.BrokenImage,
                            contentDescription = null,
                            tint = VaultColors.TextSecondary,
                            modifier = Modifier.size(40.dp),
                        )
                        Text(
                            text = "Unable to decrypt photo",
                            style = MaterialTheme.typography.bodyMedium,
                            color = VaultColors.TextSecondary,
                        )
                    }
                }
            }
        }
    }
}

@OptIn(UnstableApi::class)
@Composable
private fun VideoViewerPage(
    item: VaultMediaItem,
    isActive: Boolean,
    isDragging: Boolean,
    isMuted: Boolean,
    chromeVisible: Boolean,
    viewModel: VaultViewModel,
    onToggleChrome: () -> Unit,
    onToggleMute: () -> Unit,
) {
    var resumePositionMs by remember(item.id) { mutableLongStateOf(0L) }

    if (!isActive) {
        val thumb by produceState<Bitmap?>(initialValue = null, key1 = item.id) {
            value = viewModel.loadThumbnail(item.id)
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(VaultColors.Background)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onToggleChrome,
                ),
            contentAlignment = Alignment.Center,
        ) {
            val bmp = thumb
            if (bmp != null && !bmp.isRecycled) {
                Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = item.originalDisplayName,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize(),
                )
            }
            Box(
                modifier = Modifier
                    .size(62.dp)
                    .liquidGlass(
                        shape = CircleShape,
                        fillColor = VaultColors.GlassFillDark,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.PlayArrow,
                    contentDescription = "Play video",
                    tint = Color.White,
                    modifier = Modifier.size(32.dp),
                )
            }
        }
        return
    }

    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    var isPlaying by remember(item.id) { mutableStateOf(false) }
    var isEnded by remember(item.id) { mutableStateOf(false) }
    var isBuffering by remember(item.id) { mutableStateOf(true) }
    var playerError by remember(item.id) { mutableStateOf<String?>(null) }
    var positionMs by remember(item.id) { mutableLongStateOf(resumePositionMs) }
    var durationMs by remember(item.id) { mutableLongStateOf(item.durationMs.coerceAtLeast(0L)) }
    var isScrubbing by remember(item.id) { mutableStateOf(false) }
    var scrubPositionMs by remember(item.id) { mutableLongStateOf(resumePositionMs) }
    var wasPlayingBeforeDrag by remember(item.id) { mutableStateOf(false) }

    val exoPlayer = remember(item.id) {
        val blobFile = viewModel.repository.fileStore.blobFile(item.id)
        val dataSourceFactory = EncryptedChunkDataSource.Factory(
            file = blobFile,
            dekProvider = {
                if (!viewModel.session.isUnlocked) {
                    throw IOException("Vault is locked")
                }
                viewModel.session.withDekCopy { it.copyOf() }
            },
            fileId = item.id,
            purpose = "video",
            ownsProvidedDek = true,
        )
        val mediaSource = ProgressiveMediaSource.Factory(dataSourceFactory)
            .createMediaSource(
                MediaItem.Builder()
                    .setUri(Uri.parse("vault://${item.id}"))
                    .setMimeType(item.mimeType.ifBlank { null })
                    .build(),
            )
        ExoPlayer.Builder(context).build().apply {
            volume = if (isMuted) 0f else 1f
            setMediaSource(mediaSource)
            if (resumePositionMs > 0L) {
                seekTo(resumePositionMs)
            }
            prepare()
            playWhenReady = true
        }
    }

    LaunchedEffect(exoPlayer, isMuted) {
        exoPlayer.volume = if (isMuted) 0f else 1f
    }

    // Pause during horizontal drag nudges without tearing down ExoPlayer, so
    // aborted drags don't flash a thumbnail or rebuffer the encrypted stream.
    LaunchedEffect(exoPlayer, isDragging) {
        if (isDragging) {
            if (exoPlayer.playWhenReady || exoPlayer.isPlaying) {
                wasPlayingBeforeDrag = true
                exoPlayer.playWhenReady = false
                exoPlayer.pause()
            }
        } else if (wasPlayingBeforeDrag) {
            wasPlayingBeforeDrag = false
            if (lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED) &&
                exoPlayer.playbackState != Player.STATE_ENDED
            ) {
                exoPlayer.playWhenReady = true
                exoPlayer.play()
            }
        }
    }

    DisposableEffect(exoPlayer, lifecycleOwner) {
        val playerListener = object : Player.Listener {
            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                isBuffering = playbackState == Player.STATE_BUFFERING
                isEnded = playbackState == Player.STATE_ENDED
                if (playbackState == Player.STATE_READY) {
                    val reported = exoPlayer.duration
                    if (reported > 0L) {
                        durationMs = reported
                    }
                    playerError = null
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                isBuffering = false
                isPlaying = false
                playerError = "Unable to play encrypted video."
            }
        }
        exoPlayer.addListener(playerListener)

        val lifecycleObserver = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) {
                wasPlayingBeforeDrag = false
                exoPlayer.playWhenReady = false
                exoPlayer.pause()
            }
        }
        lifecycleOwner.lifecycle.addObserver(lifecycleObserver)

        onDispose {
            resumePositionMs = if (exoPlayer.playbackState == Player.STATE_ENDED) {
                0L
            } else {
                exoPlayer.currentPosition.coerceAtLeast(0L)
            }
            lifecycleOwner.lifecycle.removeObserver(lifecycleObserver)
            exoPlayer.removeListener(playerListener)
            exoPlayer.playWhenReady = false
            exoPlayer.stop()
            exoPlayer.release()
        }
    }

    LaunchedEffect(exoPlayer) {
        while (true) {
            if (!isScrubbing) {
                positionMs = exoPlayer.currentPosition.coerceAtLeast(0L)
                val reportedDuration = exoPlayer.duration
                if (reportedDuration > 0L) {
                    durationMs = reportedDuration
                }
            }
            delay(250L)
        }
    }

    fun togglePlayback() {
        when {
            isEnded -> {
                exoPlayer.seekTo(0L)
                exoPlayer.playWhenReady = true
            }
            isPlaying -> {
                exoPlayer.playWhenReady = false
                exoPlayer.pause()
            }
            else -> {
                exoPlayer.playWhenReady = true
                exoPlayer.play()
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(VaultColors.Background)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onToggleChrome,
            ),
        contentAlignment = Alignment.Center,
    ) {
        AndroidView(
            factory = { ctx ->
                PlayerView(ctx).apply {
                    player = exoPlayer
                    useController = false
                    resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                    layoutParams = FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT,
                    )
                }
            },
            update = { view ->
                if (view.player !== exoPlayer) {
                    view.player = exoPlayer
                }
            },
            onRelease = { view ->
                view.player = null
            },
            modifier = Modifier.fillMaxSize(),
        )

        if (isBuffering && playerError == null) {
            CircularProgressIndicator(
                color = VaultColors.Primary,
                strokeWidth = 2.dp,
                modifier = Modifier.size(32.dp),
            )
        }

        playerError?.let { msg ->
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier
                    .padding(24.dp)
                    .liquidGlass(
                        shape = RoundedCornerShape(24.dp),
                        fillColor = VaultColors.GlassFillDark,
                    )
                    .padding(22.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.BrokenImage,
                    contentDescription = null,
                    tint = VaultColors.TextSecondary,
                    modifier = Modifier.size(36.dp),
                )
                Text(
                    text = msg,
                    style = MaterialTheme.typography.bodyMedium,
                    color = VaultColors.TextSecondary,
                )
                VercelPrimaryButton(
                    text = "Retry",
                    onClick = {
                        playerError = null
                        isBuffering = true
                        exoPlayer.prepare()
                        exoPlayer.playWhenReady = true
                    },
                    modifier = Modifier.height(40.dp),
                )
            }
        }

        // Custom floating Liquid Glass video control pill cleanly above the bottom dock
        AnimatedVisibility(
            visible = chromeVisible && playerError == null,
            enter = fadeIn(tween(180)),
            exit = fadeOut(tween(160)),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(start = 16.dp, end = 16.dp, bottom = 86.dp),
        ) {
            val sliderMax = durationMs.coerceAtLeast(1L).toFloat()
            val shownPosition = if (isScrubbing) scrubPositionMs else positionMs

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .liquidGlass(
                        shape = RoundedCornerShape(24.dp),
                        fillColor = VaultColors.GlassFillDark,
                        sheenTopColor = Color.White.copy(alpha = 0.14f),
                        borderWidth = 1.dp,
                        borderBrush = glassBorderBrush(
                            bright = Color.White.copy(alpha = 0.28f),
                            mid = Color.White.copy(alpha = 0.12f),
                            dim = Color.White.copy(alpha = 0.05f),
                        ),
                    )
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    GlassIconButton(
                        onClick = { togglePlayback() },
                        size = 38.dp,
                        fillColor = VaultColors.GlassFillActive,
                    ) {
                        Icon(
                            imageVector = when {
                                isEnded -> Icons.Rounded.Replay
                                isPlaying -> Icons.Rounded.Pause
                                else -> Icons.Rounded.PlayArrow
                            },
                            contentDescription = when {
                                isEnded -> "Replay"
                                isPlaying -> "Pause"
                                else -> "Play"
                            },
                            modifier = Modifier.size(20.dp),
                        )
                    }

                    Slider(
                        value = shownPosition.coerceIn(0L, durationMs.coerceAtLeast(1L)).toFloat(),
                        onValueChange = { value ->
                            isScrubbing = true
                            scrubPositionMs = value.toLong()
                        },
                        onValueChangeFinished = {
                            exoPlayer.seekTo(scrubPositionMs)
                            positionMs = scrubPositionMs
                            isScrubbing = false
                        },
                        valueRange = 0f..sliderMax,
                        colors = SliderDefaults.colors(
                            thumbColor = VaultColors.Primary,
                            activeTrackColor = VaultColors.Primary,
                            inactiveTrackColor = Color.White.copy(alpha = 0.24f),
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .height(36.dp),
                    )

                    GlassIconButton(
                        onClick = onToggleMute,
                        size = 38.dp,
                        fillColor = VaultColors.GlassFill,
                    ) {
                        Icon(
                            imageVector = if (isMuted) {
                                Icons.AutoMirrored.Rounded.VolumeOff
                            } else {
                                Icons.AutoMirrored.Rounded.VolumeUp
                            },
                            contentDescription = if (isMuted) "Unmute" else "Mute",
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 46.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "${formatDurationBadge(shownPosition)} / ${formatDurationBadge(durationMs)}",
                        style = VaultTextStyles.MonoAudit,
                        color = VaultColors.TextSecondary,
                    )
                }
            }
        }
    }
}

@Composable
private fun MediaInfoDialog(
    item: VaultMediaItem,
    isAlbumCover: Boolean,
    onSetAsCover: (() -> Unit)?,
    onDismiss: () -> Unit,
) {
    val dateFormat = remember { DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT) }
    val dateTakenLabel = item.originalDateTakenMs?.let { dateFormat.format(Date(it)) }
    val dateModifiedLabel = item.originalDateModifiedSec?.let { dateFormat.format(Date(it * 1_000L)) }
    val encryptionBadge = if (item.isChunked) "64KB VLTV" else "VLTG"
    val encryptionLabel = if (item.isChunked) {
        "64KB Chunked VLTV (AES-256-GCM)"
    } else {
        "Single-stream VLTG (AES-256-GCM)"
    }

    Dialog(onDismissRequest = onDismiss) {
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
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = "Media details",
                        style = MaterialTheme.typography.titleMedium,
                        color = VaultColors.TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    GlassStatusPill(
                        label = encryptionBadge,
                        dotColor = VaultColors.Verified,
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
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
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                InfoRow("Original name", item.originalDisplayName, mono = false)
                InfoRow("Original folder", item.originalRelativePath ?: "Not recorded", mono = true)
                InfoRow("MIME type", item.mimeType, mono = true)
                if (item.width > 0 && item.height > 0) {
                    InfoRow("Dimensions", "${item.width} × ${item.height}", mono = true)
                }
                if (item.type == MediaType.VIDEO && item.durationMs > 0L) {
                    InfoRow("Duration", formatDurationBadge(item.durationMs), mono = true)
                }
                InfoRow("Original size", formatVaultBytes(item.plaintextSizeBytes), mono = true)
                if (dateTakenLabel != null) {
                    InfoRow("Date taken", dateTakenLabel, mono = false)
                }
                if (dateModifiedLabel != null) {
                    InfoRow("Date modified", dateModifiedLabel, mono = false)
                }
                HorizontalDivider(color = Color.White.copy(alpha = 0.08f))
                InfoRow("Encryption", encryptionLabel, mono = true)
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (isAlbumCover) {
                    GlassStatusPill(
                        label = "ALBUM COVER",
                        dotColor = VaultColors.InfoTint,
                    )
                    Spacer(modifier = Modifier.weight(1f))
                } else if (onSetAsCover != null) {
                    com.personal.albumvault.ui.components.GlassSecondaryButton(
                        text = "Set as cover",
                        onClick = {
                            onSetAsCover()
                            onDismiss()
                        },
                        modifier = Modifier.height(42.dp),
                    )
                }
                VercelPrimaryButton(
                    text = "Done",
                    onClick = onDismiss,
                    modifier = Modifier.height(42.dp),
                )
            }
        }
    }
}

@Composable
private fun InfoRow(
    label: String,
    value: String,
    mono: Boolean,
) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = label.uppercase(),
            style = VaultTextStyles.GlassBadge,
            color = VaultColors.TextTertiary,
        )
        Text(
            text = value,
            style = if (mono) VaultTextStyles.MonoAudit.copy(color = VaultColors.TextPrimary) else MaterialTheme.typography.bodyMedium,
            color = VaultColors.TextPrimary,
        )
    }
}
