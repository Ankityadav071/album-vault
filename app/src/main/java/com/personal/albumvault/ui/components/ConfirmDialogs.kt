package com.personal.albumvault.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.personal.albumvault.core.model.VaultAlbum
import com.personal.albumvault.core.storage.BackupArchive
import com.personal.albumvault.ui.theme.VaultColors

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

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = VaultColors.SurfaceContainer,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { if (it.length <= 60) name = it },
                label = { Text("Album name") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = {
            Button(
                enabled = trimmed.isNotEmpty(),
                onClick = { onConfirm(trimmed) },
            ) {
                Text(confirmLabel)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        },
    )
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

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = VaultColors.SurfaceContainer,
        title = { Text("Delete \"$albumName\"?") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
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
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { deleteAllSelected = false }
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(
                                selected = !deleteAllSelected,
                                onClick = { deleteAllSelected = false },
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Move items to another album")
                        }
                        if (!deleteAllSelected) {
                            Column(modifier = Modifier.padding(start = 24.dp)) {
                                otherAlbums.forEach { target ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable { selectedTargetId = target.id }
                                            .padding(vertical = 2.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        RadioButton(
                                            selected = selectedTargetId == target.id,
                                            onClick = { selectedTargetId = target.id },
                                        )
                                        Text(
                                            text = target.name,
                                            style = MaterialTheme.typography.bodyMedium,
                                        )
                                    }
                                }
                            }
                        }
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { deleteAllSelected = true }
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(
                            selected = deleteAllSelected,
                            onClick = { deleteAllSelected = true },
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Permanently delete items too",
                            color = VaultColors.Error,
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                colors = if (itemCount == 0 || deleteAllSelected) {
                    ButtonDefaults.buttonColors(
                        containerColor = VaultColors.Error,
                        contentColor = VaultColors.OnError,
                    )
                } else {
                    ButtonDefaults.buttonColors()
                },
                enabled = itemCount == 0 || deleteAllSelected || selectedTargetId != null,
                onClick = {
                    if (itemCount == 0 || deleteAllSelected) {
                        onDeleteAll()
                    } else {
                        selectedTargetId?.let(onMoveAndDelete)
                    }
                },
            ) {
                Text(if (itemCount == 0 || deleteAllSelected) "Delete" else "Move & delete")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        },
    )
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

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = VaultColors.SurfaceContainer,
        title = { Text("Unhide $noun") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Decrypted media will be published back to your device Gallery.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = VaultColors.TextSecondary,
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { moveBackSelected = true }
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RadioButton(
                        selected = moveBackSelected,
                        onClick = { moveBackSelected = true },
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Column {
                        Text(
                            text = "Move back to Gallery",
                            style = MaterialTheme.typography.bodyLarge,
                        )
                        Text(
                            text = "Removes from vault after verified restore",
                            style = MaterialTheme.typography.bodySmall,
                            color = VaultColors.TextSecondary,
                        )
                    }
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { moveBackSelected = false }
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RadioButton(
                        selected = !moveBackSelected,
                        onClick = { moveBackSelected = false },
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Column {
                        Text(
                            text = "Save a copy to Gallery",
                            style = MaterialTheme.typography.bodyLarge,
                        )
                        Text(
                            text = "Keeps encrypted copy inside Album Vault",
                            style = MaterialTheme.typography.bodySmall,
                            color = VaultColors.TextSecondary,
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (moveBackSelected) onMoveBack() else onSaveCopy()
                },
            ) {
                Text(if (moveBackSelected) "Move back" else "Save copy")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        },
    )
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

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = VaultColors.SurfaceContainer,
        title = { Text("Move $itemCount ${if (itemCount == 1) "item" else "items"}") },
        text = {
            if (candidates.isEmpty()) {
                Text(
                    text = "Create another album first before moving items.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = VaultColors.TextSecondary,
                )
            } else {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    candidates.forEach { album ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { selectedAlbumId = album.id }
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(
                                selected = selectedAlbumId == album.id,
                                onClick = { selectedAlbumId = album.id },
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(text = album.name, style = MaterialTheme.typography.bodyLarge)
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                enabled = selectedAlbumId != null,
                onClick = { selectedAlbumId?.let(onConfirm) },
            ) {
                Text("Move")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        },
    )
}

@Composable
fun ConfirmDeleteMediaDialog(
    itemCount: Int,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val noun = if (itemCount == 1) "item" else "$itemCount items"
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = VaultColors.SurfaceContainer,
        title = { Text("Delete $noun permanently?") },
        text = {
            Text(
                text = "This permanently erases the encrypted vault copy. If the original was already removed from your Gallery, it cannot be recovered unless you have a backup.",
                style = MaterialTheme.typography.bodyMedium,
                color = VaultColors.TextSecondary,
            )
        },
        confirmButton = {
            Button(
                colors = ButtonDefaults.buttonColors(
                    containerColor = VaultColors.Error,
                    contentColor = VaultColors.OnError,
                ),
                onClick = onConfirm,
            ) {
                Text("Delete permanently")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        },
    )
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

    val lockedOut = cooldownRemainingMs > 0L
    val displayError = when {
        lockedOut -> "Too many failed attempts. Try again in ${formatCooldown(cooldownRemainingMs)}."
        errorMessage != null -> errorMessage
        else -> localError
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = VaultColors.SurfaceContainer,
        title = { Text("Change vault PIN") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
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
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = newPin,
                    onValueChange = { if (it.length <= MAX_PIN_LENGTH && it.all(Char::isDigit)) { newPin = it; localError = null } },
                    label = { Text("New PIN (4–12 digits, 6+ recommended)") },
                    singleLine = true,
                    enabled = !lockedOut,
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
        },
        confirmButton = {
            Button(
                enabled = !lockedOut && currentPin.length >= MIN_PIN_LENGTH && newPin.length >= MIN_PIN_LENGTH && confirmPin.length >= MIN_PIN_LENGTH,
                onClick = {
                    if (newPin != confirmPin) {
                        localError = "New PINs do not match."
                        return@Button
                    }
                    val curArr = currentPin.toCharArray()
                    val newArr = newPin.toCharArray()
                    currentPin = ""
                    newPin = ""
                    confirmPin = ""
                    onSubmit(curArr, newArr)
                },
            ) {
                Text("Update PIN")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        },
    )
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

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = VaultColors.SurfaceContainer,
        title = { Text("Export encrypted backup") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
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
                OutlinedTextField(
                    value = confirmPassphrase,
                    onValueChange = { confirmPassphrase = it; error = null },
                    label = { Text("Confirm backup passphrase") },
                    singleLine = true,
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
        },
        confirmButton = {
            Button(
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
            ) {
                Text("Choose save location")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        },
    )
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

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = VaultColors.SurfaceContainer,
        title = { Text("Restore from backup") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (isVaultNonEmpty) {
                    Surface(
                        color = VaultColors.WarningContainer,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, VaultColors.Warning.copy(alpha = 0.45f)),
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
                                text = "Restoring overwrites your current vault on this device once the backup finishes verifying.",
                                style = MaterialTheme.typography.bodySmall,
                                color = VaultColors.Warning,
                            )
                        }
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
                    label = { Text("New device PIN (4–12 digits)") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = confirmPin,
                    onValueChange = { if (it.length <= MAX_PIN_LENGTH && it.all(Char::isDigit)) { confirmPin = it; error = null } },
                    label = { Text("Confirm new device PIN") },
                    singleLine = true,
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
        },
        confirmButton = {
            Button(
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
            ) {
                Text("Select backup file")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        },
    )
}
