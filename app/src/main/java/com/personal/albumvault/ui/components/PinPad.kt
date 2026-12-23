package com.personal.albumvault.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Backspace
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.personal.albumvault.ui.theme.VaultColors

const val MIN_PIN_LENGTH = 4
const val MAX_PIN_LENGTH = 12

@Composable
fun PinDots(
    enteredLength: Int,
    minVisibleSlots: Int = 6,
    isError: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val slotCount = maxOf(minVisibleSlots, enteredLength).coerceAtMost(MAX_PIN_LENGTH)
    val filledColor by animateColorAsState(
        targetValue = if (isError) VaultColors.Error else VaultColors.Primary,
        label = "pinDotColor",
    )
    Row(
        modifier = modifier
            .height(28.dp)
            .semantics {
                contentDescription = "$enteredLength digits entered"
            },
        horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        repeat(slotCount) { index ->
            val filled = index < enteredLength
            Box(
                modifier = Modifier
                    .size(if (slotCount > 8) 11.dp else 13.dp)
                    .clip(CircleShape)
                    .background(if (filled) filledColor else Color.Transparent)
                    .border(
                        width = 1.5.dp,
                        color = when {
                            isError -> VaultColors.Error
                            filled -> filledColor
                            else -> VaultColors.Outline
                        },
                        shape = CircleShape,
                    ),
            )
        }
    }
}

@Composable
fun PinPad(
    enabled: Boolean,
    submitEnabled: Boolean,
    showBackspace: Boolean,
    showBiometric: Boolean,
    onDigit: (Char) -> Unit,
    onBackspace: () -> Unit,
    onSubmit: () -> Unit,
    onBiometricClick: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val haptics = LocalHapticFeedback.current
    Column(
        modifier = modifier
            .fillMaxWidth()
            .widthIn(max = 312.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        val rows = listOf(
            listOf('1', '2', '3'),
            listOf('4', '5', '6'),
            listOf('7', '8', '9'),
        )
        rows.forEach { row ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                row.forEach { digit ->
                    DigitKey(
                        digit = digit,
                        enabled = enabled,
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onDigit(digit)
                        },
                    )
                }
            }
        }

        // Bottom row: Biometric (or Backspace) | 0 | Submit (or Backspace)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            when {
                showBiometric && !showBackspace -> {
                    ActionKey(
                        enabled = enabled,
                        contentDescription = "Unlock with fingerprint",
                        containerColor = VaultColors.PrimaryContainer.copy(alpha = 0.6f),
                        contentColor = VaultColors.Primary,
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            onBiometricClick()
                        },
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Fingerprint,
                            contentDescription = null,
                            modifier = Modifier.size(30.dp),
                        )
                    }
                }
                showBackspace -> {
                    ActionKey(
                        enabled = enabled,
                        contentDescription = "Backspace",
                        containerColor = Color.Transparent,
                        contentColor = VaultColors.TextSecondary,
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onBackspace()
                        },
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.Backspace,
                            contentDescription = null,
                            modifier = Modifier.size(24.dp),
                        )
                    }
                }
                else -> {
                    Spacer(modifier = Modifier.size(72.dp))
                }
            }

            DigitKey(
                digit = '0',
                enabled = enabled,
                onClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onDigit('0')
                },
            )

            ActionKey(
                enabled = enabled && submitEnabled,
                contentDescription = "Confirm PIN",
                containerColor = if (enabled && submitEnabled) {
                    VaultColors.Primary
                } else {
                    VaultColors.SurfaceContainerHigh
                },
                contentColor = if (enabled && submitEnabled) {
                    VaultColors.OnPrimary
                } else {
                    VaultColors.TextSecondary.copy(alpha = 0.45f)
                },
                onClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    onSubmit()
                },
            ) {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = null,
                    modifier = Modifier.size(28.dp),
                )
            }
        }
        if (showBiometric && showBackspace) {
            Spacer(modifier = Modifier.height(2.dp))
            Surface(
                modifier = Modifier
                    .clip(CircleShape)
                    .clickable(
                        enabled = enabled,
                        role = Role.Button,
                        onClick = onBiometricClick,
                    ),
                color = VaultColors.SurfaceContainer,
                shape = CircleShape,
                border = BorderStroke(1.dp, VaultColors.OutlineVariant),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Fingerprint,
                        contentDescription = "Unlock with fingerprint",
                        tint = VaultColors.Primary,
                        modifier = Modifier.size(20.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Use fingerprint",
                        style = MaterialTheme.typography.labelLarge,
                        color = VaultColors.TextPrimary,
                    )
                }
            }
        }
    }
}

@Composable
private fun DigitKey(
    digit: Char,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    Surface(
        modifier = Modifier
            .size(72.dp)
            .alpha(if (enabled) 1f else 0.45f)
            .clip(CircleShape)
            .clickable(
                enabled = enabled,
                role = Role.Button,
                interactionSource = interactionSource,
                indication = ripple(bounded = true),
                onClick = onClick,
            ),
        shape = CircleShape,
        color = VaultColors.SurfaceContainer,
        border = BorderStroke(1.dp, VaultColors.OutlineVariant),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                text = digit.toString(),
                fontSize = 26.sp,
                fontWeight = FontWeight.Medium,
                color = VaultColors.TextPrimary,
            )
        }
    }
}

@Composable
private fun ActionKey(
    enabled: Boolean,
    contentDescription: String,
    containerColor: Color,
    contentColor: Color,
    onClick: () -> Unit,
    content: @Composable () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    Surface(
        modifier = Modifier
            .size(72.dp)
            .alpha(if (enabled) 1f else 0.5f)
            .clip(CircleShape)
            .semantics { this.contentDescription = contentDescription }
            .clickable(
                enabled = enabled,
                role = Role.Button,
                interactionSource = interactionSource,
                indication = ripple(bounded = true),
                onClick = onClick,
            ),
        shape = CircleShape,
        color = containerColor,
        contentColor = contentColor,
    ) {
        Box(contentAlignment = Alignment.Center) {
            content()
        }
    }
}

fun formatCooldown(remainingMs: Long): String {
    val totalSec = ((remainingMs + 999L) / 1_000L).coerceAtLeast(0L)
    val minutes = totalSec / 60L
    val seconds = totalSec % 60L
    return if (minutes > 0L) {
        "%d:%02d".format(minutes, seconds)
    } else {
        "${seconds}s"
    }
}
