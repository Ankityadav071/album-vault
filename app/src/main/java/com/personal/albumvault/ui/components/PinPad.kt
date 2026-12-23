package com.personal.albumvault.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Backspace
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.personal.albumvault.ui.theme.VaultColors
import com.personal.albumvault.ui.theme.VaultTextStyles

const val MIN_PIN_LENGTH = 4
const val MAX_PIN_LENGTH = 16

@Composable
fun PinDots(
    enteredLength: Int,
    minVisibleSlots: Int = 6,
    isError: Boolean = false,
    modifier: Modifier = Modifier,
    shakeTrigger: Int = 0,
) {
    val slotCount = maxOf(minVisibleSlots, enteredLength).coerceAtMost(MAX_PIN_LENGTH)
    val dotSpacing = when {
        slotCount <= 8 -> 14.dp
        slotCount <= 12 -> 10.dp
        else -> 7.dp
    }
    val dotSize = when {
        slotCount <= 8 -> 13.dp
        slotCount <= 12 -> 10.dp
        else -> 8.dp
    }
    val filledColor by animateColorAsState(
        targetValue = if (isError) VaultColors.Error else VaultColors.Primary,
        animationSpec = tween(160),
        label = "pinDotColor",
    )
    val shakeOffset = remember { Animatable(0f) }
    val shakeAmplitudePx = with(LocalDensity.current) { 16.dp.toPx() }

    LaunchedEffect(isError, shakeTrigger) {
        if (isError) {
            shakeOffset.snapTo(shakeAmplitudePx)
            shakeOffset.animateTo(
                targetValue = 0f,
                animationSpec = spring(
                    dampingRatio = 0.22f,
                    stiffness = 1050f,
                ),
            )
        }
    }

    Column(
        modifier = modifier.semantics {
            contentDescription = "$enteredLength of $MAX_PIN_LENGTH digits entered"
        },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(
            modifier = Modifier
                .height(32.dp)
                .graphicsLayer {
                    translationX = shakeOffset.value
                },
            horizontalArrangement = Arrangement.spacedBy(dotSpacing, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            repeat(slotCount) { index ->
                val filled = index < enteredLength
                val dotScale by animateFloatAsState(
                    targetValue = if (filled) 1.0f else 0.82f,
                    animationSpec = spring(
                        dampingRatio = 0.48f,
                        stiffness = Spring.StiffnessMedium,
                    ),
                    label = "pinDotScale",
                )
                val glowAlpha by animateFloatAsState(
                    targetValue = if (filled) 0.42f else 0f,
                    animationSpec = tween(180),
                    label = "pinDotGlow",
                )

                Box(
                    modifier = Modifier
                        .size(dotSize)
                        .drawBehind {
                            if (glowAlpha > 0f) {
                                drawCircle(
                                    brush = Brush.radialGradient(
                                        colors = listOf(
                                            filledColor.copy(alpha = glowAlpha),
                                            Color.Transparent,
                                        ),
                                        radius = size.maxDimension * 1.35f,
                                    ),
                                    radius = size.maxDimension * 1.35f,
                                )
                            }
                        }
                        .graphicsLayer {
                            scaleX = dotScale
                            scaleY = dotScale
                        }
                        .clip(CircleShape)
                        .background(
                            if (filled) filledColor else VaultColors.GlassFill,
                            CircleShape,
                        )
                        .border(
                            width = if (filled) 0.8.dp else 1.1.dp,
                            color = when {
                                isError -> VaultColors.Error
                                filled -> Color.White.copy(alpha = 0.9f)
                                else -> VaultColors.GlassBorderBright.copy(alpha = 0.55f)
                            },
                            shape = CircleShape,
                        ),
                )
            }
        }
        if (enteredLength > 8) {
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "$enteredLength / $MAX_PIN_LENGTH",
                style = VaultTextStyles.MonoAudit,
                color = if (enteredLength == MAX_PIN_LENGTH) VaultColors.Primary else VaultColors.TextTertiary,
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
            .widthIn(max = 288.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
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

        // Bottom row: Biometric (or Backspace) | 0 | Submit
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
                        fillColor = VaultColors.GlassFillElevated,
                        pressedFillColor = VaultColors.GlassFillPressed,
                        contentColor = VaultColors.Primary,
                        borderBrush = glassBorderBrush(),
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
                        fillColor = VaultColors.GlassFill.copy(alpha = 0.05f),
                        pressedFillColor = VaultColors.GlassFillActive,
                        contentColor = VaultColors.TextSecondary,
                        borderBrush = glassBorderBrush(
                            bright = VaultColors.GlassBorderMid,
                            mid = VaultColors.GlassBorderDim,
                            dim = Color.Transparent,
                        ),
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onBackspace()
                        },
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.Backspace,
                            contentDescription = null,
                            modifier = Modifier.size(22.dp),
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

            val canSubmit = enabled && submitEnabled
            ActionKey(
                enabled = canSubmit,
                contentDescription = "Confirm PIN",
                fillColor = if (canSubmit) VaultColors.Primary else VaultColors.GlassFill,
                pressedFillColor = if (canSubmit) Color(0xFFE4E4E7) else VaultColors.GlassFill,
                sheenTopColor = if (canSubmit) Color.White.copy(alpha = 0.35f) else VaultColors.GlassSheenTop,
                contentColor = if (canSubmit) VaultColors.OnPrimary else VaultColors.TextTertiary.copy(alpha = 0.5f),
                borderBrush = if (canSubmit) {
                    glassBorderBrush(
                        bright = Color.White,
                        mid = Color.White.copy(alpha = 0.7f),
                        dim = Color.White.copy(alpha = 0.45f),
                    )
                } else {
                    glassBorderBrush(
                        bright = VaultColors.GlassBorderMid,
                        mid = VaultColors.GlassBorderDim,
                        dim = VaultColors.GlassBorderDim,
                    )
                },
                onClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    onSubmit()
                },
            ) {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = null,
                    modifier = Modifier.size(26.dp),
                )
            }
        }

        if (showBiometric && showBackspace) {
            BiometricPillButton(
                enabled = enabled,
                onClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    onBiometricClick()
                },
            )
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
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled) 0.92f else 1f,
        animationSpec = spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessMedium),
        label = "digitKeyScale",
    )
    val fillColor by animateColorAsState(
        targetValue = if (pressed && enabled) VaultColors.GlassFillPressed else VaultColors.GlassFillElevated,
        animationSpec = tween(90),
        label = "digitKeyFill",
    )

    Box(
        modifier = Modifier
            .size(72.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                alpha = if (enabled) 1f else 0.4f
            }
            .liquidGlass(
                shape = CircleShape,
                fillColor = fillColor,
                sheenTopColor = if (pressed && enabled) Color.White.copy(alpha = 0.28f) else VaultColors.GlassSheenTop,
                borderWidth = 0.9.dp,
            )
            .clickable(
                enabled = enabled,
                role = Role.Button,
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = digit.toString(),
            style = TextStyle(
                fontSize = 27.sp,
                lineHeight = 32.sp,
                fontWeight = FontWeight.Normal,
                fontFeatureSettings = "tnum",
                color = if (pressed && enabled) Color.White else VaultColors.TextPrimary,
            ),
        )
    }
}

@Composable
private fun ActionKey(
    enabled: Boolean,
    contentDescription: String,
    fillColor: Color,
    pressedFillColor: Color,
    contentColor: Color,
    borderBrush: Brush,
    sheenTopColor: Color = VaultColors.GlassSheenTop,
    onClick: () -> Unit,
    content: @Composable () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled) 0.92f else 1f,
        animationSpec = spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessMedium),
        label = "actionKeyScale",
    )
    val animatedFill by animateColorAsState(
        targetValue = if (pressed && enabled) pressedFillColor else fillColor,
        animationSpec = tween(90),
        label = "actionKeyFill",
    )

    Box(
        modifier = Modifier
            .size(72.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                alpha = if (enabled) 1f else 0.5f
            }
            .liquidGlass(
                shape = CircleShape,
                fillColor = animatedFill,
                sheenTopColor = if (pressed && enabled) Color.White.copy(alpha = 0.28f) else sheenTopColor,
                borderWidth = 0.9.dp,
                borderBrush = borderBrush,
            )
            .semantics { this.contentDescription = contentDescription }
            .clickable(
                enabled = enabled,
                role = Role.Button,
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        CompositionLocalProvider(LocalContentColor provides contentColor) {
            content()
        }
    }
}

@Composable
private fun BiometricPillButton(
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled) 0.95f else 1f,
        animationSpec = spring(dampingRatio = 0.6f, stiffness = Spring.StiffnessMedium),
        label = "bioPillScale",
    )

    Row(
        modifier = Modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                alpha = if (enabled) 1f else 0.4f
            }
            .liquidGlass(
                shape = RoundedCornerShape(999.dp),
                fillColor = if (pressed && enabled) VaultColors.GlassFillPressed else VaultColors.GlassFillElevated,
                borderWidth = 0.85.dp,
            )
            .clickable(
                enabled = enabled,
                role = Role.Button,
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
            )
            .padding(horizontal = 18.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        Icon(
            imageVector = Icons.Rounded.Fingerprint,
            contentDescription = "Unlock with fingerprint",
            tint = VaultColors.Primary,
            modifier = Modifier.size(18.dp),
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = "Use fingerprint",
            style = VaultTextStyles.TabularMeta.copy(fontWeight = FontWeight.Medium),
            color = VaultColors.TextPrimary,
        )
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
