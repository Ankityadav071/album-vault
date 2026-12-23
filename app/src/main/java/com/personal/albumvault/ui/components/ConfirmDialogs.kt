package com.personal.albumvault.ui.components

import androidx.compose.animation.animateColorAsState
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
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.personal.albumvault.core.model.VaultAlbum
import com.personal.albumvault.core.storage.BackupArchive
import com.personal.albumvault.ui.theme.VaultColors
import com.personal.albumvault.ui.theme.VaultTextStyles

@Composable
private fun VaultGlassDialog(
    title: String,
    onDismiss: () -> Unit,
    confirmContent: @Composable () -> Unit,
    dismissLabel: String = "Cancel",
    content: @Composable ColumnScope.() -> Unit,
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .widthIn(max = 420.dp)
                .heightIn(max = 640.dp)
                .liquidGlass(
                    shape = RoundedCornerShape(26.dp),
                    fillColor = VaultColors.GlassFillDark,
                    sheenTopColor = Color.White.copy(alpha = 0.14f),
                    borderWidth = 1.dp,
                    borderBrush = glassBorderBrush(
                        bright = Color.White.copy(alpha = 0.28f),
                        mid = Color.White.copy(alpha = 0.12f),
                        dim = Color.White.copy(alpha = 0.06f),
                    ),
                )
                .padding(top = 22.dp, bottom = 18.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.headlineSmall,
                color = VaultColors.TextPrimary,
                modifier = Modifier.padding(horizontal = 22.dp),
            )

            Spacer(modifier = Modifier.height(14.dp))

            HorizontalDivider(
                color = VaultColors.OutlineVariant,
                thickness = 0.8.dp,
            )

            Column(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 22.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                content = content,
            )

            HorizontalDivider(
                color = VaultColors.OutlineVariant,
                thickness = 0.8.dp,
            )

            Spacer(modifier = Modifier.height(14.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                GlassSecondaryButton(
                    text = dismissLabel,
                    onClick = onDismiss,
                    modifier = Modifier.height(44.dp),
                )
                confirmContent()
            }
        }
    }
}

@Composable
private fun DestructivePillButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled) 0.965f else 1f,
        animationSpec = spring(dampingRatio = 0.65f, stiffness = Spring.StiffnessMedium),
        label = "destructiveBtnScale",
    )
    val bgColor by animateColorAsState(
        targetValue = if (pressed && enabled) Color(0xFFFF6961) else VaultColors.Error,
        animationSpec = tween(90),
        label = "destructiveBtnBg",
    )

    Row(
        modifier = modifier
            .height(44.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                alpha = if (enabled) 1f else 0.35f
            }
            .clip(RoundedCornerShape(999.dp))
            .background(bgColor)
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
        Text(
            text = text,
            color = VaultColors.OnError,
            style = VaultTextStyles.TabularMeta.copy(fontWeight = FontWeight.SemiBold),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun vaultTextFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedContainerColor = Color(0x14FFFFFF),
    unfocusedContainerColor = Color(0x0BFFFFFF),
    disabledContainerColor = Color(0x06FFFFFF),
    focusedBorderColor = VaultColors.Primary,
    unfocusedBorderColor = VaultColors.GlassBorderMid,
    disabledBorderColor = VaultColors.OutlineVariant,
    focusedLabelColor = VaultColors.Primary,
    unfocusedLabelColor = VaultColors.TextSecondary,
    disabledLabelColor = VaultColors.TextTertiary,
    focusedTextColor = VaultColors.TextPrimary,
    unfocusedTextColor = VaultColors.TextPrimary,
    disabledTextColor = VaultColors.TextTertiary,
    cursorColor = VaultColors.Primary,
    focusedTrailingIconColor = VaultColors.TextSecondary,
    unfocusedTrailingIconColor = VaultColors.TextTertiary,
)

@Composable
private fun GlassRadioOption(
    selected: Boolean,
    label: String,
    subtitle: String? = null,
    labelColor: Color = VaultColors.TextPrimary,
    accentColor: Color = VaultColors.Primary,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val bgColor by animateColorAsState(
        targetValue = if (selected) VaultColors.GlassFillActive else VaultColors.GlassFill,
        animationSpec = tween(140),
        label = "radioRowBg",
    )
    val borderColor by animateColorAsState(
        targetValue = if (selected) accentColor.copy(alpha = 0.55f) else VaultColors.OutlineVariant,
        animationSpec = tween(140),
        label = "radioRowBorder",
    )

    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(bgColor, RoundedCornerShape(14.dp))
            .border(0.9.dp, borderColor, RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(18.dp)
                .clip(CircleShape)
                .border(
                    width = if (selected) 1.5.dp else 1.2.dp,
                    color = if (selected) accentColor else VaultColors.TextTertiary,
                    shape = CircleShape,
                ),
            contentAlignment = Alignment.Center,
        ) {
            if (selected) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(accentColor),
                )
            }
        }
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyLarge,
                color = labelColor,
            )
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = VaultColors.TextSecondary,
                )
            }
        }
    }
}

@Composable
fun AlbumNameDialog(
    title: String,
    confirmLabel: String,
    initialName: String = "",
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var name by remember(initialName) { mutableStateOf(initialName) }
    val trimmed = name.trim()

    VaultGlassDialog(
        title = title,
        onDismiss = onDismiss,
        confirmContent = {
            VercelPrimaryButton(
                text = confirmLabel,
                enabled = trimmed.isNotEmpty(),
                onClick = { onConfirm(trimmed) },
                modifier = Modifier.height(44.dp),
            )
        },
    ) {
        OutlinedTextField(
            value = name,
            onValueChange = { if (it.length <= 60) name = it },
            label = { Text("Album name") },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            colors = vaultTextFieldColors(),
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
fun DeleteAlbumDialog(
    albumName: String,
    itemCount: Int,
    otherAlbums: List<VaultAlbum>,
    onMoveAndDelete: (targetAlbumId: String) -> Unit,
    onDeleteAll: () -> Unit,
    onDismiss: () -> Unit,
) {
    var deleteAllSelected by remember(otherAlbums) { mutableStateOf(otherAlbums.isEmpty()) }
    var selectedTargetId by remember(otherAlbums) { mutableStateOf(otherAlbums.firstOrNull()?.id) }
    val isDestructive = itemCount == 0 || deleteAllSelected

    VaultGlassDialog(
        title = "Delete \"$albumName\"?",
        onDismiss = onDismiss,
        confirmContent = {
            val enabled = itemCount == 0 || deleteAllSelected || selectedTargetId != null
            val action = {
                if (isDestructive) {
                    onDeleteAll()
                } else {
                    selectedTargetId?.let(onMoveAndDelete)
                    Unit
                }
            }
            if (isDestructive) {
                DestructivePillButton(
                    text = "Delete",
                    enabled = enabled,
                    onClick = action,
                )
            } else {
                VercelPrimaryButton(
                    text = "Move & delete",
                    enabled = enabled,
                    onClick = action,
                    modifier = Modifier.height(44.dp),
                )
            }
        },
    ) {
        if (itemCount == 0) {
            Text(
                text = "This album is empty. It will be removed permanently.",
                style = MaterialTheme.typography.bodyMedium,
                color = VaultColors.TextSecondary,
            )
        } else {
            Text(
                text = "This album contains $itemCount ${if (itemCount == 1) "item" else "items"}. Choose what to do with them:",
                style = MaterialTheme.typography.bodyMedium,
                color = VaultColors.TextSecondary,
            )
            if (otherAlbums.isNotEmpty()) {
                GlassRadioOption(
                    selected = !deleteAllSelected,
                    label = "Move items to another album",
                    onClick = { deleteAllSelected = false },
                )
                if (!deleteAllSelected) {
                    Column(
                        modifier = Modifier.padding(start = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        otherAlbums.forEach { target ->
                            GlassRadioOption(
                                selected = selectedTargetId == target.id,
                                label = target.name,
                                onClick = { selectedTargetId = target.id },
                            )
                        }
                    }
                }
            }
            GlassRadioOption(
                selected = deleteAllSelected,
                label = "Permanently delete items too",
                labelColor = VaultColors.Error,
                accentColor = VaultColors.Error,
                onClick = { deleteAllSelected = true },
            )
        }
    }
}

@Composable
fun UnhideChoiceDialog(
    itemCount: Int,
    onMoveBack: () -> Unit,
    onSaveCopy: () -> Unit,
    onDismiss: () -> Unit,
) {
    var moveBackSelected by remember { mutableStateOf(true) }
    val noun = if (itemCount == 1) "item" else "$itemCount items"

    VaultGlassDialog(
        title = "Unhide $noun",
        onDismiss = onDismiss,
        confirmContent = {
            VercelPrimaryButton(
                text = if (moveBackSelected) "Move back" else "Save copy",
                onClick = {
                    if (moveBackSelected) onMoveBack() else onSaveCopy()
                },
                modifier = Modifier.height(44.dp),
            )
        },
    ) {
        Text(
            text = "Decrypted media will be published back to your device Gallery.",
            style = MaterialTheme.typography.bodyMedium,
            color = VaultColors.TextSecondary,
        )
        GlassRadioOption(
            selected = moveBackSelected,
            label = "Move back to Gallery",
            subtitle = "Removes from vault after verified restore",
            onClick = { moveBackSelected = true },
        )
        GlassRadioOption(
            selected = !moveBackSelected,
            label = "Save a copy to Gallery",
            subtitle = "Keeps encrypted copy inside Album Vault",
            onClick = { moveBackSelected = false },
        )
    }
}

@Composable
fun MoveToAlbumDialog(
    itemCount: Int,
    albums: List<VaultAlbum>,
    currentAlbumId: String,
    onConfirm: (targetAlbumId: String) -> Unit,
    onDismiss: () -> Unit,
) {
    val candidates = remember(albums, currentAlbumId) {
        albums.filterNot { it.id == currentAlbumId }
    }
    var selectedAlbumId by remember(candidates) { mutableStateOf(candidates.firstOrNull()?.id) }

    VaultGlassDialog(
        title = "Move $itemCount ${if (itemCount == 1) "item" else "items"}",
        onDismiss = onDismiss,
        confirmContent = {
            VercelPrimaryButton(
                text = "Move",
                enabled = selectedAlbumId != null,
                onClick = { selectedAlbumId?.let(onConfirm) },
                modifier = Modifier.height(44.dp),
            )
        },
    ) {
        if (candidates.isEmpty()) {
            Text(
                text = "Create another album first before moving items.",
                style = MaterialTheme.typography.bodyMedium,
                color = VaultColors.TextSecondary,
            )
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                candidates.forEach { album ->
                    GlassRadioOption(
                        selected = selectedAlbumId == album.id,
                        label = album.name,
                        onClick = { selectedAlbumId = album.id },
                    )
                }
            }
        }
    }
}

@Composable
fun ConfirmDeleteMediaDialog(
    itemCount: Int,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val noun = if (itemCount == 1) "item" else "$itemCount items"
    VaultGlassDialog(
        title = "Delete $noun permanently?",
        onDismiss = onDismiss,
        confirmContent = {
            DestructivePillButton(
                text = "Delete permanently",
                onClick = onConfirm,
            )
        },
    ) {
        Text(
            text = "This permanently erases the encrypted vault copy. If the original was already removed from your Gallery, it cannot be recovered unless you have a backup.",
            style = MaterialTheme.typography.bodyMedium,
            color = VaultColors.TextSecondary,
        )
    }
}

@Composable
fun ChangePinDialog(
    cooldownRemainingMs: Long,
    errorMessage: String?,
    onSubmit: (currentPin: CharArray, newPin: CharArray) -> Unit,
    onDismiss: () -> Unit,
) {
    var currentPin by remember { mutableStateOf("") }
    var newPin by remember { mutableStateOf("") }
    var confirmPin by remember { mutableStateOf("") }
    var localError by remember { mutableStateOf<String?>(null) }

    DisposableEffect(Unit) {
        onDispose {
            currentPin = ""
            newPin = ""
            confirmPin = ""
        }
    }

    val lockedOut = cooldownRemainingMs > 0L
    val displayError = when {
        lockedOut -> "Too many failed attempts. Try again in ${formatCooldown(cooldownRemainingMs)}."
        errorMessage != null -> errorMessage
        else -> localError
    }

    VaultGlassDialog(
        title = "Change vault PIN",
        onDismiss = onDismiss,
        confirmContent = {
            VercelPrimaryButton(
                text = "Update PIN",
                enabled = !lockedOut && currentPin.length >= MIN_PIN_LENGTH && newPin.length >= MIN_PIN_LENGTH && confirmPin.length >= MIN_PIN_LENGTH,
                onClick = {
                    if (newPin != confirmPin) {
                        localError = "New PINs do not match."
                        return@VercelPrimaryButton
                    }
                    val curArr = currentPin.toCharArray()
                    val newArr = newPin.toCharArray()
                    currentPin = ""
                    newPin = ""
                    confirmPin = ""
                    onSubmit(curArr, newArr)
                },
                modifier = Modifier.height(44.dp),
            )
        },
    ) {
        Text(
            text = "Only your key header is re-wrapped; media files stay untouched.",
            style = MaterialTheme.typography.bodySmall,
            color = VaultColors.TextSecondary,
        )
        OutlinedTextField(
            value = currentPin,
            onValueChange = { if (it.length <= MAX_PIN_LENGTH && it.all(Char::isDigit)) { currentPin = it; localError = null } },
            label = { Text("Current PIN") },
            singleLine = true,
            enabled = !lockedOut,
            shape = RoundedCornerShape(14.dp),
            colors = vaultTextFieldColors(),
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = newPin,
            onValueChange = { if (it.length <= MAX_PIN_LENGTH && it.all(Char::isDigit)) { newPin = it; localError = null } },
            label = { Text("New PIN (4–16 digits, 6+ recommended)") },
            singleLine = true,
            enabled = !lockedOut,
            shape = RoundedCornerShape(14.dp),
            colors = vaultTextFieldColors(),
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = confirmPin,
            onValueChange = { if (it.length <= MAX_PIN_LENGTH && it.all(Char::isDigit)) { confirmPin = it; localError = null } },
            label = { Text("Confirm new PIN") },
            singleLine = true,
            enabled = !lockedOut,
            shape = RoundedCornerShape(14.dp),
            colors = vaultTextFieldColors(),
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
            modifier = Modifier.fillMaxWidth(),
        )
        if (displayError != null) {
            Text(
                text = displayError,
                style = MaterialTheme.typography.bodySmall,
                color = VaultColors.Error,
            )
        }
    }
}

@Composable
fun BackupExportPassphraseDialog(
    onConfirm: (passphrase: CharArray) -> Unit,
    onDismiss: () -> Unit,
) {
    var passphrase by remember { mutableStateOf("") }
    var confirmPassphrase by remember { mutableStateOf("") }
    var showText by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val minLen = BackupArchive.MIN_PASSPHRASE_LENGTH
    val visual = if (showText) VisualTransformation.None else PasswordVisualTransformation()

    DisposableEffect(Unit) {
        onDispose {
            passphrase = ""
            confirmPassphrase = ""
        }
    }

    VaultGlassDialog(
        title = "Export encrypted backup",
        onDismiss = onDismiss,
        confirmContent = {
            VercelPrimaryButton(
                text = "Save location",
                onClick = {
                    when {
                        passphrase.length < minLen ->
                            error = "Passphrase must be at least $minLen characters."
                        passphrase != confirmPassphrase ->
                            error = "Passphrases do not match."
                        else -> {
                            val chars = passphrase.toCharArray()
                            passphrase = ""
                            confirmPassphrase = ""
                            onConfirm(chars)
                        }
                    }
                },
                modifier = Modifier.height(44.dp),
            )
        },
    ) {
        Text(
            text = "Protect this .vaultbackup file with a separate strong passphrase (at least $minLen characters). You will need it to restore on any device.",
            style = MaterialTheme.typography.bodySmall,
            color = VaultColors.TextSecondary,
        )
        OutlinedTextField(
            value = passphrase,
            onValueChange = { passphrase = it; error = null },
            label = { Text("Backup passphrase (min $minLen chars)") },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            colors = vaultTextFieldColors(),
            visualTransformation = visual,
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Password,
                autoCorrectEnabled = false,
            ),
            trailingIcon = {
                IconButton(onClick = { showText = !showText }) {
                    Icon(
                        imageVector = if (showText) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                        contentDescription = if (showText) "Hide passphrase" else "Show passphrase",
                    )
                }
            },
            modifier = Modifier.fillMaxWidth(),
        )
        if (passphrase.isNotEmpty()) {
            val score = remember(passphrase) {
                var s = 0
                if (passphrase.length >= minLen) s++
                if (passphrase.length >= 16) s++
                if (passphrase.any(Char::isUpperCase) && passphrase.any(Char::isLowerCase)) s++
                if (passphrase.any { it.isDigit() || !it.isLetterOrDigit() }) s++
                s.coerceIn(1, 4)
            }
            val (label, tint) = when {
                passphrase.length < minLen -> "Too short (${passphrase.length}/$minLen)" to VaultColors.Error
                score <= 1 -> "Weak · ${passphrase.length} chars" to VaultColors.Warning
                score == 2 -> "Fair · ${passphrase.length} chars" to VaultColors.Warning
                score == 3 -> "Strong · ${passphrase.length} chars" to VaultColors.InfoTint
                else -> "Very strong · ${passphrase.length} chars" to VaultColors.Verified
            }
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    repeat(4) { idx ->
                        val active = passphrase.length >= minLen && idx < score
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(3.dp)
                                .clip(androidx.compose.foundation.shape.RoundedCornerShape(999.dp))
                                .background(if (active) tint else Color.White.copy(alpha = 0.12f)),
                        )
                    }
                }
                Text(
                    text = label,
                    style = com.personal.albumvault.ui.theme.VaultTextStyles.MonoAudit,
                    color = tint,
                )
            }
        }
        OutlinedTextField(
            value = confirmPassphrase,
            onValueChange = { confirmPassphrase = it; error = null },
            label = { Text("Confirm backup passphrase") },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            colors = vaultTextFieldColors(),
            visualTransformation = visual,
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Password,
                autoCorrectEnabled = false,
            ),
            modifier = Modifier.fillMaxWidth(),
        )
        if (error != null) {
            Text(
                text = error!!,
                style = MaterialTheme.typography.bodySmall,
                color = VaultColors.Error,
            )
        }
    }
}

@Composable
fun BackupRestoreDialog(
    isVaultNonEmpty: Boolean,
    onConfirm: (backupPassphrase: CharArray, newDevicePin: CharArray) -> Unit,
    onDismiss: () -> Unit,
) {
    var passphrase by remember { mutableStateOf("") }
    var newPin by remember { mutableStateOf("") }
    var confirmPin by remember { mutableStateOf("") }
    var showPassphrase by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    DisposableEffect(Unit) {
        onDispose {
            passphrase = ""
            newPin = ""
            confirmPin = ""
        }
    }

    VaultGlassDialog(
        title = "Restore from backup",
        onDismiss = onDismiss,
        confirmContent = {
            VercelPrimaryButton(
                text = "Select file",
                onClick = {
                    when {
                        passphrase.isEmpty() ->
                            error = "Enter the backup passphrase."
                        newPin.length !in MIN_PIN_LENGTH..MAX_PIN_LENGTH ->
                            error = "New PIN must be $MIN_PIN_LENGTH to $MAX_PIN_LENGTH digits."
                        newPin != confirmPin ->
                            error = "PINs do not match."
                        else -> {
                            val passChars = passphrase.toCharArray()
                            val pinChars = newPin.toCharArray()
                            passphrase = ""
                            newPin = ""
                            confirmPin = ""
                            onConfirm(passChars, pinChars)
                        }
                    }
                },
                modifier = Modifier.height(44.dp),
            )
        },
    ) {
        if (isVaultNonEmpty) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .liquidGlass(
                        shape = RoundedCornerShape(14.dp),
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
                    text = "Restoring overwrites your current vault on this device once the backup finishes verifying.",
                    style = MaterialTheme.typography.bodySmall,
                    color = VaultColors.Warning,
                )
            }
        }
        Text(
            text = "Enter the backup passphrase and choose a daily PIN for this device.",
            style = MaterialTheme.typography.bodySmall,
            color = VaultColors.TextSecondary,
        )
        OutlinedTextField(
            value = passphrase,
            onValueChange = { passphrase = it; error = null },
            label = { Text("Backup passphrase") },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            colors = vaultTextFieldColors(),
            visualTransformation = if (showPassphrase) VisualTransformation.None else PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Password,
                autoCorrectEnabled = false,
            ),
            trailingIcon = {
                IconButton(onClick = { showPassphrase = !showPassphrase }) {
                    Icon(
                        imageVector = if (showPassphrase) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                        contentDescription = if (showPassphrase) "Hide passphrase" else "Show passphrase",
                    )
                }
            },
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = newPin,
            onValueChange = { if (it.length <= MAX_PIN_LENGTH && it.all(Char::isDigit)) { newPin = it; error = null } },
            label = { Text("New device PIN (4–16 digits)") },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            colors = vaultTextFieldColors(),
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = confirmPin,
            onValueChange = { if (it.length <= MAX_PIN_LENGTH && it.all(Char::isDigit)) { confirmPin = it; error = null } },
            label = { Text("Confirm new device PIN") },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            colors = vaultTextFieldColors(),
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
            modifier = Modifier.fillMaxWidth(),
        )
        if (error != null) {
            Text(
                text = error!!,
                style = MaterialTheme.typography.bodySmall,
                color = VaultColors.Error,
            )
        }
    }
}
