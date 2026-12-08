package com.example.ui.profile

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.SystemUpdateAlt
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.core.datastore.QualityPreset
import com.example.core.storage.DocumentStorageManager
import com.example.ui.MScanAppViewModel
import com.example.ui.theme.LocalMScanColors
import com.example.ui.theme.ThemeMode

@Composable
fun ProfileSettingsScreen(
    viewModel: MScanAppViewModel
) {
    val prefs by viewModel.preferences.collectAsStateWithLifecycle()
    val totalDocs by viewModel.totalDocumentCount.collectAsStateWithLifecycle()
    val totalPages by viewModel.totalPages.collectAsStateWithLifecycle()
    val totalBytes by viewModel.totalStorageBytes.collectAsStateWithLifecycle()
    val ext = LocalMScanColors.current

    var showEditNameDialog by remember { mutableStateOf(false) }
    var nameDraft by remember(prefs.userName) { mutableStateOf(prefs.userName) }

    var showRepoConfigDialog by remember { mutableStateOf(false) }
    var ownerDraft by remember(prefs.githubOwner) { mutableStateOf(prefs.githubOwner) }
    var repoDraft by remember(prefs.githubRepo) { mutableStateOf(prefs.githubRepo) }

    var showPrivacyDialog by remember { mutableStateOf(false) }
    var showLicensesDialog by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 14.dp, bottom = 112.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Profile Brand Header Card
        item {
            Surface(
                shape = RoundedCornerShape(26.dp),
                color = ext.limeSoftHeader,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(20.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Image(
                            painter = painterResource(id = R.drawable.img_mscan_icon),
                            contentDescription = "M-Scan Logo",
                            modifier = Modifier
                                .size(54.dp)
                                .clip(RoundedCornerShape(16.dp))
                        )
                        Spacer(Modifier.width(14.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = prefs.userName,
                                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.ExtraBold),
                                color = MaterialTheme.colorScheme.onBackground
                            )
                            Text(
                                text = "M-Scan v${viewModel.installedVersionName}  •  by Mey Astra",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(onClick = { showEditNameDialog = true }) {
                            Icon(Icons.Filled.Edit, "Edit display name", tint = MaterialTheme.colorScheme.onBackground)
                        }
                    }

                    Spacer(Modifier.height(16.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        StatBadge("Documents", "$totalDocs", Modifier.weight(1f))
                        StatBadge("Pages", "$totalPages", Modifier.weight(1f))
                        StatBadge("Storage", DocumentStorageManager.formatBytes(totalBytes), Modifier.weight(1f))
                    }
                }
            }
        }

        // In-App GitHub Update Checker Card
        item {
            SettingsCard(title = "App Updates (GitHub Releases)") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Installed Version: v${viewModel.installedVersionName}",
                            style = MaterialTheme.typography.titleSmall
                        )
                        Text(
                            text = "Repo: ${prefs.githubOwner}/${prefs.githubRepo}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    TextButton(onClick = { showRepoConfigDialog = true }) {
                        Text("Configure")
                    }
                }
                Spacer(Modifier.height(8.dp))
                SettingSwitchRow(
                    title = "Include Beta / Prereleases",
                    subtitle = "Opt into pre-release GitHub tags (e.g. v1.1.0-beta.1)",
                    checked = prefs.includeBetaUpdates,
                    onCheckedChange = { viewModel.setIncludeBetaUpdates(it) }
                )
                Spacer(Modifier.height(10.dp))
                Button(
                    onClick = { viewModel.openUpdateCheckerAndCheck() },
                    shape = CircleShape,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("settings_check_updates_button")
                ) {
                    Icon(Icons.Filled.SystemUpdateAlt, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Check for Updates")
                }
            }
        }

        // Appearance Theme Switcher
        item {
            SettingsCard(title = "Appearance") {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ThemeMode.entries.forEach { mode ->
                        FilterChip(
                            selected = prefs.themeMode == mode,
                            onClick = { viewModel.setThemeMode(mode) },
                            label = { Text(mode.name.lowercase().replaceFirstChar(Char::titlecase)) },
                            modifier = Modifier.testTag("theme_chip_${mode.name.lowercase()}")
                        )
                    }
                }
            }
        }

        // Scanner & PDF Quality
        item {
            SettingsCard(title = "Scanner & PDF Defaults") {
                Text("Default Scan Quality", style = MaterialTheme.typography.labelLarge)
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    QualityPreset.entries.forEach { preset ->
                        FilterChip(
                            selected = prefs.scanQuality == preset,
                            onClick = { viewModel.setScanQuality(preset) },
                            label = { Text(preset.name.lowercase().replaceFirstChar(Char::titlecase)) }
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                Text("Default PDF Export Quality", style = MaterialTheme.typography.labelLarge)
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    QualityPreset.entries.forEach { preset ->
                        FilterChip(
                            selected = prefs.pdfQuality == preset,
                            onClick = { viewModel.setPdfQuality(preset) },
                            label = { Text(preset.name.lowercase().replaceFirstChar(Char::titlecase)) }
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                SettingSwitchRow(
                    title = "Auto Capture",
                    subtitle = "Capture automatically when document edges stay stable",
                    checked = prefs.autoCaptureEnabled,
                    onCheckedChange = { viewModel.setAutoCapture(it) }
                )
                SettingSwitchRow(
                    title = "Auto Document Enhancement",
                    subtitle = "Apply crisp contrast boost to newly scanned pages",
                    checked = prefs.autoEnhanceEnabled,
                    onCheckedChange = { viewModel.setAutoEnhance(it) }
                )
                SettingSwitchRow(
                    title = "Activity Notifications",
                    subtitle = "Show library & update notices on Home",
                    checked = prefs.notificationsEnabled,
                    onCheckedChange = { viewModel.setNotificationsEnabled(it) }
                )
            }
        }

        // Privacy, Licenses & About
        item {
            SettingsCard(title = "Privacy & About") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { showPrivacyDialog = true }
                        .padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Filled.Security, null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text("Security & Local Privacy", style = MaterialTheme.typography.titleSmall)
                        Text(
                            "Documents stay locally on-device with SHA-256 & signing key verified updates",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { showLicensesDialog = true }
                        .padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Filled.Info, null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text("About M-Scan & Open-Source Licenses", style = MaterialTheme.typography.titleSmall)
                        Text(
                            "Developed by Mey Astra • Scan. Organize. Understand.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }

    if (showEditNameDialog) {
        AlertDialog(
            onDismissRequest = { showEditNameDialog = false },
            title = { Text("Display Name") },
            text = {
                OutlinedTextField(
                    value = nameDraft,
                    onValueChange = { nameDraft = it },
                    label = { Text("Your name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(onClick = {
                    viewModel.updateUserName(nameDraft)
                    showEditNameDialog = false
                }) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { showEditNameDialog = false }) { Text("Cancel") }
            }
        )
    }

    if (showRepoConfigDialog) {
        AlertDialog(
            onDismissRequest = { showRepoConfigDialog = false },
            title = { Text("GitHub Releases Repository") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "M-Scan queries https://api.github.com/repos/OWNER/REPO/releases/latest directly without opening a browser.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = ownerDraft,
                        onValueChange = { ownerDraft = it },
                        label = { Text("GitHub Owner / Org") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = repoDraft,
                        onValueChange = { repoDraft = it },
                        label = { Text("Repository Name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    viewModel.updateGitHubRepo(ownerDraft, repoDraft)
                    showRepoConfigDialog = false
                }) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { showRepoConfigDialog = false }) { Text("Cancel") }
            }
        )
    }

    if (showPrivacyDialog) {
        AlertDialog(
            onDismissRequest = { showPrivacyDialog = false },
            title = { Text("Security & Privacy") },
            text = {
                Text(
                    "• All scanned pages, PDFs, folders, and OCR indices are stored privately in app-local storage.\n" +
                        "• M-Scan never requests broad external storage permissions; imports use Android Photo Picker & Storage Access Framework.\n" +
                        "• Downloaded APK updates are rejected unless File Size, SHA-256 checksum, Package ID, and Signing Certificate all match the installed app.",
                    style = MaterialTheme.typography.bodyMedium
                )
            },
            confirmButton = {
                OutlinedButton(onClick = { showPrivacyDialog = false }) { Text("Got it") }
            }
        )
    }

    if (showLicensesDialog) {
        AlertDialog(
            onDismissRequest = { showLicensesDialog = false },
            title = { Text("Open-Source Licenses") },
            text = {
                Text(
                    "M-Scan by Mey Astra (v${viewModel.installedVersionName})\n\n" +
                        "Built with:\n" +
                        "• Jetpack Compose & Material 3 (Apache 2.0)\n" +
                        "• AndroidX CameraX, Room, DataStore, WorkManager, Navigation (Apache 2.0)\n" +
                        "• Google ML Kit Text Recognition (Google Terms)\n" +
                        "• Retrofit, OkHttp, Moshi (Apache 2.0)\n" +
                        "• Coil Image Loader (Apache 2.0)",
                    style = MaterialTheme.typography.bodySmall
                )
            },
            confirmButton = {
                TextButton(onClick = { showLicensesDialog = false }) { Text("Close") }
            }
        )
    }
}

@Composable
private fun StatBadge(label: String, value: String, modifier: Modifier = Modifier) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(vertical = 10.dp, horizontal = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(value, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.ExtraBold))
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun SettingsCard(
    title: String,
    content: @Composable () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold))
            Spacer(Modifier.height(10.dp))
            content()
        }
    }
}

@Composable
private fun SettingSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(Modifier.width(12.dp))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
