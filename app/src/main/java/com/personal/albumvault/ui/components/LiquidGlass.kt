package com.personal.albumvault.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.personal.albumvault.ui.theme.VaultColors
import com.personal.albumvault.ui.theme.VaultTextStyles
import kotlin.math.min

/**
 * Diagonal light-catching hairline border simulating Apple Liquid Glass refraction.
 */
fun glassBorderBrush(
    bright: Color = VaultColors.GlassBorderBright,
    mid: Color = VaultColors.GlassBorderMid,
    dim: Color = VaultColors.GlassBorderDim,
): Brush = Brush.linearGradient(
    colors = listOf(bright, mid, dim, mid.copy(alpha = mid.alpha * 0.6f)),
    start = Offset.Zero,
    end = Offset(Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY),
)

/**
 * Translucent glass modifier with specular inner sheen and crisp 0.9dp diagonal rim.
 */
fun Modifier.liquidGlass(
    shape: Shape = RoundedCornerShape(22.dp),
    fillColor: Color = VaultColors.GlassFill,
    sheenTopColor: Color = VaultColors.GlassSheenTop,
    borderWidth: Dp = 0.9.dp,
    borderBrush: Brush = glassBorderBrush(),
): Modifier = this
    .clip(shape)
    .background(fillColor, shape)
    .drawBehind {
        drawRect(
            brush = Brush.verticalGradient(
                0f to sheenTopColor,
                0.48f to Color.Transparent,
                1f to Color.White.copy(alpha = 0.02f),
            ),
        )
    }
    .border(borderWidth, borderBrush, shape)

/**
 * Atmospheric pure-OLED obsidian canvas with restrained Vercel/Apple radial depth orbs
 * so translucent glass panels genuinely catch soft light without neon glare.
 */
@Composable
fun AmbientGlassBackdrop(
    modifier: Modifier = Modifier,
    accentGlow: Boolean = true,
    content: @Composable BoxScope.() -> Unit,
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(VaultColors.Background),
    ) {
        if (accentGlow) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val maxDim = min(size.width, size.height)
                // Top-left cool crystal aura
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(VaultColors.AmbientGlowCool, Color.Transparent),
                        center = Offset(size.width * 0.12f, size.height * 0.08f),
                        radius = maxDim * 0.95f,
                    ),
                    radius = maxDim * 0.95f,
                    center = Offset(size.width * 0.12f, size.height * 0.08f),
                )
                // Mid-right subtle silver Vercel sheen
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(VaultColors.AmbientGlowSilver, Color.Transparent),
                        center = Offset(size.width * 0.92f, size.height * 0.28f),
                        radius = maxDim * 0.85f,
                    ),
                    radius = maxDim * 0.85f,
                    center = Offset(size.width * 0.92f, size.height * 0.28f),
                )
                // Lower-center restrained indigo depth
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(VaultColors.AmbientGlowIndigo, Color.Transparent),
                        center = Offset(size.width * 0.48f, size.height * 0.92f),
                        radius = maxDim * 1.05f,
                    ),
                    radius = maxDim * 1.05f,
                    center = Offset(size.width * 0.48f, size.height * 0.92f),
                )
                // Ultra-faint Vercel precision dot grid overlay
                val step = 36.dp.toPx()
                val dotColor = Color.White.copy(alpha = 0.032f)
                var y = step * 0.5f
                while (y < size.height) {
                    var x = step * 0.5f
                    while (x < size.width) {
                        drawCircle(
                            color = dotColor,
                            radius = 1.dp.toPx(),
                            center = Offset(x, y),
                        )
                        x += step
                    }
                    y += step
                }
            }
        }
        content()
    }
}

/**
 * Reusable Liquid Glass card container.
 */
@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(22.dp),
    elevated: Boolean = false,
    onClick: (() -> Unit)? = null,
    content: @Composable BoxScope.() -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && onClick != null) 0.975f else 1f,
        animationSpec = spring(dampingRatio = 0.65f, stiffness = Spring.StiffnessMediumLow),
        label = "glassCardScale",
    )
    val fill = when {
        pressed && onClick != null -> VaultColors.GlassFillPressed
        elevated -> VaultColors.GlassFillElevated
        else -> VaultColors.GlassFill
    }

    val clickableMod = if (onClick != null) {
        Modifier.clickable(
            interactionSource = interactionSource,
            indication = null,
            onClick = onClick,
        )
    } else {
        Modifier
    }

    Box(
        modifier = modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .liquidGlass(shape = shape, fillColor = fill)
            .then(clickableMod),
        content = content,
    )
}

/**
 * Circular Liquid Glass icon button (minimum 44–48dp touch target) with spring press physics.
 */
@Composable
fun GlassIconButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 44.dp,
    enabled: Boolean = true,
    fillColor: Color = VaultColors.GlassFillElevated,
    contentColor: Color = VaultColors.TextPrimary,
    content: @Composable BoxScope.() -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled) 0.91f else 1f,
        animationSpec = spring(dampingRatio = 0.6f, stiffness = Spring.StiffnessMedium),
        label = "glassIconScale",
    )
    Box(
        modifier = modifier
            .size(size)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                alpha = if (enabled) 1f else 0.4f
            }
            .liquidGlass(
                shape = CircleShape,
                fillColor = if (pressed && enabled) VaultColors.GlassFillPressed else fillColor,
            )
            .clickable(
                enabled = enabled,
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

/**
 * Floating translucent capsule dock (for bottom navigation, multi-select actions, and viewer controls).
 */
@Composable
fun GlassBottomDock(
    modifier: Modifier = Modifier,
    horizontalArrangement: Arrangement.Horizontal = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
    content: @Composable RowScope.() -> Unit,
) {
    Row(
        modifier = modifier
            .liquidGlass(
                shape = RoundedCornerShape(999.dp),
                fillColor = VaultColors.GlassFillDark,
                sheenTopColor = Color.White.copy(alpha = 0.14f),
                borderWidth = 1.dp,
                borderBrush = glassBorderBrush(
                    bright = Color.White.copy(alpha = 0.28f),
                    mid = Color.White.copy(alpha = 0.12f),
                    dim = Color.White.copy(alpha = 0.06f),
                ),
            )
            .padding(horizontal = 8.dp, vertical = 6.dp),
        horizontalArrangement = horizontalArrangement,
        verticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}

/**
 * Vercel-inspired crisp monochrome status pill with glowing 6dp indicator dot.
 */
@Composable
fun GlassStatusPill(
    label: String,
    modifier: Modifier = Modifier,
    dotColor: Color = VaultColors.Verified,
    textColor: Color = VaultColors.TextPrimary,
) {
    Row(
        modifier = modifier
            .liquidGlass(
                shape = RoundedCornerShape(999.dp),
                fillColor = VaultColors.GlassFill,
                sheenTopColor = Color.White.copy(alpha = 0.10f),
                borderWidth = 0.8.dp,
            )
            .padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        Box(
            modifier = Modifier
                .size(6.dp)
                .clip(CircleShape)
                .background(dotColor),
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = label,
            style = VaultTextStyles.GlassBadge,
            color = textColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * Selectable Liquid Glass filter chip pill (used for sorting and quick filters).
 */
@Composable
fun GlassFilterPill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    count: Int? = null,
) {
    val bgColor by animateColorAsState(
        targetValue = if (selected) VaultColors.Primary else VaultColors.GlassFill,
        animationSpec = tween(160),
        label = "pillBg",
    )
    val fgColor by animateColorAsState(
        targetValue = if (selected) VaultColors.OnPrimary else VaultColors.TextSecondary,
        animationSpec = tween(160),
        label = "pillFg",
    )
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.94f else 1f,
        animationSpec = spring(dampingRatio = 0.65f, stiffness = Spring.StiffnessMedium),
        label = "pillScale",
    )

    Row(
        modifier = modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .height(34.dp)
            .liquidGlass(
                shape = RoundedCornerShape(999.dp),
                fillColor = bgColor,
                sheenTopColor = if (selected) Color.White.copy(alpha = 0.25f) else VaultColors.GlassSheenTop,
                borderWidth = 0.8.dp,
            )
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
            )
            .padding(horizontal = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            color = fgColor,
            style = VaultTextStyles.TabularMeta.copy(
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            ),
            maxLines = 1,
        )
        if (count != null) {
            Spacer(modifier = Modifier.width(5.dp))
            Text(
                text = count.toString(),
                color = if (selected) VaultColors.OnPrimary.copy(alpha = 0.68f) else VaultColors.TextTertiary,
                style = VaultTextStyles.MonoAudit,
                maxLines = 1,
            )
        }
    }
}

/**
 * Apple-style sliding pill segmented control with spring-animated active thumb.
 */
@Composable
fun GlassSegmentedControl(
    options: List<String>,
    selectedIndex: Int,
    onSelected: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (options.isEmpty()) return
    val clampedIndex = selectedIndex.coerceIn(0, options.lastIndex)

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .height(42.dp)
            .liquidGlass(
                shape = RoundedCornerShape(999.dp),
                fillColor = VaultColors.GlassFill,
                sheenTopColor = Color.White.copy(alpha = 0.06f),
                borderWidth = 0.8.dp,
            )
            .padding(3.dp),
    ) {
        val segmentWidth = maxWidth / options.size
        val indicatorOffset by animateDpAsState(
            targetValue = segmentWidth * clampedIndex,
            animationSpec = spring(dampingRatio = 0.78f, stiffness = Spring.StiffnessMedium),
            label = "segmentOffset",
        )

        Box(
            modifier = Modifier
                .offset(x = indicatorOffset)
                .width(segmentWidth)
                .fillMaxHeight()
                .liquidGlass(
                    shape = RoundedCornerShape(999.dp),
                    fillColor = VaultColors.Primary,
                    sheenTopColor = Color.White.copy(alpha = 0.30f),
                    borderWidth = 0.6.dp,
                ),
        )

        Row(modifier = Modifier.fillMaxSize()) {
            options.forEachIndexed { index, title ->
                val isSelected = index == clampedIndex
                val textColor by animateColorAsState(
                    targetValue = if (isSelected) VaultColors.OnPrimary else VaultColors.TextSecondary,
                    animationSpec = tween(140),
                    label = "segmentText",
                )
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(999.dp))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = { onSelected(index) },
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = title,
                        color = textColor,
                        style = VaultTextStyles.TabularMeta.copy(
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

/**
 * Primary high-contrast Vercel white pill CTA button with tactile spring scale.
 */
@Composable
fun VercelPrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    leadingIcon: (@Composable () -> Unit)? = null,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled) 0.965f else 1f,
        animationSpec = spring(dampingRatio = 0.65f, stiffness = Spring.StiffnessMedium),
        label = "primaryBtnScale",
    )
    Row(
        modifier = modifier
            .height(50.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                alpha = if (enabled) 1f else 0.35f
            }
            .clip(RoundedCornerShape(999.dp))
            .background(if (pressed && enabled) Color(0xFFE4E4E7) else VaultColors.Primary)
            .clickable(
                enabled = enabled,
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
            )
            .padding(horizontal = 22.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (leadingIcon != null) {
            CompositionLocalProvider(LocalContentColor provides VaultColors.OnPrimary) {
                leadingIcon()
            }
            Spacer(modifier = Modifier.width(8.dp))
        }
        Text(
            text = text,
            color = VaultColors.OnPrimary,
            style = VaultTextStyles.TabularMeta.copy(
                fontWeight = FontWeight.SemiBold,
            ),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * Secondary translucent glass pill button.
 */
@Composable
fun GlassSecondaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    contentColor: Color = VaultColors.TextPrimary,
    leadingIcon: (@Composable () -> Unit)? = null,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled) 0.965f else 1f,
        animationSpec = spring(dampingRatio = 0.65f, stiffness = Spring.StiffnessMedium),
        label = "secondaryBtnScale",
    )
    Row(
        modifier = modifier
            .height(50.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                alpha = if (enabled) 1f else 0.4f
            }
            .liquidGlass(
                shape = RoundedCornerShape(999.dp),
                fillColor = if (pressed && enabled) VaultColors.GlassFillPressed else VaultColors.GlassFillElevated,
            )
            .clickable(
                enabled = enabled,
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
            )
            .padding(horizontal = 20.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (leadingIcon != null) {
            CompositionLocalProvider(LocalContentColor provides contentColor) {
                leadingIcon()
            }
            Spacer(modifier = Modifier.width(8.dp))
        }
        Text(
            text = text,
            color = contentColor,
            style = VaultTextStyles.TabularMeta.copy(
                fontWeight = FontWeight.Medium,
            ),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

fun formatVaultBytes(bytes: Long): String {
    if (bytes < 1024L) return "$bytes B"
    val kb = bytes / 1024.0
    if (kb < 1024.0) return String.format(java.util.Locale.US, "%.1f KB", kb)
    val mb = kb / 1024.0
    if (mb < 1024.0) return String.format(java.util.Locale.US, "%.1f MB", mb)
    val gb = mb / 1024.0
    return String.format(java.util.Locale.US, "%.2f GB", gb)
}

fun formatDurationBadge(durationMs: Long): String {
    val totalSeconds = (durationMs / 1000L).coerceAtLeast(0L)
    val hours = totalSeconds / 3600L
    val minutes = (totalSeconds % 3600L) / 60L
    val seconds = totalSeconds % 60L
    return if (hours > 0L) {
        String.format(java.util.Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format(java.util.Locale.US, "%d:%02d", minutes, seconds)
    }
}
