package com.personal.albumvault

import android.app.Activity
import android.app.RecoverableSecurityException
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.view.WindowManager
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import com.personal.albumvault.core.crypto.KeyDerivation
import com.personal.albumvault.core.model.PendingDeleteEntry
import com.personal.albumvault.ui.VaultViewModel
import com.personal.albumvault.ui.VaultViewModelFactory
import com.personal.albumvault.ui.navigation.VaultNavHost
import com.personal.albumvault.ui.theme.VaultTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : FragmentActivity() {
    private lateinit var vaultApp: VaultApp
    private lateinit var viewModel: VaultViewModel

    private var pendingDeleteUris: Set<String> = emptySet()
    private var legacyPendingDeleteQueue: ArrayDeque<String> = ArrayDeque()
    private var legacyConfirmedDeletes: MutableSet<String> = mutableSetOf()
    private var legacyCurrentUri: String? = null

    private var pendingExportPassphrase: CharArray? = null
    private var pendingRestorePassphrase: CharArray? = null
    private var pendingRestorePin: CharArray? = null

    private val deleteRequestLauncher = registerForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult(),
    ) { result ->
        vaultApp.session.endExternalIntent()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val uris = pendingDeleteUris
            pendingDeleteUris = emptySet()
            if (result.resultCode == Activity.RESULT_OK && uris.isNotEmpty()) {
                viewModel.clearPendingDeletes(uris)
                viewModel.showMessage(
                    "Removed ${uris.size} ${if (uris.size == 1) "original" else "originals"} from Gallery.",
                )
            } else if (uris.isNotEmpty()) {
                viewModel.showMessage("Originals kept in Gallery. You can remove them later.")
            }
        } else {
            val currentUri = legacyCurrentUri
            legacyCurrentUri = null
            if (result.resultCode == Activity.RESULT_OK && currentUri != null) {
                lifecycleScope.launch {
                    val deleted = withContext(Dispatchers.IO) {
                        runCatching {
                            contentResolver.delete(Uri.parse(currentUri), null, null) > 0
                        }.getOrDefault(false)
                    }
                    if (deleted) {
                        legacyConfirmedDeletes += currentUri
                    }
                    processNextLegacyDelete()
                }
            } else {
                processNextLegacyDelete()
            }
        }
    }

    private val backupExportLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument("application/octet-stream"),
    ) { uri ->
        vaultApp.session.endExternalIntent()
        val passphrase = pendingExportPassphrase
        pendingExportPassphrase = null
        if (uri != null && passphrase != null) {
            viewModel.exportBackup(contentResolver, uri, passphrase)
        } else {
            KeyDerivation.zeroize(passphrase)
        }
    }

    private val backupRestoreLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        vaultApp.session.endExternalIntent()
        val passphrase = pendingRestorePassphrase
        val newPin = pendingRestorePin
        pendingRestorePassphrase = null
        pendingRestorePin = null
        if (uri != null && passphrase != null && newPin != null) {
            viewModel.restoreBackup(contentResolver, uri, passphrase, newPin)
        } else {
            KeyDerivation.zeroize(passphrase)
            KeyDerivation.zeroize(newPin)
        }
    }

    private val processLifecycleObserver = LifecycleEventObserver { _, event ->
        when (event) {
            Lifecycle.Event.ON_STOP -> vaultApp.session.onBackgrounded()
            Lifecycle.Event.ON_START -> {
                vaultApp.session.onForegrounded(viewModel.autoLockTimeout())
                viewModel.syncLockStateFromSession()
                viewModel.refreshBiometricAvailability()
            }
            else -> Unit
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        window.setFlags(
            WindowManager.LayoutParams.FLAG_SECURE,
            WindowManager.LayoutParams.FLAG_SECURE,
        )

        vaultApp = application as VaultApp
        viewModel = ViewModelProvider(this, VaultViewModelFactory(vaultApp))[VaultViewModel::class.java]

        ProcessLifecycleOwner.get().lifecycle.addObserver(processLifecycleObserver)

        lifecycleScope.launch {
            viewModel.uiState
                .map { it.isBusy }
                .distinctUntilChanged()
                .collect { busy ->
                    if (busy) {
                        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    } else {
                        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    }
                }
        }

        val flagSecureActive = (window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE) != 0

        setContent {
            VaultTheme {
                VaultNavHost(
                    viewModel = viewModel,
                    isFlagSecureActive = flagSecureActive,
                    onPromptBiometricUnlock = ::promptBiometricUnlock,
                    onPromptBiometricEnroll = ::promptBiometricEnroll,
                    onLaunchDeleteRequest = ::launchDeleteOriginalsRequest,
                    onLaunchBackupExport = ::launchBackupExport,
                    onLaunchBackupRestore = ::launchBackupRestore,
                )
            }
        }
    }

    override fun onDestroy() {
        ProcessLifecycleOwner.get().lifecycle.removeObserver(processLifecycleObserver)
        KeyDerivation.zeroize(pendingExportPassphrase)
        KeyDerivation.zeroize(pendingRestorePassphrase)
        KeyDerivation.zeroize(pendingRestorePin)
        pendingExportPassphrase = null
        pendingRestorePassphrase = null
        pendingRestorePin = null
        super.onDestroy()
    }

    private fun launchDeleteOriginalsRequest(entries: List<PendingDeleteEntry>) {
        if (entries.isEmpty()) return
        val uriStrings = entries.map { it.contentUri }.distinct()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            try {
                val uris = uriStrings.map(Uri::parse)
                val pendingIntent = MediaStore.createDeleteRequest(contentResolver, uris)
                pendingDeleteUris = uriStrings.toSet()
                vaultApp.session.beginExternalIntent()
                deleteRequestLauncher.launch(
                    IntentSenderRequest.Builder(pendingIntent.intentSender).build(),
                )
            } catch (e: Exception) {
                vaultApp.session.endExternalIntent()
                pendingDeleteUris = emptySet()
                viewModel.showMessage(e.message ?: "Unable to request media deletion.")
            }
        } else {
            legacyPendingDeleteQueue = ArrayDeque(uriStrings)
            legacyConfirmedDeletes = mutableSetOf()
            legacyCurrentUri = null
            processNextLegacyDelete()
        }
    }

    private fun processNextLegacyDelete() {
        lifecycleScope.launch {
            while (legacyPendingDeleteQueue.isNotEmpty()) {
                val nextUriStr = legacyPendingDeleteQueue.removeFirst()
                val outcome = withContext(Dispatchers.IO) {
                    try {
                        val rows = contentResolver.delete(Uri.parse(nextUriStr), null, null)
                        if (rows > 0) LegacyDeleteOutcome.Deleted else LegacyDeleteOutcome.Skipped
                    } catch (e: SecurityException) {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && e is RecoverableSecurityException) {
                            LegacyDeleteOutcome.NeedsConsent(e)
                        } else {
                            LegacyDeleteOutcome.Skipped
                        }
                    } catch (_: Exception) {
                        LegacyDeleteOutcome.Skipped
                    }
                }
                when (outcome) {
                    LegacyDeleteOutcome.Deleted -> legacyConfirmedDeletes += nextUriStr
                    LegacyDeleteOutcome.Skipped -> Unit
                    is LegacyDeleteOutcome.NeedsConsent -> {
                        try {
                            legacyCurrentUri = nextUriStr
                            vaultApp.session.beginExternalIntent()
                            deleteRequestLauncher.launch(
                                IntentSenderRequest.Builder(
                                    outcome.exception.userAction.actionIntent.intentSender,
                                ).build(),
                            )
                        } catch (_: Exception) {
                            vaultApp.session.endExternalIntent()
                            legacyCurrentUri = null
                            continue
                        }
                        return@launch
                    }
                }
            }
            if (legacyConfirmedDeletes.isNotEmpty()) {
                val confirmed = legacyConfirmedDeletes.toSet()
                legacyConfirmedDeletes.clear()
                viewModel.clearPendingDeletes(confirmed)
                viewModel.showMessage(
                    "Removed ${confirmed.size} ${if (confirmed.size == 1) "original" else "originals"} from Gallery.",
                )
            }
        }
    }

    private sealed interface LegacyDeleteOutcome {
        data object Deleted : LegacyDeleteOutcome
        data object Skipped : LegacyDeleteOutcome
        data class NeedsConsent(val exception: RecoverableSecurityException) : LegacyDeleteOutcome
    }

    private fun launchBackupExport(passphrase: CharArray) {
        KeyDerivation.zeroize(pendingExportPassphrase)
        pendingExportPassphrase = passphrase
        val dateStamp = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
        val defaultName = "album-vault-$dateStamp.vaultbackup"
        try {
            vaultApp.session.beginExternalIntent()
            backupExportLauncher.launch(defaultName)
        } catch (e: Exception) {
            vaultApp.session.endExternalIntent()
            KeyDerivation.zeroize(pendingExportPassphrase)
            pendingExportPassphrase = null
            viewModel.showMessage(e.message ?: "Unable to open document picker.")
        }
    }

    private fun launchBackupRestore(passphrase: CharArray, newDevicePin: CharArray) {
        KeyDerivation.zeroize(pendingRestorePassphrase)
        KeyDerivation.zeroize(pendingRestorePin)
        pendingRestorePassphrase = passphrase
        pendingRestorePin = newDevicePin
        try {
            vaultApp.session.beginExternalIntent()
            backupRestoreLauncher.launch(arrayOf("*/*"))
        } catch (e: Exception) {
            vaultApp.session.endExternalIntent()
            KeyDerivation.zeroize(pendingRestorePassphrase)
            KeyDerivation.zeroize(pendingRestorePin)
            pendingRestorePassphrase = null
            pendingRestorePin = null
            viewModel.showMessage(e.message ?: "Unable to open backup picker.")
        }
    }

    private fun promptBiometricUnlock() {
        val cipher = viewModel.prepareBiometricDecryptCipher() ?: return
        val executor = ContextCompat.getMainExecutor(this)
        val prompt = BiometricPrompt(
            this,
            executor,
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    val authedCipher = result.cryptoObject?.cipher
                    if (authedCipher != null) {
                        viewModel.unlockWithBiometricCipher(authedCipher)
                    } else {
                        viewModel.showMessage("Fingerprint authentication returned no cipher.")
                    }
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    if (errorCode != BiometricPrompt.ERROR_USER_CANCELED &&
                        errorCode != BiometricPrompt.ERROR_NEGATIVE_BUTTON &&
                        errorCode != BiometricPrompt.ERROR_CANCELED
                    ) {
                        viewModel.showMessage(errString.toString())
                    }
                }
            },
        )
        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle("Unlock Album Vault")
            .setSubtitle("Verify with fingerprint")
            .setNegativeButtonText("Use PIN")
            .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG)
            .build()
        prompt.authenticate(info, BiometricPrompt.CryptoObject(cipher))
    }

    private fun promptBiometricEnroll() {
        val cipher = viewModel.prepareBiometricEncryptCipher() ?: return
        val executor = ContextCompat.getMainExecutor(this)
        vaultApp.session.beginExternalIntent()
        val prompt = BiometricPrompt(
            this,
            executor,
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    vaultApp.session.endExternalIntent()
                    val authedCipher = result.cryptoObject?.cipher
                    if (authedCipher != null) {
                        viewModel.enableBiometric(authedCipher)
                    } else {
                        viewModel.showMessage("Could not enable fingerprint unlock.")
                    }
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    vaultApp.session.endExternalIntent()
                    if (errorCode != BiometricPrompt.ERROR_USER_CANCELED &&
                        errorCode != BiometricPrompt.ERROR_NEGATIVE_BUTTON &&
                        errorCode != BiometricPrompt.ERROR_CANCELED
                    ) {
                        viewModel.showMessage(errString.toString())
                    }
                }
            },
        )
        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle("Enable fingerprint unlock")
            .setSubtitle("Confirm your fingerprint to protect the vault shortcut")
            .setNegativeButtonText("Cancel")
            .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG)
            .build()
        try {
            prompt.authenticate(info, BiometricPrompt.CryptoObject(cipher))
        } catch (e: Exception) {
            vaultApp.session.endExternalIntent()
            viewModel.showMessage(e.message ?: "Unable to start fingerprint prompt.")
        }
    }
}
