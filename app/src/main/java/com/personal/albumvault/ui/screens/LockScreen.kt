package com.personal.albumvault.ui.screens

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import com.personal.albumvault.ui.components.formatCooldown
import com.personal.albumvault.ui.theme.VaultColors
import com.personal.albumvault.ui.theme.VaultSpacing

@Composable
fun LockScreen(
    errorMessage: String?,
    biometricInvalidatedNote: String?,
    cooldownRemainingMs: Long,
    showBiometricButton: Boolean,
    isBusy: Boolean,
    onUnlockWithPin: (CharArray) -> Unit,
    onBiometricClick: () -> Unit,
) {
    val pinBuf = remember { CharArray(MAX_PIN_LENGTH) }
    var pinLen by remember { mutableIntStateOf(0) }
    val lockedOut = cooldownRemainingMs > 0L

    // Clear partial digits whenever a wrong PIN error or lockout begins.
    LaunchedEffect(errorMessage, lockedOut) {
        if (errorMessage != null || lockedOut) {
            KeyDerivation.zeroize(pinBuf)
            pinLen = 0
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            KeyDerivation.zeroize(pinBuf)
        }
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
            verticalArrangement = Arrangement.Center,
        ) {
            Surface(
                modifier = Modifier.size(60.dp),
                shape = CircleShape,
                color = VaultColors.SurfaceContainerHigh,
                border = BorderStroke(1.dp, VaultColors.OutlineVariant),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Lock,
                    contentDescription = null,
                    tint = VaultColors.Primary,
                    modifier = Modifier.padding(16.dp),
                )
            }

            Spacer(modifier = Modifier.height(VaultSpacing.Md))

            Text(
                text = "Album Vault",
                style = MaterialTheme.typography.headlineMedium,
                color = VaultColors.TextPrimary,
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = if (lockedOut) {
                    "Too many failed attempts"
                } else {
                    "Enter your PIN to unlock"
                },
                style = MaterialTheme.typography.bodyMedium,
                color = VaultColors.TextSecondary,
            )

            Spacer(modifier = Modifier.height(VaultSpacing.Lg))

            PinDots(
                enteredLength = pinLen,
                minVisibleSlots = 6,
                isError = errorMessage != null || lockedOut,
            )

            Spacer(modifier = Modifier.height(12.dp))

            when {
                lockedOut -> {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = VaultColors.ErrorContainer,
                        border = BorderStroke(1.dp, VaultColors.Error.copy(alpha = 0.4f)),
                    ) {
                        Text(
                            text = "Try again in ${formatCooldown(cooldownRemainingMs)}",
                            style = MaterialTheme.typography.labelLarge,
                            color = VaultColors.Error,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                        )
                    }
                }
                errorMessage != null -> {
                    Text(
                        text = errorMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = VaultColors.Error,
                        textAlign = TextAlign.Center,
                    )
                }
                else -> {
                    Spacer(modifier = Modifier.height(18.dp))
                }
            }

            if (biometricInvalidatedNote != null) {
                Spacer(modifier = Modifier.height(10.dp))
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    color = VaultColors.WarningContainer,
                    border = BorderStroke(1.dp, VaultColors.Warning.copy(alpha = 0.4f)),
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.WarningAmber,
                            contentDescription = null,
                            tint = VaultColors.Warning,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = biometricInvalidatedNote,
                            style = MaterialTheme.typography.bodySmall,
                            color = VaultColors.Warning,
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(VaultSpacing.Lg))

            PinPad(
                enabled = !isBusy && !lockedOut,
                submitEnabled = pinLen >= MIN_PIN_LENGTH,
                showBackspace = pinLen > 0,
                showBiometric = showBiometricButton && !lockedOut,
                onDigit = { digit ->
                    if (pinLen < MAX_PIN_LENGTH) {
                        pinBuf[pinLen] = digit
                        pinLen++
                    }
                },
                onBackspace = {
                    if (pinLen > 0) {
                        pinLen--
                        pinBuf[pinLen] = '\u0000'
                    }
                },
                onSubmit = {
                    if (pinLen >= MIN_PIN_LENGTH) {
                        val copy = pinBuf.copyOfRange(0, pinLen)
                        KeyDerivation.zeroize(pinBuf)
                        pinLen = 0
                        onUnlockWithPin(copy)
                    }
                },
                onBiometricClick = onBiometricClick,
            )
        }
    }
}
