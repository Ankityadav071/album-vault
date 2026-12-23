package com.personal.albumvault.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.personal.albumvault.core.model.PendingDeleteEntry
import com.personal.albumvault.ui.VaultViewModel
import com.personal.albumvault.ui.theme.VaultColors

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ImporterScreen(
    targetAlbumId: String?,
    viewModel: VaultViewModel,
    onBack: () -> Unit,
    onLaunchDeleteRequest: (List<PendingDeleteEntry>) -> Unit,
) {
    Scaffold(
        containerColor = VaultColors.Background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = VaultColors.Background,
                    titleContentColor = VaultColors.TextPrimary,
                ),
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
                title = { Text("Hide from device") },
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Text(
                text = "Media Importer",
                style = MaterialTheme.typography.titleLarge,
                color = VaultColors.TextPrimary,
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = if (targetAlbumId != null) {
                    "Ready to import into album."
                } else {
                    "Ready to import device albums or media."
                },
                style = MaterialTheme.typography.bodyMedium,
                color = VaultColors.TextSecondary,
            )
        }
    }
}
