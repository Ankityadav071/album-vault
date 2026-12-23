package com.personal.albumvault.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.KeyOff
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.personal.albumvault.core.crypto.KeyDerivation
import com.personal.albumvault.ui.components.AmbientGlassBackdrop
import com.personal.albumvault.ui.components.GlassCard
import com.personal.albumvault.ui.components.GlassIconButton
import com.personal.albumvault.ui.components.GlassStatusPill
import com.personal.albumvault.ui.components.MAX_PIN_LENGTH
import com.personal.albumvault.ui.components.MIN_PIN_LENGTH
import com.personal.albumvault.ui.components.PinDots
import com.personal.albumvault.ui.components.PinPad
import com.personal.albumvault.ui.components.VercelPrimaryButton
import com.personal.albumvault.ui.components.liquidGlass
import com.personal.albumvault.ui.theme.VaultColors
import com.personal.albumvault.ui.theme.VaultSpacing
import com.personal.albumvault.ui.theme.VaultTextStyles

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
    var shakeCount by remember { mutableIntStateOf(0) }
    var acknowledgedDataLoss by remember { mutableStateOf(false) }
    var optInBiometric by remember { mutableStateOf(false) }

    LaunchedEffect(setupError) {
        if (setupError != null) {
            KeyDerivation.zeroize(firstPinBuf)
            KeyDerivation.zeroize(confirmPinBuf)
            firstPinLen = 0
            confirmPinLen = 0
            errorText = setupError
            shakeCount++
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

    AmbientGlassBackdrop {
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
                    GlassIconButton(
                        enabled = !isBusy,
                        size = 44.dp,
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
                            tint = VaultColors.TextPrimary,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                } else {
                    Spacer(modifier = Modifier.size(44.dp))
                }
                Spacer(modifier = Modifier.weight(1f))
                OfflineBadge()
                Spacer(modifier = Modifier.weight(1f))
                Spacer(modifier = Modifier.size(44.dp))
            }

            Spacer(modifier = Modifier.height(VaultSpacing.Md))

            SetupStepIndicator(currentStep = step)

            Spacer(modifier = Modifier.height(VaultSpacing.Lg))

            Box(
                modifier = Modifier
                    .size(58.dp)
                    .liquidGlass(
                        shape = RoundedCornerShape(18.dp),
                        fillColor = VaultColors.GlassFillElevated,
                        sheenTopColor = Color.White.copy(alpha = 0.22f),
                        borderWidth = 1.dp,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Shield,
                    contentDescription = null,
                    tint = VaultColors.Primary,
                    modifier = Modifier.size(26.dp),
                )
            }

            Spacer(modifier = Modifier.height(VaultSpacing.Md))

            when (step) {
                SetupStep.CREATE_PIN -> {
                    Text(
                        text = "Set up Album Vault",
                        style = MaterialTheme.typography.displaySmall,
                        color = VaultColors.TextPrimary,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "Create a numeric PIN (4–16 digits). 6+ digits recommended.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = VaultColors.TextSecondary,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(modifier = Modifier.height(VaultSpacing.Lg))

                    PinDots(
                        enteredLength = firstPinLen,
                        minVisibleSlots = 6,
                        isError = errorText != null,
                        shakeTrigger = shakeCount,
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = errorText ?: if (firstPinLen > 0) "$firstPinLen digits" else " ",
                        style = VaultTextStyles.MonoAudit,
                        color = if (errorText != null) VaultColors.Error else VaultColors.TextTertiary,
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
                        style = MaterialTheme.typography.displaySmall,
                        color = VaultColors.TextPrimary,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(modifier = Modifier.height(8.dp))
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
                        shakeTrigger = shakeCount,
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = errorText ?: if (confirmPinLen > 0) "$confirmPinLen digits" else " ",
                        style = VaultTextStyles.MonoAudit,
                        color = if (errorText != null) VaultColors.Error else VaultColors.TextTertiary,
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
                                shakeCount++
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
                        Text(
                            text = "Start over",
                            style = VaultTextStyles.TabularMeta,
                            color = VaultColors.TextSecondary,
                        )
                    }
                }

                SetupStep.ACKNOWLEDGE -> {
                    Text(
                        text = "Confirm safety",
                        style = MaterialTheme.typography.displaySmall,
                        color = VaultColors.TextPrimary,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "Your media is encrypted locally with AES-256-GCM and never leaves your device.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = VaultColors.TextSecondary,
                        textAlign = TextAlign.Center,
                    )

                    Spacer(modifier = Modifier.height(VaultSpacing.Lg))

                    GlassCard(
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = 420.dp),
                        shape = RoundedCornerShape(22.dp),
                        elevated = true,
                    ) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            SafetyChecklistRow(
                                icon = Icons.Rounded.DeleteForever,
                                title = "Uninstall wipes vault",
                                description = "Removing Album Vault permanently deletes all encrypted media stored inside the app sandbox.",
                            )
                            HorizontalDivider(
                                color = VaultColors.OutlineVariant,
                                thickness = 0.8.dp,
                                modifier = Modifier.padding(horizontal = VaultSpacing.Md),
                            )
                            SafetyChecklistRow(
                                icon = Icons.Rounded.KeyOff,
                                title = "Forgotten PIN cannot be reset",
                                description = "There is no cloud account or backdoor. Save an encrypted .vaultbackup file and passphrase for recovery.",
                            )
                            HorizontalDivider(
                                color = VaultColors.OutlineVariant,
                                thickness = 0.8.dp,
                            )
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { acknowledgedDataLoss = !acknowledgedDataLoss }
                                    .padding(horizontal = 12.dp, vertical = 14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Checkbox(
                                    checked = acknowledgedDataLoss,
                                    onCheckedChange = { acknowledgedDataLoss = it },
                                    colors = CheckboxDefaults.colors(
                                        checkedColor = VaultColors.Primary,
                                        checkmarkColor = VaultColors.OnPrimary,
                                        uncheckedColor = VaultColors.TextTertiary,
                                    ),
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = "I understand there is no cloud recovery",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = VaultColors.TextPrimary,
                                )
                            }
                        }
                    }

                    if (biometricAvailable) {
                        Spacer(modifier = Modifier.height(VaultSpacing.Md))
                        GlassCard(
                            modifier = Modifier
                                .fillMaxWidth()
                                .widthIn(max = 420.dp),
                            shape = RoundedCornerShape(22.dp),
                            elevated = optInBiometric,
                            onClick = { optInBiometric = !optInBiometric },
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = VaultSpacing.Md, vertical = 14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(40.dp)
                                        .liquidGlass(
                                            shape = RoundedCornerShape(12.dp),
                                            fillColor = if (optInBiometric) {
                                                VaultColors.Primary.copy(alpha = 0.16f)
                                            } else {
                                                VaultColors.GlassFill
                                            },
                                            borderWidth = 0.8.dp,
                                        ),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Fingerprint,
                                        contentDescription = null,
                                        tint = if (optInBiometric) VaultColors.Primary else VaultColors.TextSecondary,
                                        modifier = Modifier.size(22.dp),
                                    )
                                }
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
                                    colors = SwitchDefaults.colors(
                                        checkedThumbColor = VaultColors.OnPrimary,
                                        checkedTrackColor = VaultColors.Primary,
                                        uncheckedThumbColor = VaultColors.TextSecondary,
                                        uncheckedTrackColor = VaultColors.SurfaceContainerHigh,
                                        uncheckedBorderColor = VaultColors.Outline,
                                    ),
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(VaultSpacing.Xl))

                    VercelPrimaryButton(
                        text = if (isBusy) "Creating vault…" else "Create Vault",
                        enabled = acknowledgedDataLoss && !isBusy && firstPinLen >= MIN_PIN_LENGTH,
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = 420.dp),
                        onClick = {
                            if (firstPinLen < MIN_PIN_LENGTH) {
                                errorText = "Please enter your PIN again."
                                shakeCount++
                                step = SetupStep.CREATE_PIN
                                return@VercelPrimaryButton
                            }
                            val pinCopy = firstPinBuf.copyOfRange(0, firstPinLen)
                            KeyDerivation.zeroize(firstPinBuf)
                            KeyDerivation.zeroize(confirmPinBuf)
                            firstPinLen = 0
                            confirmPinLen = 0
                            onCreateVault(pinCopy, optInBiometric)
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun SetupStepIndicator(currentStep: SetupStep) {
    val steps = listOf(
        SetupStep.CREATE_PIN to "01 PIN",
        SetupStep.CONFIRM_PIN to "02 Confirm",
        SetupStep.ACKNOWLEDGE to "03 Confirm Safety",
    )
    val currentIndex = steps.indexOfFirst { it.first == currentStep }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        steps.forEachIndexed { index, (_, label) ->
            val isActive = index == currentIndex
            val isDone = index < currentIndex
            val fillColor by animateColorAsState(
                targetValue = when {
                    isActive -> VaultColors.GlassFillActive
                    isDone -> VaultColors.GlassFill
                    else -> Color.Transparent
                },
                animationSpec = tween(180),
                label = "stepPillFill",
            )
            val dotColor = when {
                isDone -> VaultColors.Verified
                isActive -> VaultColors.Primary
                else -> VaultColors.TextTertiary.copy(alpha = 0.45f)
            }
            val textColor = when {
                isActive -> VaultColors.TextPrimary
                isDone -> VaultColors.TextSecondary
                else -> VaultColors.TextTertiary
            }

            Row(
                modifier = Modifier
                    .liquidGlass(
                        shape = RoundedCornerShape(999.dp),
                        fillColor = fillColor,
                        sheenTopColor = if (isActive) Color.White.copy(alpha = 0.16f) else Color.Transparent,
                        borderWidth = 0.8.dp,
                    )
                    .padding(horizontal = 8.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(5.dp)
                        .clip(CircleShape)
                        .background(dotColor),
                )
                Text(
                    text = label,
                    style = VaultTextStyles.MonoAudit.copy(
                        fontWeight = if (isActive) FontWeight.SemiBold else FontWeight.Medium,
                    ),
                    color = textColor,
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }
    }
}

@Composable
private fun SafetyChecklistRow(
    icon: ImageVector,
    title: String,
    description: String,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(VaultSpacing.Md),
        verticalAlignment = Alignment.Top,
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .liquidGlass(
                    shape = RoundedCornerShape(10.dp),
                    fillColor = VaultColors.GlassFill,
                    borderWidth = 0.8.dp,
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = VaultColors.Warning,
                modifier = Modifier.size(18.dp),
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = VaultColors.TextPrimary,
            )
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = VaultColors.TextSecondary,
            )
        }
    }
}

@Composable
fun OfflineBadge(modifier: Modifier = Modifier) {
    GlassStatusPill(
        label = "ZERO INTERNET PERMISSION",
        modifier = modifier,
        dotColor = VaultColors.Verified,
    )
}
