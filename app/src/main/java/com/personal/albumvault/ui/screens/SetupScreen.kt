package com.personal.albumvault.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.personal.albumvault.core.crypto.KeyDerivation
import com.personal.albumvault.ui.components.MAX_PIN_LENGTH
import com.personal.albumvault.ui.components.MIN_PIN_LENGTH
import com.personal.albumvault.ui.components.PinDots
import com.personal.albumvault.ui.components.PinPad
import com.personal.albumvault.ui.theme.VaultColors
import com.personal.albumvault.ui.theme.VaultSpacing

private enum class SetupStep {
    CREATE_PIN,
    CONFIRM_PIN,
    ACKNOWLEDGE,
}

@Composable
fun SetupScreen(
    biometricAvailable: Boolean,
    isBusy: Boolean,
    setupError: String?,
    onClearSetupError: () -> Unit,
    onCreateVault: (pin: CharArray, enableBiometric: Boolean) -> Unit,
) {
    var step by remember { mutableStateOf(SetupStep.CREATE_PIN) }
    val firstPinBuf = remember { CharArray(MAX_PIN_LENGTH) }
    var firstPinLen by remember { mutableIntStateOf(0) }
    val confirmPinBuf = remember { CharArray(MAX_PIN_LENGTH) }
    var confirmPinLen by remember { mutableIntStateOf(0) }
    var errorText by remember { mutableStateOf<String?>(null) }
    var acknowledgedDataLoss by remember { mutableStateOf(false) }
    var optInBiometric by remember { mutableStateOf(false) }

    LaunchedEffect(setupError) {
        if (setupError != null) {
            KeyDerivation.zeroize(firstPinBuf)
            KeyDerivation.zeroize(confirmPinBuf)
            firstPinLen = 0
            confirmPinLen = 0
            errorText = setupError
            step = SetupStep.CREATE_PIN
            onClearSetupError()
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            KeyDerivation.zeroize(firstPinBuf)
            KeyDerivation.zeroize(confirmPinBuf)
        }
    }

    fun arraysMatch(): Boolean {
        if (firstPinLen != confirmPinLen) return false
        for (i in 0 until firstPinLen) {
            if (firstPinBuf[i] != confirmPinBuf[i]) return false
        }
        return true
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = VaultColors.Background,
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .safeDrawingPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = VaultSpacing.Lg, vertical = VaultSpacing.Md),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (step != SetupStep.CREATE_PIN) {
                    IconButton(
                        enabled = !isBusy,
                        onClick = {
                            errorText = null
                            when (step) {
                                SetupStep.CONFIRM_PIN -> {
                                    KeyDerivation.zeroize(confirmPinBuf)
                                    confirmPinLen = 0
                                    step = SetupStep.CREATE_PIN
                                }
                                SetupStep.ACKNOWLEDGE -> step = SetupStep.CONFIRM_PIN
                                SetupStep.CREATE_PIN -> Unit
                            }
                        },
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Back",
                        )
                    }
                } else {
                    Spacer(modifier = Modifier.size(48.dp))
                }
                Spacer(modifier = Modifier.weight(1f))
                OfflineBadge()
                Spacer(modifier = Modifier.weight(1f))
                Spacer(modifier = Modifier.size(48.dp))
            }

            Spacer(modifier = Modifier.height(VaultSpacing.Lg))

            Surface(
                modifier = Modifier.size(56.dp),
                shape = CircleShape,
                color = VaultColors.PrimaryContainer,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Shield,
                    contentDescription = null,
                    tint = VaultColors.Primary,
                    modifier = Modifier.padding(14.dp),
                )
            }

            Spacer(modifier = Modifier.height(VaultSpacing.Md))

            when (step) {
                SetupStep.CREATE_PIN -> {
                    Text(
                        text = "Set up Album Vault",
                        style = MaterialTheme.typography.headlineMedium,
                        color = VaultColors.TextPrimary,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "Create a numeric PIN (4–12 digits). 6+ digits recommended.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = VaultColors.TextSecondary,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(modifier = Modifier.height(VaultSpacing.Lg))

                    PinDots(
                        enteredLength = firstPinLen,
                        minVisibleSlots = 6,
                        isError = errorText != null,
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = errorText ?: if (firstPinLen > 0) "$firstPinLen digits" else " ",
                        style = MaterialTheme.typography.bodySmall,
                        color = if (errorText != null) VaultColors.Error else VaultColors.TextSecondary,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(modifier = Modifier.height(VaultSpacing.Lg))

                    PinPad(
                        enabled = !isBusy,
                        submitEnabled = firstPinLen >= MIN_PIN_LENGTH,
                        showBackspace = firstPinLen > 0,
                        showBiometric = false,
                        onDigit = { digit ->
                            if (firstPinLen < MAX_PIN_LENGTH) {
                                firstPinBuf[firstPinLen] = digit
                                firstPinLen++
                                errorText = null
                            }
                        },
                        onBackspace = {
                            if (firstPinLen > 0) {
                                firstPinLen--
                                firstPinBuf[firstPinLen] = '\u0000'
                                errorText = null
                            }
                        },
                        onSubmit = {
                            if (firstPinLen >= MIN_PIN_LENGTH) {
                                KeyDerivation.zeroize(confirmPinBuf)
                                confirmPinLen = 0
                                errorText = null
                                step = SetupStep.CONFIRM_PIN
                            }
                        },
                    )
                }

                SetupStep.CONFIRM_PIN -> {
                    Text(
                        text = "Confirm your PIN",
                        style = MaterialTheme.typography.headlineMedium,
                        color = VaultColors.TextPrimary,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "Enter the same $firstPinLen-digit PIN again to verify.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = VaultColors.TextSecondary,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(modifier = Modifier.height(VaultSpacing.Lg))

                    PinDots(
                        enteredLength = confirmPinLen,
                        minVisibleSlots = firstPinLen.coerceAtLeast(6),
                        isError = errorText != null,
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = errorText ?: if (confirmPinLen > 0) "$confirmPinLen digits" else " ",
                        style = MaterialTheme.typography.bodySmall,
                        color = if (errorText != null) VaultColors.Error else VaultColors.TextSecondary,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(modifier = Modifier.height(VaultSpacing.Lg))

                    PinPad(
                        enabled = !isBusy,
                        submitEnabled = confirmPinLen >= MIN_PIN_LENGTH,
                        showBackspace = confirmPinLen > 0,
                        showBiometric = false,
                        onDigit = { digit ->
                            if (confirmPinLen < MAX_PIN_LENGTH) {
                                confirmPinBuf[confirmPinLen] = digit
                                confirmPinLen++
                                errorText = null
                            }
                        },
                        onBackspace = {
                            if (confirmPinLen > 0) {
                                confirmPinLen--
                                confirmPinBuf[confirmPinLen] = '\u0000'
                                errorText = null
                            }
                        },
                        onSubmit = {
                            if (arraysMatch()) {
                                errorText = null
                                step = SetupStep.ACKNOWLEDGE
                            } else {
                                KeyDerivation.zeroize(confirmPinBuf)
                                confirmPinLen = 0
                                errorText = "PINs do not match. Please try again."
                            }
                        },
                    )
                    Spacer(modifier = Modifier.height(VaultSpacing.Sm))
                    TextButton(
                        enabled = !isBusy,
                        onClick = {
                            KeyDerivation.zeroize(firstPinBuf)
                            KeyDerivation.zeroize(confirmPinBuf)
                            firstPinLen = 0
                            confirmPinLen = 0
                            errorText = null
                            step = SetupStep.CREATE_PIN
                        },
                    ) {
                        Text("Start over")
                    }
                }

                SetupStep.ACKNOWLEDGE -> {
                    Text(
                        text = "Before you begin",
                        style = MaterialTheme.typography.headlineMedium,
                        color = VaultColors.TextPrimary,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "Your media is encrypted locally with AES-256-GCM and never leaves your device.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = VaultColors.TextSecondary,
                        textAlign = TextAlign.Center,
                    )

                    Spacer(modifier = Modifier.height(VaultSpacing.Lg))

                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(18.dp),
                        color = VaultColors.SurfaceContainer,
                        border = BorderStroke(1.dp, VaultColors.OutlineVariant),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { acknowledgedDataLoss = !acknowledgedDataLoss }
                                .padding(VaultSpacing.Md),
                            verticalAlignment = Alignment.Top,
                        ) {
                            Checkbox(
                                checked = acknowledgedDataLoss,
                                onCheckedChange = { acknowledgedDataLoss = it },
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    text = "No cloud recovery",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = VaultColors.TextPrimary,
                                )
                                Text(
                                    text = "I understand that uninstalling Album Vault or forgetting my PIN permanently deletes my vault unless I have saved an encrypted .vaultbackup file and passphrase.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = VaultColors.TextSecondary,
                                )
                            }
                        }
                    }

                    if (biometricAvailable) {
                        Spacer(modifier = Modifier.height(VaultSpacing.Md))
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(18.dp),
                            color = VaultColors.SurfaceContainer,
                            border = BorderStroke(1.dp, VaultColors.OutlineVariant),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { optInBiometric = !optInBiometric }
                                    .padding(horizontal = VaultSpacing.Md, vertical = 14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Fingerprint,
                                    contentDescription = null,
                                    tint = VaultColors.Primary,
                                    modifier = Modifier.size(28.dp),
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Enable fingerprint unlock",
                                        style = MaterialTheme.typography.titleSmall,
                                        color = VaultColors.TextPrimary,
                                    )
                                    Text(
                                        text = "Optional Class 3 biometric shortcut",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = VaultColors.TextSecondary,
                                    )
                                }
                                Switch(
                                    checked = optInBiometric,
                                    onCheckedChange = { optInBiometric = it },
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(VaultSpacing.Xl))

                    Button(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp),
                        enabled = acknowledgedDataLoss && !isBusy && firstPinLen >= MIN_PIN_LENGTH,
                        shape = RoundedCornerShape(16.dp),
                        onClick = {
                            if (firstPinLen < MIN_PIN_LENGTH) {
                                errorText = "Please enter your PIN again."
                                step = SetupStep.CREATE_PIN
                                return@Button
                            }
                            val pinCopy = firstPinBuf.copyOfRange(0, firstPinLen)
                            KeyDerivation.zeroize(firstPinBuf)
                            KeyDerivation.zeroize(confirmPinBuf)
                            firstPinLen = 0
                            confirmPinLen = 0
                            onCreateVault(pinCopy, optInBiometric)
                        },
                    ) {
                        Text(
                            text = if (isBusy) "Creating vault…" else "Create vault",
                            style = MaterialTheme.typography.labelLarge,
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun OfflineBadge(modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        shape = CircleShape,
        color = VaultColors.VerifiedContainer,
        border = BorderStroke(1.dp, VaultColors.Verified.copy(alpha = 0.35f)),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.VerifiedUser,
                contentDescription = null,
                tint = VaultColors.Verified,
                modifier = Modifier.size(14.dp),
            )
            Text(
                text = "100% offline • Zero internet permission",
                style = MaterialTheme.typography.labelMedium,
                color = VaultColors.Verified,
            )
        }
    }
}
