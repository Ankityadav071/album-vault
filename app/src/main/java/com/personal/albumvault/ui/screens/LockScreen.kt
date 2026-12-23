package com.personal.albumvault.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.personal.albumvault.core.crypto.KeyDerivation
import com.personal.albumvault.ui.components.AmbientGlassBackdrop
import com.personal.albumvault.ui.components.GlassStatusPill
import com.personal.albumvault.ui.components.MAX_PIN_LENGTH
import com.personal.albumvault.ui.components.MIN_PIN_LENGTH
import com.personal.albumvault.ui.components.PinDots
import com.personal.albumvault.ui.components.PinPad
import com.personal.albumvault.ui.components.VercelPrimaryButton
import com.personal.albumvault.ui.components.formatCooldown
import com.personal.albumvault.ui.components.glassBorderBrush
import com.personal.albumvault.ui.components.liquidGlass
import com.personal.albumvault.ui.theme.VaultColors
import com.personal.albumvault.ui.theme.VaultSpacing
import com.personal.albumvault.ui.theme.VaultTextStyles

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
    var shakeCount by remember { mutableIntStateOf(0) }
    val lockedOut = cooldownRemainingMs > 0L

    // Clear partial digits whenever a wrong PIN error or lockout begins.
    LaunchedEffect(errorMessage, lockedOut) {
        if (errorMessage != null || lockedOut) {
            KeyDerivation.zeroize(pinBuf)
            pinLen = 0
        }
        if (errorMessage != null) {
            shakeCount++
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            KeyDerivation.zeroize(pinBuf)
        }
    }

    fun submitPin() {
        if (pinLen >= MIN_PIN_LENGTH && !isBusy && !lockedOut) {
            val copy = pinBuf.copyOfRange(0, pinLen)
            KeyDerivation.zeroize(pinBuf)
            pinLen = 0
            onUnlockWithPin(copy)
        }
    }

    AmbientGlassBackdrop {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .safeDrawingPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = VaultSpacing.Lg, vertical = VaultSpacing.Md),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            // Minimal Vercel-style rounded glass emblem
            Box(
                modifier = Modifier
                    .size(64.dp)
                    .liquidGlass(
                        shape = RoundedCornerShape(20.dp),
                        fillColor = VaultColors.GlassFillElevated,
                        sheenTopColor = Color.White.copy(alpha = 0.22f),
                        borderWidth = 1.dp,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Lock,
                    contentDescription = null,
                    tint = VaultColors.Primary,
                    modifier = Modifier.size(28.dp),
                )
            }

            Spacer(modifier = Modifier.height(VaultSpacing.Md))

            Text(
                text = "Album Vault",
                style = MaterialTheme.typography.displaySmall,
                color = VaultColors.TextPrimary,
            )

            Spacer(modifier = Modifier.height(10.dp))

            GlassStatusPill(
                label = "OFFLINE · AES-256",
                dotColor = VaultColors.Verified,
            )

            Spacer(modifier = Modifier.height(14.dp))

            Text(
                text = if (lockedOut) {
                    "Too many failed attempts"
                } else {
                    "Enter your PIN to unlock"
                },
                style = MaterialTheme.typography.bodyMedium,
                color = VaultColors.TextSecondary,
                textAlign = TextAlign.Center,
            )

            Spacer(modifier = Modifier.height(VaultSpacing.Lg))

            PinDots(
                enteredLength = pinLen,
                minVisibleSlots = 6,
                isError = errorMessage != null || lockedOut,
                shakeTrigger = shakeCount,
            )

            Spacer(modifier = Modifier.height(14.dp))

            Box(
                modifier = Modifier.height(34.dp),
                contentAlignment = Alignment.Center,
            ) {
                when {
                    lockedOut -> {
                        Row(
                            modifier = Modifier
                                .liquidGlass(
                                    shape = RoundedCornerShape(999.dp),
                                    fillColor = VaultColors.ErrorContainer,
                                    sheenTopColor = VaultColors.Error.copy(alpha = 0.14f),
                                    borderWidth = 0.9.dp,
                                    borderBrush = glassBorderBrush(
                                        bright = VaultColors.Error.copy(alpha = 0.55f),
                                        mid = VaultColors.Error.copy(alpha = 0.28f),
                                        dim = VaultColors.Error.copy(alpha = 0.14f),
                                    ),
                                )
                                .padding(horizontal = 14.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center,
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(6.dp)
                                    .clip(CircleShape)
                                    .background(VaultColors.Error),
                            )
                            Spacer(modifier = Modifier.width(7.dp))
                            Text(
                                text = "TRY AGAIN IN ${formatCooldown(cooldownRemainingMs)}",
                                style = VaultTextStyles.MonoAudit.copy(fontWeight = FontWeight.SemiBold),
                                color = VaultColors.Error,
                                maxLines = 1,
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
                }
            }

            if (biometricInvalidatedNote != null) {
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 320.dp)
                        .liquidGlass(
                            shape = RoundedCornerShape(16.dp),
                            fillColor = VaultColors.WarningContainer,
                            sheenTopColor = VaultColors.Warning.copy(alpha = 0.12f),
                            borderWidth = 0.9.dp,
                            borderBrush = glassBorderBrush(
                                bright = VaultColors.Warning.copy(alpha = 0.45f),
                                mid = VaultColors.Warning.copy(alpha = 0.22f),
                                dim = VaultColors.Warning.copy(alpha = 0.10f),
                            ),
                        )
                        .padding(12.dp),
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
                onSubmit = { submitPin() },
                onBiometricClick = onBiometricClick,
            )

            Spacer(modifier = Modifier.height(20.dp))

            // Fixed-height slot prevents vertical keypad shift when digits are entered.
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 288.dp)
                    .height(50.dp),
                contentAlignment = Alignment.Center,
            ) {
                androidx.compose.animation.AnimatedVisibility(
                    visible = pinLen > 0 && !lockedOut,
                    enter = fadeIn() + scaleIn(initialScale = 0.94f),
                    exit = fadeOut() + scaleOut(targetScale = 0.94f),
                ) {
                    VercelPrimaryButton(
                        text = if (isBusy) "Unlocking…" else "Unlock",
                        enabled = !isBusy && !lockedOut && pinLen >= MIN_PIN_LENGTH,
                        onClick = { submitPin() },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }
}
