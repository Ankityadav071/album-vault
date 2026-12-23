package com.personal.albumvault.ui.screens

import android.graphics.Bitmap
import android.net.Uri
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.material.icons.rounded.BrokenImage
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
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
import com.personal.albumvault.ui.components.MoveToAlbumDialog
import com.personal.albumvault.ui.components.UnhideChoiceDialog
import com.personal.albumvault.ui.theme.VaultColors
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
        uiState.index.items
            .filter { it.albumId == albumId }
            .sortedByDescending { it.createdAtMs }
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
                .background(Color.Black),
            contentAlignment = Alignment.Center,
        ) {
            if (!hadItems) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = "No media in this album",
                        style = MaterialTheme.typography.titleMedium,
                        color = Color.White,
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    TextButton(onClick = onBack) {
                        Text("Back")
                    }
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
            .background(Color.Black),
    ) {
        HorizontalPager(
            state = pagerState,
            beyondViewportPageCount = 0,
            key = { page -> items[page].id },
            modifier = Modifier.fillMaxSize(),
        ) { page ->
            val item = items[page]
            val isPageActive = pagerState.currentPage == page && !pagerState.isScrollInProgress

            if (item.type == MediaType.VIDEO) {
                VideoViewerPage(
                    item = item,
                    isActive = isPageActive && isUnlocked,
                    isMuted = isMuted,
                    chromeVisible = chromeVisible,
                    viewModel = viewModel,
                    onToggleChrome = { chromeVisible = !chromeVisible },
                )
            } else {
                PhotoViewerPage(
                    item = item,
                    isActive = pagerState.currentPage == page,
                    viewModel = viewModel,
                    onToggleChrome = { chromeVisible = !chromeVisible },
                )
            }
        }

        // Top overlay chrome
        AnimatedVisibility(
            visible = chromeVisible,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.TopCenter),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(Color.Black.copy(alpha = 0.78f), Color.Transparent),
                        ),
                    )
                    .statusBarsPadding()
                    .padding(horizontal = 4.dp, vertical = 6.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Back",
                            tint = Color.White,
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "${safeIndex + 1} / ${items.size}",
                            style = MaterialTheme.typography.titleMedium,
                            color = Color.White,
                        )
                        Text(
                            text = currentItem.originalDisplayName,
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White.copy(alpha = 0.78f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (currentItem.type == MediaType.VIDEO) {
                        IconButton(onClick = { isMuted = !isMuted }) {
                            Icon(
                                imageVector = if (isMuted) {
                                    Icons.AutoMirrored.Rounded.VolumeOff
                                } else {
                                    Icons.AutoMirrored.Rounded.VolumeUp
                                },
                                contentDescription = if (isMuted) "Unmute" else "Mute",
                                tint = Color.White,
                            )
                        }
                    }
                }
            }
        }

        // Bottom action bar
        AnimatedVisibility(
            visible = chromeVisible,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.BottomCenter),
        ) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                color = Color.Black.copy(alpha = 0.76f),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    ViewerActionButton(
                        icon = Icons.Rounded.Visibility,
                        label = "Unhide",
                        onClick = { showUnhideDialog = true },
                    )
                    ViewerActionButton(
                        icon = Icons.AutoMirrored.Rounded.DriveFileMove,
                        label = "Move",
                        onClick = { showMoveDialog = true },
                    )
                    ViewerActionButton(
                        icon = Icons.Rounded.Info,
                        label = "Info",
                        onClick = { showInfoDialog = true },
                    )
                    ViewerActionButton(
                        icon = Icons.Rounded.DeleteOutline,
                        label = "Delete",
                        tint = VaultColors.Error,
                        onClick = { showDeleteDialog = true },
                    )
                }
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
            currentAlbumId = albumId,
            onConfirm = { destinationAlbumId ->
                showMoveDialog = false
                viewModel.moveItems(setOf(targetId), destinationAlbumId)
            },
            onDismiss = { showMoveDialog = false },
        )
    }

    if (showInfoDialog) {
        MediaInfoDialog(
            item = currentItem,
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
private fun ViewerActionButton(
    icon: ImageVector,
    label: String,
    tint: Color = Color.White,
    onClick: () -> Unit,
) {
    Column(
        modifier = Modifier
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = tint,
            modifier = Modifier.size(22.dp),
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = tint,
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
    val view = LocalView.current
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
            val toRecycle = bitmap
            bitmap = null
            if (toRecycle != null && !toRecycle.isRecycled) {
                view.post {
                    if (!toRecycle.isRecycled) {
                        toRecycle.recycle()
                    }
                }
            }
        }
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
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
                val previous = bitmap
                bitmap = loaded
                if (previous != null && previous !== loaded && !previous.isRecycled) {
                    view.post {
                        if (!previous.isRecycled) {
                            previous.recycle()
                        }
                    }
                }
            } else {
                decodeFailed = true
            }
            isLoading = false
        }

        fun clampOffset(candidate: Offset, targetScale: Float): Offset {
            if (targetScale <= 1.01f) return Offset.Zero
            val maxX = ((targetScale - 1f) * containerW) / 2f
            val maxY = ((targetScale - 1f) * containerH) / 2f
            return Offset(
                x = candidate.x.coerceIn(-maxX, maxX),
                y = candidate.y.coerceIn(-maxY, maxY),
            )
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(item.id) {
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
                        modifier = Modifier.size(36.dp),
                    )
                }

                decodeFailed -> {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            imageVector = Icons.Rounded.BrokenImage,
                            contentDescription = null,
                            tint = VaultColors.TextSecondary,
                            modifier = Modifier.size(44.dp),
                        )
                        Spacer(modifier = Modifier.height(8.dp))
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
    isMuted: Boolean,
    chromeVisible: Boolean,
    viewModel: VaultViewModel,
    onToggleChrome: () -> Unit,
) {
    var resumePositionMs by remember(item.id) { mutableLongStateOf(0L) }

    if (!isActive) {
        val thumb by produceState<Bitmap?>(initialValue = null, key1 = item.id) {
            value = viewModel.loadThumbnail(item.id)
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
                .clickable(onClick = onToggleChrome),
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
            Surface(
                shape = CircleShape,
                color = Color.Black.copy(alpha = 0.6f),
                modifier = Modifier.size(60.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.PlayArrow,
                        contentDescription = "Play video",
                        tint = Color.White,
                        modifier = Modifier.size(34.dp),
                    )
                }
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

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .clickable(onClick = onToggleChrome),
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
            modifier = Modifier.fillMaxSize(),
        )

        if (isBuffering && playerError == null) {
            CircularProgressIndicator(
                color = VaultColors.Primary,
                modifier = Modifier.size(38.dp),
            )
        }

        playerError?.let { msg ->
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.padding(24.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.BrokenImage,
                    contentDescription = null,
                    tint = VaultColors.TextSecondary,
                    modifier = Modifier.size(44.dp),
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = msg,
                    style = MaterialTheme.typography.bodyMedium,
                    color = VaultColors.TextSecondary,
                )
                Spacer(modifier = Modifier.height(10.dp))
                TextButton(
                    onClick = {
                        playerError = null
                        isBuffering = true
                        exoPlayer.prepare()
                        exoPlayer.playWhenReady = true
                    },
                ) {
                    Text("Retry")
                }
            }
        }

        AnimatedVisibility(
            visible = chromeVisible && playerError == null,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.Center),
        ) {
            Surface(
                shape = CircleShape,
                color = Color.Black.copy(alpha = 0.62f),
                modifier = Modifier
                    .size(68.dp)
                    .clickable {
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
                    },
            ) {
                Box(contentAlignment = Alignment.Center) {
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
                        tint = Color.White,
                        modifier = Modifier.size(38.dp),
                    )
                }
            }
        }

        // Seek bar positioned cleanly above the bottom action bar.
        AnimatedVisibility(
            visible = chromeVisible && playerError == null,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(bottom = 72.dp),
        ) {
            Surface(
                color = Color.Black.copy(alpha = 0.62f),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
            ) {
                val sliderMax = durationMs.coerceAtLeast(1L).toFloat()
                val shownPosition = if (isScrubbing) scrubPositionMs else positionMs
                Column(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                ) {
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
                            inactiveTrackColor = Color.White.copy(alpha = 0.3f),
                        ),
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = formatVideoDuration(shownPosition),
                            style = MaterialTheme.typography.labelMedium,
                            color = Color.White.copy(alpha = 0.9f),
                        )
                        Text(
                            text = formatVideoDuration(durationMs),
                            style = MaterialTheme.typography.labelMedium,
                            color = Color.White.copy(alpha = 0.72f),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MediaInfoDialog(
    item: VaultMediaItem,
    onDismiss: () -> Unit,
) {
    val dateFormat = remember { DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT) }
    val dateTakenLabel = item.originalDateTakenMs?.let { dateFormat.format(Date(it)) }
    val dateModifiedLabel = item.originalDateModifiedSec?.let { dateFormat.format(Date(it * 1_000L)) }
    val encryptionLabel = if (item.isChunked) {
        "64KB Chunked VLTV (AES-256-GCM)"
    } else {
        "AES-256-GCM VLTG"
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = VaultColors.SurfaceContainer,
        title = { Text("Media details") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                InfoRow("Name", item.originalDisplayName)
                InfoRow("Original folder", item.originalRelativePath ?: "Not recorded")
                InfoRow("Type", item.mimeType)
                if (dateTakenLabel != null) {
                    InfoRow("Date taken", dateTakenLabel)
                }
                if (dateModifiedLabel != null) {
                    InfoRow("Date modified", dateModifiedLabel)
                }
                if (item.width > 0 && item.height > 0) {
                    InfoRow("Dimensions", "${item.width} × ${item.height}")
                }
                if (item.type == MediaType.VIDEO && item.durationMs > 0L) {
                    InfoRow("Duration", formatVideoDuration(item.durationMs))
                }
                InfoRow("Original size", formatFileSize(item.plaintextSizeBytes))
                HorizontalDivider(color = VaultColors.OutlineVariant)
                InfoRow("Encryption", encryptionLabel)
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
private fun InfoRow(label: String, value: String) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = VaultColors.TextSecondary,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            color = VaultColors.TextPrimary,
        )
    }
}
