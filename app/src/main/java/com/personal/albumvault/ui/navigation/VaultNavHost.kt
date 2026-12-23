package com.personal.albumvault.ui.navigation

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.personal.albumvault.core.model.PendingDeleteEntry
import com.personal.albumvault.ui.ScreenState
import com.personal.albumvault.ui.VaultViewModel
import com.personal.albumvault.ui.components.AmbientGlassBackdrop
import com.personal.albumvault.ui.components.liquidGlass
import com.personal.albumvault.ui.screens.AlbumDetailScreen
import com.personal.albumvault.ui.screens.AlbumsHomeScreen
import com.personal.albumvault.ui.screens.ImporterScreen
import com.personal.albumvault.ui.screens.LockScreen
import com.personal.albumvault.ui.screens.SettingsScreen
import com.personal.albumvault.ui.screens.SetupScreen
import com.personal.albumvault.ui.screens.ViewerScreen
import com.personal.albumvault.ui.theme.VaultColors
import com.personal.albumvault.ui.theme.VaultTextStyles

object VaultSpecialAlbums {
    const val ALL = "__all__"
    const val FAVORITES = "__favorites__"
    const val VIDEOS = "__videos__"
}

private object VaultRoutes {
    const val ALBUMS = "albums"
    const val ALBUM_DETAIL = "album/{albumId}"
    const val SETTINGS = "settings"
    const val IMPORTER = "importer?targetAlbumId={targetAlbumId}"
    const val VIEWER = "viewer/{albumId}/{mediaId}"

    fun albumDetail(albumId: String): String = "album/${Uri.encode(albumId)}"

    fun importer(targetAlbumId: String?): String = if (targetAlbumId.isNullOrBlank()) {
        "importer"
    } else {
        "importer?targetAlbumId=${Uri.encode(targetAlbumId)}"
    }

    fun viewer(albumId: String, mediaId: String): String =
        "viewer/${Uri.encode(albumId)}/${Uri.encode(mediaId)}"
}

@Composable
fun VaultNavHost(
    viewModel: VaultViewModel,
    isFlagSecureActive: Boolean,
    onPromptBiometricUnlock: () -> Unit,
    onPromptBiometricEnroll: () -> Unit,
    onLaunchDeleteRequest: (List<PendingDeleteEntry>) -> Unit,
    onLaunchBackupExport: (passphrase: CharArray) -> Unit,
    onLaunchBackupRestore: (passphrase: CharArray, newDevicePin: CharArray) -> Unit,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(uiState.toastMessage) {
        val message = uiState.toastMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(message)
        viewModel.consumeToast()
    }

    val showBusyOverlay = uiState.isBusy && uiState.importProgress == null
    BackHandler(enabled = showBusyOverlay) {
        // Consume system back while blocking crypto/backup/integrity work runs.
    }

    Box(modifier = Modifier.fillMaxSize()) {
        AnimatedContent(
            targetState = uiState.screenState,
            transitionSpec = {
                fadeIn(tween(220)) togetherWith fadeOut(tween(180))
            },
            label = "screenStateTransition",
        ) { state ->
            when (state) {
                ScreenState.LOADING -> {
                    AmbientGlassBackdrop {
                        CircularProgressIndicator(
                            color = VaultColors.Primary,
                            strokeWidth = 2.dp,
                            modifier = Modifier
                                .size(28.dp)
                                .align(Alignment.Center),
                        )
                    }
                }

                ScreenState.SETUP -> {
                    SetupScreen(
                        biometricAvailable = uiState.biometricAvailable,
                        isBusy = uiState.isBusy,
                        setupError = uiState.setupError,
                        onClearSetupError = { viewModel.clearSetupError() },
                        onCreateVault = { pin, enableBiometric ->
                            viewModel.setupVault(
                                pin = pin,
                                enableBiometricAfterSetup = enableBiometric,
                                onReadyForBiometricEnroll = onPromptBiometricEnroll,
                            )
                        },
                    )
                }

                ScreenState.LOCKED -> {
                    val showBiometric = uiState.header?.biometricWrap != null && uiState.biometricAvailable
                    LockScreen(
                        errorMessage = uiState.lockError,
                        biometricInvalidatedNote = uiState.biometricInvalidatedNote,
                        cooldownRemainingMs = uiState.cooldownRemainingMs,
                        showBiometricButton = showBiometric,
                        isBusy = uiState.isBusy,
                        onUnlockWithPin = { pin -> viewModel.unlockWithPin(pin) },
                        onBiometricClick = onPromptBiometricUnlock,
                    )
                }

                ScreenState.UNLOCKED -> {
                    val navController = rememberNavController()
                    NavHost(
                        navController = navController,
                        startDestination = VaultRoutes.ALBUMS,
                        enterTransition = {
                            fadeIn(tween(220)) + slideInHorizontally(tween(240)) { it / 14 }
                        },
                        exitTransition = {
                            fadeOut(tween(160)) + slideOutHorizontally(tween(220)) { -it / 20 }
                        },
                        popEnterTransition = {
                            fadeIn(tween(200)) + slideInHorizontally(tween(220)) { -it / 16 }
                        },
                        popExitTransition = {
                            fadeOut(tween(160)) + slideOutHorizontally(tween(220)) { it / 14 }
                        },
                    ) {
                        composable(VaultRoutes.ALBUMS) {
                            AlbumsHomeScreen(
                                viewModel = viewModel,
                                onOpenAlbum = { albumId ->
                                    navController.navigate(VaultRoutes.albumDetail(albumId))
                                },
                                onOpenViewer = { albumId, mediaId ->
                                    navController.navigate(VaultRoutes.viewer(albumId, mediaId))
                                },
                                onOpenImporter = {
                                    navController.navigate(VaultRoutes.importer(targetAlbumId = null))
                                },
                                onOpenSettings = {
                                    navController.navigate(VaultRoutes.SETTINGS)
                                },
                                onLock = {
                                    viewModel.lockVault()
                                },
                                onLaunchDeleteRequest = onLaunchDeleteRequest,
                            )
                        }

                        composable(
                            route = VaultRoutes.ALBUM_DETAIL,
                            arguments = listOf(
                                navArgument("albumId") { type = NavType.StringType },
                            ),
                        ) { backStackEntry ->
                            val albumId = backStackEntry.arguments?.getString("albumId") ?: return@composable
                            AlbumDetailScreen(
                                albumId = albumId,
                                viewModel = viewModel,
                                onBack = { navController.popBackStack() },
                                onOpenImporter = { id ->
                                    val target = if (id.startsWith("__")) null else id
                                    navController.navigate(VaultRoutes.importer(targetAlbumId = target))
                                },
                                onOpenViewer = { id, mediaId ->
                                    navController.navigate(VaultRoutes.viewer(id, mediaId))
                                },
                            )
                        }

                        composable(VaultRoutes.SETTINGS) {
                            SettingsScreen(
                                viewModel = viewModel,
                                isFlagSecureActive = isFlagSecureActive,
                                onBack = { navController.popBackStack() },
                                onPromptBiometricEnroll = onPromptBiometricEnroll,
                                onLaunchBackupExport = onLaunchBackupExport,
                                onLaunchBackupRestore = onLaunchBackupRestore,
                            )
                        }

                        composable(
                            route = VaultRoutes.IMPORTER,
                            arguments = listOf(
                                navArgument("targetAlbumId") {
                                    type = NavType.StringType
                                    nullable = true
                                    defaultValue = null
                                },
                            ),
                        ) { backStackEntry ->
                            val targetAlbumId = backStackEntry.arguments?.getString("targetAlbumId")
                            ImporterScreen(
                                targetAlbumId = targetAlbumId,
                                viewModel = viewModel,
                                onBack = { navController.popBackStack() },
                                onLaunchDeleteRequest = onLaunchDeleteRequest,
                            )
                        }

                        composable(
                            route = VaultRoutes.VIEWER,
                            arguments = listOf(
                                navArgument("albumId") { type = NavType.StringType },
                                navArgument("mediaId") { type = NavType.StringType },
                            ),
                        ) { backStackEntry ->
                            val albumId = backStackEntry.arguments?.getString("albumId") ?: return@composable
                            val mediaId = backStackEntry.arguments?.getString("mediaId") ?: return@composable
                            ViewerScreen(
                                albumId = albumId,
                                initialMediaId = mediaId,
                                viewModel = viewModel,
                                onBack = { navController.popBackStack() },
                            )
                        }
                    }
                }
            }
        }

        if (showBusyOverlay) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.62f))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {},
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    modifier = Modifier
                        .liquidGlass(
                            shape = RoundedCornerShape(26.dp),
                            fillColor = VaultColors.GlassFillDark,
                            borderWidth = 1.dp,
                        )
                        .padding(horizontal = 30.dp, vertical = 24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    CircularProgressIndicator(
                        color = VaultColors.Primary,
                        modifier = Modifier.size(28.dp),
                        strokeWidth = 2.5.dp,
                    )
                    Spacer(modifier = Modifier.height(14.dp))
                    Text(
                        text = uiState.busyLabel ?: "Working…",
                        style = MaterialTheme.typography.bodyMedium,
                        color = VaultColors.TextPrimary,
                    )
                }
            }
        }

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 18.dp),
        ) { data ->
            Box(
                modifier = Modifier
                    .liquidGlass(
                        shape = RoundedCornerShape(999.dp),
                        fillColor = VaultColors.GlassFillDark,
                        borderWidth = 0.9.dp,
                    )
                    .padding(horizontal = 18.dp, vertical = 11.dp),
            ) {
                Text(
                    text = data.visuals.message,
                    style = VaultTextStyles.TabularMeta,
                    color = VaultColors.TextPrimary,
                )
            }
        }
    }
}
