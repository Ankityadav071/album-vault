package com.personal.albumvault.ui.navigation

import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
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
import com.personal.albumvault.ui.screens.AlbumDetailScreen
import com.personal.albumvault.ui.screens.AlbumsHomeScreen
import com.personal.albumvault.ui.screens.ImporterScreen
import com.personal.albumvault.ui.screens.LockScreen
import com.personal.albumvault.ui.screens.SettingsScreen
import com.personal.albumvault.ui.screens.SetupScreen
import com.personal.albumvault.ui.screens.ViewerScreen
import com.personal.albumvault.ui.theme.VaultColors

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

    Box(modifier = Modifier.fillMaxSize()) {
        when (uiState.screenState) {
            ScreenState.LOADING -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(VaultColors.Background),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator(color = VaultColors.Primary)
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
                ) {
                    composable(VaultRoutes.ALBUMS) {
                        AlbumsHomeScreen(
                            viewModel = viewModel,
                            onOpenAlbum = { albumId ->
                                navController.navigate(VaultRoutes.albumDetail(albumId))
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
                                navController.navigate(VaultRoutes.importer(targetAlbumId = id))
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

        if (uiState.isBusy && uiState.importProgress == null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.55f))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {},
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = VaultColors.SurfaceContainer,
                    border = BorderStroke(1.dp, VaultColors.OutlineVariant),
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 28.dp, vertical = 22.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        CircularProgressIndicator(
                            color = VaultColors.Primary,
                            modifier = Modifier.size(32.dp),
                            strokeWidth = 3.dp,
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
        }

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 16.dp),
        )
    }
}
