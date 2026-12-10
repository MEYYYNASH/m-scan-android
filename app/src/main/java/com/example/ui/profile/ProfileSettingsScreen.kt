package com.example.ui.profile

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.ai.AiFailoverStrategy
import com.example.core.ai.AiModelHealthTracker
import com.example.core.ai.AiModelOption
import com.example.core.ai.AiProvider
import com.example.core.datastore.QualityPreset
import com.example.core.notifications.AppNotificationHelper
import com.example.core.storage.DocumentStorageManager
import com.example.ui.MScanAppViewModel
import com.example.ui.components.GlassErrorCard
import com.example.ui.components.GlassOfflineBanner
import com.example.ui.components.GlassSurface
import com.example.ui.components.MScanIcons
import com.example.ui.components.MScanSpringSwitch
import com.example.ui.components.StaggeredReveal
import com.example.ui.components.pressScale
import com.example.ui.theme.AppLanguage
import com.example.ui.theme.CustomActionSwatches
import com.example.ui.theme.CustomSelectedSwatches
import com.example.ui.theme.LocalAppLanguage
import com.example.ui.theme.LocalMScanColors
import com.example.ui.theme.MScanLime
import com.example.ui.theme.MScanOrange
import com.example.ui.theme.MScanRadii
import com.example.ui.theme.MScanThemePreset
import com.example.ui.theme.ThemeMode
import com.example.ui.theme.accessibleContentColor
import com.example.ui.theme.contrastRatio
import com.example.ui.theme.parseHexColor
import com.example.ui.theme.tr
import java.util.Locale

@Composable
fun ProfileSettingsScreen(
    viewModel: MScanAppViewModel
) {
    val prefs by viewModel.preferences.collectAsStateWithLifecycle()
    val totalDocs by viewModel.totalDocumentCount.collectAsStateWithLifecycle()
    val totalPages by viewModel.totalPages.collectAsStateWithLifecycle()
    val totalBytes by viewModel.totalStorageBytes.collectAsStateWithLifecycle()
    val hasApiKey by viewModel.hasApiKey.collectAsStateWithLifecycle()
    val savedApiKeys by viewModel.savedApiKeys.collectAsStateWithLifecycle()
    val configuredProviders by viewModel.configuredProviders.collectAsStateWithLifecycle()
    val keyCooldowns by AiModelHealthTracker.keyCooldownSnapshot.collectAsStateWithLifecycle()
    val modelCooldowns by AiModelHealthTracker.cooldownSnapshot.collectAsStateWithLifecycle()
    val isOnline by viewModel.isOnline.collectAsStateWithLifecycle()
    val lastError by viewModel.lastError.collectAsStateWithLifecycle()
    val ext = LocalMScanColors.current
    val context = LocalContext.current
    val appLanguage = LocalAppLanguage.current
    val isKhmer = appLanguage == AppLanguage.KHMER

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        viewModel.setNotificationsEnabled(granted)
        if (granted) {
            viewModel.sendTestNotification()
        }
    }

    var showEditNameDialog by remember { mutableStateOf(false) }
    var nameDraft by remember(prefs.userName) { mutableStateOf(prefs.userName) }

    var selectedProvider by remember { mutableStateOf(AiProvider.GEMINI) }
    var apiKeyDraft by remember { mutableStateOf("") }
    var showApiKeyPlain by remember { mutableStateOf(false) }

    var customActionHexDraft by remember(prefs.customActionHex) { mutableStateOf(prefs.customActionHex) }
    var customSelectedHexDraft by remember(prefs.customSelectedHex) { mutableStateOf(prefs.customSelectedHex) }

    var showRepoConfigDialog by remember { mutableStateOf(false) }
    var ownerDraft by remember(prefs.githubOwner) { mutableStateOf(prefs.githubOwner) }
    var repoDraft by remember(prefs.githubRepo) { mutableStateOf(prefs.githubRepo) }

    var showPrivacyDialog by remember { mutableStateOf(false) }
    var showLicensesDialog by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Transparent)
            .statusBarsPadding()
            .navigationBarsPadding(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 14.dp, bottom = 112.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        if (!isOnline) {
            item(key = "profile_offline") {
                GlassOfflineBanner(
                    message = tr(
                        "Offline mode. Update checks and live Ask AI require a network connection.",
                        "គ្មានអ៊ីនធឺណិត។ ការពិនិត្យកំណែថ្មី និង Ask AI ត្រូវការអ៊ីនធឺណិត។"
                    )
                )
            }
        }

        if (lastError != null) {
            item(key = "profile_error") {
                GlassErrorCard(
                    title = tr("Settings notice", "ដំណឹងការកំណត់"),
                    message = lastError ?: tr("Something went wrong.", "មានបញ្ហាបន្តិចបន្តួច។"),
                    fixLabel = tr("Dismiss", "បិទ"),
                    onFix = { viewModel.clearLastError() }
                )
            }
        }

        // 1. Lime-to-glass gradient .profile hero card matching HTML with 64dp logo & 3-col glass2 stats
        item(key = "profile_header") {
            val profileGradient = androidx.compose.ui.graphics.Brush.linearGradient(
                colors = listOf(
                    ext.selectedTint,
                    ext.glassSurface
                )
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(MScanRadii.HeroShape)
                    .background(profileGradient)
                    .border(1.dp, ext.glassBorder, MScanRadii.HeroShape)
            ) {
                Column(modifier = Modifier.padding(20.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        com.example.ui.components.MScanAppBadge(size = 60.dp)
                        Spacer(Modifier.width(14.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = prefs.userName,
                                style = MaterialTheme.typography.titleLarge,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "m-scan v${viewModel.installedVersionName}, by Mey Astra",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(
                            onClick = { showEditNameDialog = true },
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(
                                imageVector = MScanIcons.Edit,
                                contentDescription = tr("Edit display name", "កែឈ្មោះបង្ហាញ"),
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }

                    Spacer(Modifier.height(16.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        ProfileStatTile(tr("Documents", "ឯកសារ"), "$totalDocs", Modifier.weight(1f))
                        ProfileStatTile(tr("Pages", "ទំព័រ"), "$totalPages", Modifier.weight(1f))
                        ProfileStatTile(
                            tr("Storage", "ទំហំផ្ទុក"),
                            DocumentStorageManager.formatBytes(totalBytes),
                            Modifier.weight(1f)
                        )
                    }
                }
            }
        }

        // 1b. App Language Switcher (English | ភាសាខ្មែរ)
        item(key = "profile_language") {
            StaggeredReveal(index = 0) {
                GlassSettingsCard(title = tr("Language / ភាសាកម្មវិធី", "ភាសាកម្មវិធី / Language")) {
                    Text(
                        text = tr(
                            "Switch between English and Khmer across navigation, settings, and AI controls.",
                            "ប្ដូរភាសារវាង ភាសាខ្មែរ និង English សម្រាប់កម្មវិធី និងការកំណត់ AI ទាំងមូល។"
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        AppLanguage.entries.forEach { lang ->
                            val selected = appLanguage == lang
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .clip(MScanRadii.PillShape)
                                    .background(if (selected) ext.actionAccent else ext.glassEdge)
                                    .border(
                                        1.dp,
                                        if (selected) Color.Transparent else ext.glassBorder,
                                        MScanRadii.PillShape
                                    )
                                    .pressScale { viewModel.setAppLanguage(lang) }
                                    .testTag("settings_lang_${lang.code}"),
                                contentAlignment = Alignment.Center
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        imageVector = MScanIcons.Globe,
                                        contentDescription = null,
                                        tint = if (selected) ext.onActionAccent else MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Text(
                                        text = if (lang == AppLanguage.KHMER) "ភាសាខ្មែរ (Khmer)" else "English",
                                        style = MaterialTheme.typography.labelLarge.copy(
                                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                                        ),
                                        color = if (selected) ext.onActionAccent else MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // 2. Multi-Provider AI API Keys Vault (Unlimited Backup Key Rotation — Encrypted with Android Keystore)
        item(key = "profile_api_key") {
            StaggeredReveal(index = 1) {
                val uriHandler = LocalUriHandler.current
                val clipboardManager = LocalClipboardManager.current
                val trimmedDraft = apiKeyDraft.trim()
                val detectedProvider = remember(trimmedDraft) { AiProvider.detectFromKey(trimmedDraft) }
                val draftHasSpaces = trimmedDraft.any { it.isWhitespace() }
                val draftTooShort = trimmedDraft.isNotEmpty() && trimmedDraft.length < 20
                val draftValid = trimmedDraft.isNotEmpty() && !draftHasSpaces && !draftTooShort
                val providerCounts = remember(savedApiKeys) {
                    savedApiKeys.groupingBy { it.provider }.eachCount()
                }
                val hasMultiKeyRotation = providerCounts.values.any { it >= 2 }
                val anyCooldownActive = keyCooldowns.isNotEmpty() || modelCooldowns.isNotEmpty()

                GlassSettingsCard(
                    title = tr("AI API keys & auto-rotation", "បញ្ជី API Key និងការប្ដូរស្វ័យប្រវត្តិ")
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = MScanIcons.Key,
                                contentDescription = null,
                                tint = ext.actionAccent,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = tr("API key vault", "ឃ្លាំងរក្សាទុក API Key"),
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        Surface(
                            shape = MScanRadii.SmallShape,
                            color = if (hasApiKey) ext.verifiedGreen.copy(alpha = 0.16f) else ext.selectedTint
                        ) {
                            Text(
                                text = when {
                                    hasMultiKeyRotation -> tr("Auto-rotation ON", "ប្ដូរ Key ស្វ័យប្រវត្តិ ON")
                                    hasApiKey -> tr("${savedApiKeys.size} key saved", "បានរក្សាទុក ${savedApiKeys.size} Key")
                                    else -> tr("Key required for AI", "ត្រូវការ API Key")
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = if (hasApiKey) ext.verifiedGreen else ext.onSelectedTint,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                    }

                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = tr(
                            "Add unlimited backup keys (Gemini, free open-source Groq & OpenRouter, ChatGPT, or Claude) using one clean input. When Key #1 reaches quota, M-Scan rotates automatically to your next key. Keys stay AES-256 encrypted on your device.",
                            "អាចបញ្ចូល API Key បម្រុងមិនកំណត់ចំនួន (Gemini, Open-Source ឥតគិតថ្លៃ Groq & OpenRouter, ChatGPT ឬ Claude) ក្នុងប្រអប់តែមួយ។ ពេល Key #1 អស់ Quota កម្មវិធីនឹងប្ដូរទៅ Key បន្ទាប់ដោយស្វ័យប្រវត្តិ។"
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Spacer(Modifier.height(12.dp))
                    // Scrollable provider selector chips with FREE badge for free-tier & open-source providers
                    LazyRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(AiProvider.entries, key = { it.id }) { provider ->
                            val isSelected = selectedProvider == provider
                            val count = providerCounts[provider] ?: 0
                            val chipAccent = providerTagColor(provider, ext.actionAccent)
                            Row(
                                modifier = Modifier
                                    .height(48.dp)
                                    .clip(MScanRadii.PillShape)
                                    .background(if (isSelected) chipAccent else ext.glassEdge)
                                    .border(
                                        1.dp,
                                        if (isSelected) Color.Transparent else ext.glassBorder,
                                        MScanRadii.PillShape
                                    )
                                    .pressScale { selectedProvider = provider }
                                    .padding(horizontal = 14.dp)
                                    .testTag("settings_provider_chip_${provider.id}"),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = if (count > 0) "${provider.displayName} ($count)" else provider.displayName,
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium
                                    ),
                                    color = if (isSelected) Color.White else MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1
                                )
                                if (provider.isFreeTierAvailable) {
                                    Box(
                                        modifier = Modifier
                                            .clip(MScanRadii.PillShape)
                                            .background(
                                                if (isSelected) Color.White.copy(alpha = 0.22f)
                                                else chipAccent.copy(alpha = 0.14f)
                                            )
                                            .padding(horizontal = 6.dp, vertical = 2.dp)
                                    ) {
                                        Text(
                                            text = "FREE",
                                            style = MaterialTheme.typography.labelSmall.copy(
                                                fontWeight = FontWeight.Bold
                                            ),
                                            color = if (isSelected) Color.White else chipAccent,
                                            maxLines = 1
                                        )
                                    }
                                }
                            }
                        }
                    }

                    Spacer(Modifier.height(12.dp))
                    // Single unified API key input box with Paste + visibility toggle
                    OutlinedTextField(
                        value = apiKeyDraft,
                        onValueChange = { incoming ->
                            apiKeyDraft = incoming
                            AiProvider.detectFromKey(incoming)?.let { detected ->
                                selectedProvider = detected
                            }
                        },
                        label = {
                            Text(
                                tr(
                                    "${selectedProvider.displayName} API key",
                                    "បញ្ចូល ${selectedProvider.displayName} API Key"
                                )
                            )
                        },
                        placeholder = {
                            Text(
                                tr(
                                    "Paste ${selectedProvider.keyHint} token",
                                    "បិទភ្ជាប់ ${selectedProvider.keyHint} token"
                                )
                            )
                        },
                        singleLine = true,
                        isError = draftHasSpaces || draftTooShort,
                        supportingText = when {
                            draftHasSpaces -> ({
                                Text(
                                    tr(
                                        "API keys cannot contain spaces.",
                                        "API Key មិនអាចមានដកឃ្លា (Space) ទេ។"
                                    )
                                )
                            })
                            draftTooShort -> ({
                                Text(
                                    tr(
                                        "This key looks too short — copy the full ${selectedProvider.keyHint} token.",
                                        "API Key នេះខ្លីពេក — សូមចម្លង ${selectedProvider.keyHint} token ឱ្យពេញលេញ។"
                                    )
                                )
                            })
                            detectedProvider != null -> ({
                                Text(
                                    text = tr(
                                        "Auto-detected: ${detectedProvider.displayName}",
                                        "បានស្គាល់ស្វ័យប្រវត្តិ៖ ${detectedProvider.displayName}"
                                    ),
                                    color = ext.verifiedGreen
                                )
                            })
                            else -> null
                        },
                        shape = MScanRadii.SmallShape,
                        visualTransformation = if (showApiKeyPlain) VisualTransformation.None else PasswordVisualTransformation(),
                        trailingIcon = {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                TextButton(
                                    onClick = {
                                        val clip = clipboardManager.getText()?.text?.trim().orEmpty()
                                        if (clip.isNotEmpty()) {
                                            apiKeyDraft = clip
                                            AiProvider.detectFromKey(clip)?.let { detected ->
                                                selectedProvider = detected
                                            }
                                        }
                                    },
                                    modifier = Modifier.testTag("settings_paste_api_key_btn")
                                ) {
                                    Text(tr("Paste", "បិទភ្ជាប់"), style = MaterialTheme.typography.labelMedium)
                                }
                                IconButton(
                                    onClick = { showApiKeyPlain = !showApiKeyPlain },
                                    modifier = Modifier.size(48.dp)
                                ) {
                                    Icon(
                                        imageVector = if (showApiKeyPlain) MScanIcons.EyeOff else MScanIcons.Eye,
                                        contentDescription = if (showApiKeyPlain) "Hide API key" else "Show API key",
                                        modifier = Modifier.size(19.dp)
                                    )
                                }
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("settings_api_key_input")
                    )

                    Spacer(Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Button(
                            onClick = {
                                if (draftValid) {
                                    val targetProvider = detectedProvider ?: selectedProvider
                                    viewModel.addAiApiKey(targetProvider, trimmedDraft)
                                    apiKeyDraft = ""
                                }
                            },
                            enabled = draftValid,
                            shape = MScanRadii.PillShape,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = ext.actionAccent,
                                contentColor = ext.onActionAccent
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("settings_save_api_key_btn")
                        ) {
                            Icon(
                                imageVector = MScanIcons.Plus,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = tr(
                                    "Add ${selectedProvider.displayName} key",
                                    "បន្ថែម ${selectedProvider.displayName} Key"
                                ),
                                style = MaterialTheme.typography.labelLarge
                            )
                        }

                        if (savedApiKeys.isNotEmpty()) {
                            OutlinedButton(
                                onClick = {
                                    viewModel.clearAiApiKey()
                                    apiKeyDraft = ""
                                },
                                shape = MScanRadii.PillShape,
                                modifier = Modifier
                                    .height(48.dp)
                                    .testTag("settings_clear_api_key_btn")
                            ) {
                                Text(tr("Clear all", "លុបទាំងអស់"), style = MaterialTheme.typography.labelLarge)
                            }
                        }
                    }

                    // Saved keys list (unlimited keys across Gemini, ChatGPT, Claude with live cooldown badges & Make Primary button)
                    if (savedApiKeys.isNotEmpty()) {
                        Spacer(Modifier.height(14.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = tr(
                                    "Saved keys (${savedApiKeys.size})",
                                    "API Key ដែលបានរក្សាទុក (${savedApiKeys.size})"
                                ),
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            if (anyCooldownActive) {
                                TextButton(
                                    onClick = { viewModel.resetAiCooldowns() },
                                    modifier = Modifier
                                        .height(48.dp)
                                        .testTag("settings_reset_cooldowns_btn")
                                ) {
                                    Text(
                                        text = tr("Reset cooldowns", "សម្អាត Cooldown"),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = ext.actionAccent
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            savedApiKeys.forEach { entry ->
                                val isCooling = entry.id in keyCooldowns
                                val tagColor = providerTagColor(entry.provider, ext.actionAccent)
                                val sameProviderCount = providerCounts[entry.provider] ?: 1
                                Surface(
                                    shape = MScanRadii.SmallShape,
                                    color = ext.glassEdge,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .border(1.dp, ext.glassBorder, MScanRadii.SmallShape)
                                        .testTag("settings_saved_key_row_${entry.provider.id}_${entry.indexInProvider}")
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Surface(
                                            shape = MScanRadii.PillShape,
                                            color = tagColor.copy(alpha = 0.16f)
                                        ) {
                                            Text(
                                                text = entry.provider.shortTag,
                                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                                color = tagColor,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                            )
                                        }
                                        Spacer(Modifier.width(10.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                Text(
                                                    text = entry.label,
                                                    style = MaterialTheme.typography.labelLarge,
                                                    color = MaterialTheme.colorScheme.onSurface
                                                )
                                                if (isCooling) {
                                                    Text(
                                                        text = tr("Cooldown", "កំពុងសម្រាក"),
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = MScanOrange
                                                    )
                                                } else if (sameProviderCount >= 2) {
                                                    Text(
                                                        text = if (entry.indexInProvider == 1) {
                                                            tr("Primary", "គោល #1")
                                                        } else {
                                                            tr("Backup", "បម្រុង #${entry.indexInProvider}")
                                                        },
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = ext.verifiedGreen
                                                    )
                                                }
                                            }
                                            Text(
                                                text = entry.maskedPreview,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        if (entry.indexInProvider > 1) {
                                            TextButton(
                                                onClick = { viewModel.promoteAiApiKeyToPrimary(entry.id) },
                                                modifier = Modifier
                                                    .height(48.dp)
                                                    .testTag("settings_promote_key_${entry.provider.id}_${entry.indexInProvider}")
                                            ) {
                                                Text(
                                                    text = tr("Make #1", "ដាក់ជាគោល"),
                                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                                    color = ext.actionAccent
                                                )
                                            }
                                        }
                                        IconButton(
                                            onClick = { viewModel.removeAiApiKey(entry.id) },
                                            modifier = Modifier
                                                .size(48.dp)
                                                .testTag("settings_remove_key_${entry.provider.id}_${entry.indexInProvider}")
                                        ) {
                                            Icon(
                                                imageVector = MScanIcons.Trash,
                                                contentDescription = "Remove ${entry.label}",
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.size(19.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    Spacer(Modifier.height(14.dp))
                    // Contextual step-by-step guide + website button for selected provider
                    Surface(
                        shape = MScanRadii.SmallShape,
                        color = ext.selectedTint.copy(alpha = 0.55f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            val guideTitle = when (selectedProvider) {
                                AiProvider.GEMINI -> tr(
                                    "How to get a free Gemini API key (3 steps)",
                                    "របៀបយក Gemini API Key ដោយឥតគិតថ្លៃ (៣ ជំហាន)"
                                )
                                AiProvider.GROQ -> tr(
                                    "How to get a free Groq open-source API key (3 steps)",
                                    "របៀបយក Groq API Key (Open-Source ឥតគិតថ្លៃ ៣ ជំហាន)"
                                )
                                AiProvider.OPENROUTER -> tr(
                                    "How to get a free OpenRouter open-source API key (3 steps)",
                                    "របៀបយក OpenRouter API Key (Open-Source ឥតគិតថ្លៃ ៣ ជំហាន)"
                                )
                                AiProvider.OPENAI -> tr(
                                    "How to get a ChatGPT (OpenAI) API key (3 steps)",
                                    "របៀបយក ChatGPT (OpenAI) API Key (៣ ជំហាន)"
                                )
                                AiProvider.CLAUDE -> tr(
                                    "How to get a Claude (Anthropic) API key (3 steps)",
                                    "របៀបយក Claude (Anthropic) API Key (៣ ជំហាន)"
                                )
                            }
                            val step2 = when (selectedProvider) {
                                AiProvider.GEMINI -> tr(
                                    "2. Sign in with Google, tap \"Create API key\", and copy your key (AIza…). Add multiple keys for auto-rotation.",
                                    "2. ចូលគណនី Google ចុច \"Create API key\" ហើយចម្លង Key (AIza…)។ អាចបន្ថែមច្រើន Key ដើម្បីប្ដូរស្វ័យប្រវត្តិ។"
                                )
                                AiProvider.GROQ -> tr(
                                    "2. Sign in to Groq Console (free), tap \"Create API Key\", and copy your key (gsk_…). Unlocks free Llama 3.3 70B & Qwen 3 32B.",
                                    "2. ចូលគណនី Groq Console (ឥតគិតថ្លៃ) ចុច \"Create API Key\" រួចចម្លង Key (gsk_…)។ ប្រើបាន Llama 3.3 70B និង Qwen 3 32B ឥតគិតថ្លៃ។"
                                )
                                AiProvider.OPENROUTER -> tr(
                                    "2. Sign in to OpenRouter (free), tap \"Create Key\", and copy your key (sk-or-…). Unlocks free Llama 3.3, DeepSeek R1 & Gemma 3.",
                                    "2. ចូលគណនី OpenRouter (ឥតគិតថ្លៃ) ចុច \"Create Key\" រួចចម្លង Key (sk-or-…)។ ប្រើបាន Llama 3.3, DeepSeek R1 និង Gemma 3 ឥតគិតថ្លៃ។"
                                )
                                AiProvider.OPENAI -> tr(
                                    "2. Sign in to OpenAI Platform, tap \"Create new secret key\", and copy your key (sk-…).",
                                    "2. ចូលគណនី OpenAI Platform ចុច \"Create new secret key\" ហើយចម្លង Key (sk-…)។"
                                )
                                AiProvider.CLAUDE -> tr(
                                    "2. Sign in to Anthropic Console, create an API key, and copy your key (sk-ant-…).",
                                    "2. ចូលគណនី Anthropic Console បង្កើត API Key ហើយចម្លង Key (sk-ant-…)។"
                                )
                            }
                            val btnText = when (selectedProvider) {
                                AiProvider.GEMINI -> tr(
                                    "Get Free API Key (Google AI Studio)",
                                    "យក Free API Key (Google AI Studio)"
                                )
                                AiProvider.GROQ -> tr(
                                    "Get Free Open-Source Key (Groq)",
                                    "យក Free Open-Source Key (Groq)"
                                )
                                AiProvider.OPENROUTER -> tr(
                                    "Get Free Open-Source Key (OpenRouter)",
                                    "យក Free Open-Source Key (OpenRouter)"
                                )
                                AiProvider.OPENAI -> tr(
                                    "Get ChatGPT API Key (OpenAI)",
                                    "យក ChatGPT API Key (OpenAI)"
                                )
                                AiProvider.CLAUDE -> tr(
                                    "Get Claude API Key (Anthropic)",
                                    "យក Claude API Key (Anthropic)"
                                )
                            }
                            val footerNote = when (selectedProvider) {
                                AiProvider.GEMINI -> tr(
                                    "Tip: Google's free tier has per-minute/daily limits — add 2+ keys above to rotate automatically. Avoid uploading sensitive personal IDs on a free-tier key.",
                                    "គន្លឹះ៖ គណនីឥតគិតថ្លៃមានកំណត់ក្នុង ១ នាទី/១ ថ្ងៃ — សូមបញ្ចូល 2+ Key ខាងលើដើម្បីប្ដូរស្វ័យប្រវត្តិ។"
                                )
                                AiProvider.GROQ -> tr(
                                    "Free open-source models (Llama 3.3 70B, Llama 3.1 8B, Qwen 3 32B) with ultra-fast speed and no credit card needed. Add 2+ keys above for backup rotation.",
                                    "ម៉ូដែល Open-Source ឥតគិតថ្លៃ (Llama 3.3 70B, Llama 3.1 8B, Qwen 3 32B) ឆ្លើយលឿនខ្លាំង មិនបាច់ដាក់កាតធនាគារ។ អាចបន្ថែម 2+ Key ដើម្បីប្ដូរស្វ័យប្រវត្តិ។"
                                )
                                AiProvider.OPENROUTER -> tr(
                                    "Uses OpenRouter's free open-source (:free) models (Llama 3.3, DeepSeek R1, Gemma 3) with zero billing required. Auto-failover switches seamlessly if one model is busy.",
                                    "ប្រើម៉ូដែល Open-Source (:free) របស់ OpenRouter (Llama 3.3, DeepSeek R1, Gemma 3) ដោយឥតគិតថ្លៃ មិនបាច់បង់ប្រាក់។ ពេលម៉ូដែលមួយរវល់ កម្មវិធីនឹងប្ដូរស្វ័យប្រវត្តិ។"
                                )
                                AiProvider.OPENAI -> tr(
                                    "Note: OpenAI API requires prepaid API credits (separate from ChatGPT Plus). ChatGPT models appear automatically in Chat AI.",
                                    "ចំណាំ៖ OpenAI API ត្រូវការទឹកប្រាក់ API Credits ហើយម៉ូដែល ChatGPT នឹងបង្ហាញក្នុង Chat AI ស្វ័យប្រវត្តិ។"
                                )
                                AiProvider.CLAUDE -> tr(
                                    "Note: Anthropic API requires prepaid API credits (separate from Claude Pro). Claude models appear automatically in Chat AI.",
                                    "ចំណាំ៖ Anthropic API ត្រូវការទឹកប្រាក់ API Credits ហើយម៉ូដែល Claude នឹងបង្ហាញក្នុង Chat AI ស្វ័យប្រវត្តិ។"
                                )
                            }
                            Text(
                                text = guideTitle,
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = tr(
                                    "1. Tap the button below to open ${selectedProvider.displayName}'s official API page.",
                                    "1. ចុចប៊ូតុងខាងក្រោមដើម្បីបើកគេហទំព័រផ្លូវការរបស់ ${selectedProvider.displayName}។"
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = step2,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = tr(
                                    "3. Return to m-scan, tap \"Paste\", then tap \"+ Add ${selectedProvider.displayName} key\".",
                                    "3. ត្រឡប់មក m-scan ចុច \"បិទភ្ជាប់\" រួចចុច \"+ បន្ថែម ${selectedProvider.displayName} Key\"។"
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = footerNote,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f)
                            )

                            Spacer(Modifier.height(4.dp))
                            OutlinedButton(
                                onClick = {
                                    runCatching {
                                        uriHandler.openUri(selectedProvider.keyUrl)
                                    }
                                },
                                shape = MScanRadii.PillShape,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("settings_get_free_api_key_btn")
                            ) {
                                Icon(
                                    imageVector = MScanIcons.Globe,
                                    contentDescription = null,
                                    tint = ext.actionAccent,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = btnText,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = ext.actionAccent
                                )
                            }
                        }
                    }
                }
            }
        }

        // 2b. Advanced Model Failover & Priority Preferences Card
        item(key = "profile_model_failover") {
            StaggeredReveal(index = 2) {
                val activeStrategy = AiFailoverStrategy.fromId(prefs.aiFailoverStrategy)
                val primaryModel = AiModelOption.resolveForProviders(prefs.aiModelId, configuredProviders)
                val customOrderedList = remember(prefs.aiCustomFailoverOrder) {
                    AiModelOption.parseCustomOrder(prefs.aiCustomFailoverOrder)
                }
                val liveFailoverChain = remember(
                    primaryModel,
                    activeStrategy,
                    prefs.aiCustomFailoverOrder,
                    configuredProviders,
                    prefs.aiAutoModelFailover,
                    prefs.aiCrossProviderFailover
                ) {
                    AiModelOption.buildFailoverOptionChain(
                        primary = primaryModel,
                        strategy = activeStrategy,
                        customPriorityCsv = prefs.aiCustomFailoverOrder,
                        configuredProviders = configuredProviders,
                        autoModelFailover = prefs.aiAutoModelFailover,
                        crossProviderFailover = prefs.aiCrossProviderFailover
                    )
                }

                GlassSettingsCard(
                    title = tr(
                        "Model failover & priority",
                        "ការប្ដូរម៉ូដែលស្វ័យប្រវត្តិ និងអាទិភាព"
                    )
                ) {
                    Text(
                        text = tr(
                            "Configure how M-Scan switches to alternative models and backup providers when rate limits (429), quota exhaustion, or network timeouts occur.",
                            "កំណត់របៀបដែល M-Scan ប្ដូរទៅម៉ូដែលជំនួសដោយស្វ័យប្រវត្តិ នៅពេលអស់ Quota (429) ឬយឺត (Timeout)។"
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Spacer(Modifier.height(10.dp))
                    GlassSettingToggleRow(
                        title = tr(
                            "Auto-switch model on rate limit / timeout",
                            "ប្ដូរម៉ូដែលស្វ័យប្រវត្តិពេលអស់ Quota ឬ Timeout"
                        ),
                        subtitle = tr(
                            "Automatically fall back to the next prioritized model without interrupting your chat",
                            "ប្ដូរទៅម៉ូដែលបន្ទាប់ដោយស្វ័យប្រវត្តិ ដោយមិនកាត់ផ្ដាច់ការសន្ទនា"
                        ),
                        checked = prefs.aiAutoModelFailover,
                        onCheckedChange = { viewModel.setAiAutoModelFailover(it) },
                        testTag = "settings_auto_model_failover_toggle"
                    )

                    GlassSettingToggleRow(
                        title = tr(
                            "Cross-provider failover (Gemini ↔ Groq ↔ OpenRouter ↔ GPT ↔ Claude)",
                            "ប្ដូរឆ្លងក្រុមហ៊ុន AI (Gemini ↔ Groq ↔ OpenRouter ↔ GPT ↔ Claude)"
                        ),
                        subtitle = tr(
                            "If all keys & models for the current provider fail, switch to your other saved provider keys",
                            "បើ Key និងម៉ូដែលរបស់ក្រុមហ៊ុនទី ១ អស់ Quota នឹងប្ដូរទៅក្រុមហ៊ុន AI បន្ទាប់ដែលអ្នកបានបញ្ចូល"
                        ),
                        checked = prefs.aiCrossProviderFailover,
                        onCheckedChange = { viewModel.setAiCrossProviderFailover(it) },
                        testTag = "settings_cross_provider_failover_toggle"
                    )

                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = tr("Alternative model priority order", "លំដាប់អាទិភាពជ្រើសរើសម៉ូដែលជំនួស"),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(8.dp))

                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        AiFailoverStrategy.entries.forEach { strategy ->
                            val selected = activeStrategy == strategy
                            Surface(
                                shape = MScanRadii.SmallShape,
                                color = if (selected) ext.selectedTint else ext.glassEdge,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .border(
                                        width = if (selected) 1.5.dp else 1.dp,
                                        color = if (selected) ext.actionAccent else ext.glassBorder,
                                        shape = MScanRadii.SmallShape
                                    )
                                    .pressScale { viewModel.setAiFailoverStrategy(strategy) }
                                    .testTag("settings_failover_strategy_${strategy.id.lowercase()}")
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = if (isKhmer) strategy.titleKm else strategy.titleEn,
                                            style = MaterialTheme.typography.labelLarge.copy(
                                                fontWeight = FontWeight.SemiBold
                                            ),
                                            color = if (selected) ext.onSelectedTint else MaterialTheme.colorScheme.onSurface
                                        )
                                        Text(
                                            text = if (isKhmer) strategy.subtitleKm else strategy.subtitleEn,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = if (selected) {
                                                ext.onSelectedTint.copy(alpha = 0.8f)
                                            } else {
                                                MaterialTheme.colorScheme.onSurfaceVariant
                                            }
                                        )
                                    }
                                    if (selected) {
                                        Surface(
                                            shape = MScanRadii.PillShape,
                                            color = ext.actionAccent
                                        ) {
                                            Text(
                                                text = tr("Active", "កំពុងប្រើ"),
                                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                                color = ext.onActionAccent,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Timeout threshold selector (12s, 20s, 35s)
                    Spacer(Modifier.height(14.dp))
                    Text(
                        text = tr(
                            "Timeout before switching model",
                            "រយៈពេលរង់ចាំមុននឹងប្ដូរម៉ូដែល (Timeout)"
                        ),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(8.dp))
                    val timeoutChoices = listOf(
                        12 to tr("12s • Fast switch", "12 វិនាទី • ប្ដូរលឿន"),
                        20 to tr("20s • Balanced", "20 វិនាទី • សមល្មម"),
                        35 to tr("35s • Deep wait", "35 វិនាទី • រង់ចាំយូរ")
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        timeoutChoices.forEach { (seconds, label) ->
                            val selected = prefs.aiFailoverTimeoutSeconds == seconds
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .clip(MScanRadii.PillShape)
                                    .background(if (selected) ext.selectedTint else ext.glassEdge)
                                    .border(
                                        1.dp,
                                        if (selected) ext.actionAccent else ext.glassBorder,
                                        MScanRadii.PillShape
                                    )
                                    .pressScale { viewModel.setAiFailoverTimeoutSeconds(seconds) }
                                    .testTag("settings_failover_timeout_$seconds"),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                                    ),
                                    color = if (selected) ext.onSelectedTint else MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(horizontal = 6.dp)
                                )
                            }
                        }
                    }

                    // Custom Priority Reorder List when CUSTOM_PRIORITY is selected
                    if (activeStrategy == AiFailoverStrategy.CUSTOM_PRIORITY) {
                        Spacer(Modifier.height(14.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = tr(
                                    "Custom model priority (↑ / ↓ to reorder)",
                                    "រៀបលំដាប់ម៉ូដែលដោយផ្ទាល់ (ចុច ↑ / ↓)"
                                ),
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            TextButton(
                                onClick = { viewModel.resetFailoverModelPriority() },
                                modifier = Modifier
                                    .height(48.dp)
                                    .testTag("settings_failover_reset_order_btn")
                            ) {
                                Text(
                                    text = tr("Reset order", "កំណត់ឡើងវិញ"),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = ext.actionAccent
                                )
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            val visibleOrder = customOrderedList.filter {
                                configuredProviders.isEmpty() || it.provider in configuredProviders
                            }.ifEmpty { customOrderedList }

                            visibleOrder.forEachIndexed { idx, modelOpt ->
                                val tagColor = providerTagColor(modelOpt.provider, ext.actionAccent)
                                Surface(
                                    shape = MScanRadii.SmallShape,
                                    color = ext.glassEdge,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .border(1.dp, ext.glassBorder, MScanRadii.SmallShape)
                                        .testTag("settings_failover_custom_row_${modelOpt.id}")
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(start = 10.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = "#${idx + 1}",
                                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                            color = ext.actionAccent,
                                            modifier = Modifier.width(28.dp)
                                        )
                                        Surface(
                                            shape = MScanRadii.PillShape,
                                            color = tagColor.copy(alpha = 0.16f)
                                        ) {
                                            Text(
                                                text = modelOpt.provider.shortTag,
                                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                                color = tagColor,
                                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                            )
                                        }
                                        Spacer(Modifier.width(8.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = modelOpt.displayName,
                                                style = MaterialTheme.typography.labelLarge,
                                                color = MaterialTheme.colorScheme.onSurface,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = "${modelOpt.tierTag} • ${modelOpt.subtitle}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        IconButton(
                                            onClick = { viewModel.moveFailoverModelPriority(modelOpt, -1) },
                                            enabled = idx > 0,
                                            modifier = Modifier
                                                .size(48.dp)
                                                .testTag("settings_failover_move_up_${modelOpt.id}")
                                        ) {
                                            Text(
                                                text = "↑",
                                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                                color = if (idx > 0) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
                                            )
                                        }
                                        IconButton(
                                            onClick = { viewModel.moveFailoverModelPriority(modelOpt, +1) },
                                            enabled = idx < visibleOrder.lastIndex,
                                            modifier = Modifier
                                                .size(48.dp)
                                                .testTag("settings_failover_move_down_${modelOpt.id}")
                                        ) {
                                            Text(
                                                text = "↓",
                                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                                color = if (idx < visibleOrder.lastIndex) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Live Failover Sequence Preview Pill Banner
                    Spacer(Modifier.height(12.dp))
                    Surface(
                        shape = MScanRadii.SmallShape,
                        color = ext.selectedTint.copy(alpha = 0.45f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text(
                                text = tr(
                                    "Active failover sequence",
                                    "លំដាប់ប្ដូរម៉ូដែលស្វ័យប្រវត្តិបច្ចុប្បន្ន"
                                ),
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Spacer(Modifier.height(4.dp))
                            val chainPreview = liveFailoverChain.joinToString(" → ") { opt ->
                                "[${opt.provider.shortTag}] ${opt.displayName}"
                            }
                            Text(
                                text = chainPreview,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }

        // 3. Appearance & 5 Curated Themes + Custom Color Theme
        item(key = "profile_themes") {
            StaggeredReveal(index = 3) {
                GlassSettingsCard(title = tr("Themes and appearance", "ពណ៌ និងរូបរាងកម្មវិធី")) {
                    Text(
                        text = tr("Color mode", "ទម្រង់ពន្លឺ"),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        ThemeMode.entries.forEach { mode ->
                            val selected = prefs.themeMode == mode
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(44.dp)
                                    .clip(MScanRadii.PillShape)
                                    .background(if (selected) ext.selectedTint else ext.glassSurface)
                                    .border(1.dp, if (selected) Color.Transparent else ext.glassEdge, MScanRadii.PillShape)
                                    .pressScale { viewModel.setThemeMode(mode) }
                                    .testTag("theme_chip_${mode.name.lowercase()}"),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = mode.name.lowercase().replaceFirstChar(Char::titlecase),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = if (selected) ext.onSelectedTint else MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }

                    Spacer(Modifier.height(16.dp))
                    Text(
                        text = tr("Color theme (10 curated + custom)", "ពណ៌កម្មវិធី (១០ ពណ៌ + កំណត់ផ្ទាល់)"),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(8.dp))

                    LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(MScanThemePreset.entries, key = { it.name }) { preset ->
                            val isSelected = prefs.themePreset == preset
                            val previewAction = if (preset == MScanThemePreset.CUSTOM) {
                                parseHexColor(prefs.customActionHex, MScanOrange)
                            } else preset.actionColor()
                            val previewSelected = if (preset == MScanThemePreset.CUSTOM) {
                                parseHexColor(prefs.customSelectedHex, MScanLime)
                            } else preset.selectedColor()

                            GlassSurface(
                                shape = MScanRadii.SmallShape,
                                fillColor = if (isSelected) ext.selectedTint else null,
                                borderColor = if (isSelected) ext.actionAccent else ext.glassBorder,
                                borderWidth = if (isSelected) 1.5.dp else 1.dp,
                                shadowElevation = 3.dp,
                                modifier = Modifier
                                    .width(134.dp)
                                    .pressScale { viewModel.setThemePreset(preset) }
                                    .testTag("theme_preset_${preset.name.lowercase()}")
                            ) {
                                Column(modifier = Modifier.padding(12.dp)) {
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(20.dp)
                                                .clip(CircleShape)
                                                .background(previewAction)
                                                .border(1.dp, Color.White.copy(alpha = 0.6f), CircleShape)
                                        )
                                        Box(
                                            modifier = Modifier
                                                .size(20.dp)
                                                .clip(CircleShape)
                                                .background(previewSelected)
                                                .border(1.dp, Color.Black.copy(alpha = 0.12f), CircleShape)
                                        )
                                        if (preset == MScanThemePreset.CUSTOM) {
                                            Icon(
                                                imageVector = MScanIcons.Palette,
                                                contentDescription = "Custom palette",
                                                tint = if (isSelected) ext.onSelectedTint else MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                    }
                                    Spacer(Modifier.height(8.dp))
                                    Text(
                                        text = preset.displayName,
                                        style = MaterialTheme.typography.titleSmall,
                                        color = if (isSelected) ext.onSelectedTint else MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = preset.subtitle,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (isSelected) ext.onSelectedTint.copy(alpha = 0.78f) else MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }

                    // Custom color theme editor when Custom preset is active
                    if (prefs.themePreset == MScanThemePreset.CUSTOM) {
                        Spacer(Modifier.height(14.dp))
                        val parsedAction = parseHexColor(customActionHexDraft, MScanOrange)
                        val parsedSelected = parseHexColor(customSelectedHexDraft, MScanLime)
                        val actionContrast = contrastRatio(accessibleContentColor(parsedAction), parsedAction)

                        GlassSurface(
                            shape = MScanRadii.SmallShape,
                            shadowElevation = 2.dp,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Text(
                                    tr("Custom accent color", "ពណ៌ប៊ូតុងសំខាន់"),
                                    style = MaterialTheme.typography.labelLarge
                                )
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    items(CustomActionSwatches) { hex ->
                                        val color = parseHexColor(hex, MScanOrange)
                                        val picked = customActionHexDraft.equals(hex, ignoreCase = true)
                                        Box(
                                            modifier = Modifier
                                                .size(36.dp)
                                                .clip(CircleShape)
                                                .background(color)
                                                .border(
                                                    width = if (picked) 2.5.dp else 1.dp,
                                                    color = if (picked) MaterialTheme.colorScheme.onSurface else Color.White.copy(alpha = 0.6f),
                                                    shape = CircleShape
                                                )
                                                .clickable {
                                                    customActionHexDraft = hex
                                                    viewModel.setCustomThemeColors(hex, customSelectedHexDraft)
                                                }
                                        )
                                    }
                                }

                                Text(
                                    tr("Custom selected tint", "ពណ៌ផ្ទៃជ្រើសរើស"),
                                    style = MaterialTheme.typography.labelLarge
                                )
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    items(CustomSelectedSwatches) { hex ->
                                        val color = parseHexColor(hex, MScanLime)
                                        val picked = customSelectedHexDraft.equals(hex, ignoreCase = true)
                                        Box(
                                            modifier = Modifier
                                                .size(36.dp)
                                                .clip(CircleShape)
                                                .background(color)
                                                .border(
                                                    width = if (picked) 2.5.dp else 1.dp,
                                                    color = if (picked) MaterialTheme.colorScheme.onSurface else Color.Black.copy(alpha = 0.14f),
                                                    shape = CircleShape
                                                )
                                                .clickable {
                                                    customSelectedHexDraft = hex
                                                    viewModel.setCustomThemeColors(customActionHexDraft, hex)
                                                }
                                        )
                                    }
                                }

                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedTextField(
                                        value = customActionHexDraft,
                                        onValueChange = { customActionHexDraft = it.take(7) },
                                        label = { Text("Action hex") },
                                        singleLine = true,
                                        shape = MScanRadii.SmallShape,
                                        modifier = Modifier.weight(1f)
                                    )
                                    OutlinedTextField(
                                        value = customSelectedHexDraft,
                                        onValueChange = { customSelectedHexDraft = it.take(7) },
                                        label = { Text("Tint hex") },
                                        singleLine = true,
                                        shape = MScanRadii.SmallShape,
                                        modifier = Modifier.weight(1f)
                                    )
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = String.format(Locale.US, "Button contrast: %.1f:1", actionContrast),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (actionContrast >= 4.5) ext.verifiedGreen else ext.warningAmber
                                    )
                                    Button(
                                        onClick = {
                                            viewModel.setCustomThemeColors(customActionHexDraft, customSelectedHexDraft)
                                        },
                                        shape = MScanRadii.PillShape,
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = parsedAction,
                                            contentColor = accessibleContentColor(parsedAction)
                                        ),
                                        modifier = Modifier.height(48.dp)
                                    ) {
                                        Text(tr("Apply colors", "អនុវត្តពណ៌"), style = MaterialTheme.typography.labelLarge)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // 4. App updates (GitHub Releases)
        item(key = "profile_updates") {
            StaggeredReveal(index = 4) {
                GlassSettingsCard(title = tr("App updates", "កំណែអាប់ដេតកម្មវិធី")) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Version v${viewModel.installedVersionName}",
                                style = MaterialTheme.typography.titleSmall
                            )
                            Text(
                                text = "${prefs.githubOwner}/${prefs.githubRepo}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        TextButton(
                            onClick = { showRepoConfigDialog = true },
                            modifier = Modifier.height(48.dp)
                        ) {
                            Text(tr("Configure", "កំណត់"), color = ext.actionAccent)
                        }
                    }

                    GlassSettingToggleRow(
                        title = tr("Beta releases", "កំណែសាកល្បង (Beta)"),
                        subtitle = tr(
                            "Include pre-release GitHub tags when checking",
                            "រួមបញ្ចូលកំណែ Pre-release ពី GitHub ពេលពិនិត្យ"
                        ),
                        checked = prefs.includeBetaUpdates,
                        onCheckedChange = { viewModel.setIncludeBetaUpdates(it) }
                    )

                    Spacer(Modifier.height(10.dp))
                    Button(
                        onClick = { viewModel.openUpdateCheckerAndCheck() },
                        shape = MScanRadii.PillShape,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = ext.actionAccent,
                            contentColor = ext.onActionAccent
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .testTag("settings_check_updates_button")
                    ) {
                        Icon(MScanIcons.Update, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            tr("Check for updates", "ពិនិត្យរកកំណែថ្មី"),
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                }
            }
        }

        // 5. Scan and PDF quality + preferences
        item(key = "profile_scan_defaults") {
            StaggeredReveal(index = 5) {
                GlassSettingsCard(title = tr("Scan and PDF quality", "គុណភាពស្កេន និង PDF")) {
                    Text(
                        text = tr("Scan resolution", "កម្រិតច្បាស់នៃការស្កេន"),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        QualityPreset.entries.forEach { preset ->
                            val selected = prefs.scanQuality == preset
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(44.dp)
                                    .clip(MScanRadii.PillShape)
                                    .background(if (selected) ext.selectedTint else ext.glassSurface)
                                    .border(1.dp, if (selected) Color.Transparent else ext.glassEdge, MScanRadii.PillShape)
                                    .pressScale { viewModel.setScanQuality(preset) },
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = preset.name.lowercase().replaceFirstChar(Char::titlecase),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = if (selected) ext.onSelectedTint else MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }

                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = tr("PDF export quality", "គុណភាពឯកសារ PDF"),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        QualityPreset.entries.forEach { preset ->
                            val selected = prefs.pdfQuality == preset
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(44.dp)
                                    .clip(MScanRadii.PillShape)
                                    .background(if (selected) ext.selectedTint else ext.glassSurface)
                                    .border(1.dp, if (selected) Color.Transparent else ext.glassEdge, MScanRadii.PillShape)
                                    .pressScale { viewModel.setPdfQuality(preset) },
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = preset.name.lowercase().replaceFirstChar(Char::titlecase),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = if (selected) ext.onSelectedTint else MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }

                    Spacer(Modifier.height(12.dp))
                    GlassSettingToggleRow(
                        title = tr("Auto capture", "ថតស្វ័យប្រវត្តិ"),
                        subtitle = tr("Capture when edges stay steady", "ថតស្វ័យប្រវត្តិពេលដាក់ឯកសារនឹង"),
                        checked = prefs.autoCaptureEnabled,
                        onCheckedChange = { viewModel.setAutoCapture(it) }
                    )
                    GlassSettingToggleRow(
                        title = tr("Auto enhancement", "កែពន្លឺច្បាស់ស្វ័យប្រវត្តិ"),
                        subtitle = tr("Boost contrast on new scans", "បង្កើនភាពច្បាស់លើឯកសារស្កេនថ្មី"),
                        checked = prefs.autoEnhanceEnabled,
                        onCheckedChange = { viewModel.setAutoEnhance(it) }
                    )
                    GlassSettingToggleRow(
                        title = tr("Activity notifications", "ការជូនដំណឹងសកម្មភាព"),
                        subtitle = tr(
                            "System alerts and Notification Center notices on Home",
                            "ជូនដំណឹងលើទូរស័ព្ទ និងក្នុងមជ្ឈមណ្ឌលជូនដំណឹងលើទំព័រដើម"
                        ),
                        checked = prefs.notificationsEnabled && AppNotificationHelper.hasNotificationPermission(context),
                        onCheckedChange = { wantEnabled ->
                            if (wantEnabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                                !AppNotificationHelper.hasNotificationPermission(context)
                            ) {
                                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            } else {
                                viewModel.setNotificationsEnabled(wantEnabled)
                            }
                        },
                        testTag = "settings_notifications_toggle"
                    )
                }
            }
        }

        // 6. Privacy and about
        item(key = "profile_privacy") {
            StaggeredReveal(index = 6) {
                GlassSettingsCard(title = tr("Privacy and about", "ឯកជនភាព និងអំពីកម្មវិធី")) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(MScanRadii.SmallShape)
                            .pressScale { showPrivacyDialog = true }
                            .padding(vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(MScanIcons.Shield, null, tint = ext.actionAccent, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                tr("Privacy and security", "ឯកជនភាព និងសុវត្ថិភាព"),
                                style = MaterialTheme.typography.titleSmall
                            )
                            Text(
                                text = tr(
                                    "Local storage, encrypted API key, and verified updates",
                                    "រក្សាទុកក្នុងទូរស័ព្ទ បំប្លែងកូដសម្ងាត់ API Key និងផ្ទៀងផ្ទាត់សុវត្ថិភាព"
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(MScanRadii.SmallShape)
                            .pressScale { showLicensesDialog = true }
                            .padding(vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(MScanIcons.Document, null, tint = ext.actionAccent, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(tr("About M-Scan", "អំពី M-Scan"), style = MaterialTheme.typography.titleSmall)
                            Text(
                                text = "v${viewModel.installedVersionName} • Developed by Mey Astra",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }

    if (showEditNameDialog) {
        AlertDialog(
            onDismissRequest = { showEditNameDialog = false },
            shape = MScanRadii.CardShape,
            title = { Text(tr("Display name", "ឈ្មោះបង្ហាញ"), style = MaterialTheme.typography.titleLarge) },
            text = {
                OutlinedTextField(
                    value = nameDraft,
                    onValueChange = { nameDraft = it },
                    label = { Text(tr("Your name", "ឈ្មោះរបស់អ្នក")) },
                    singleLine = true,
                    shape = MScanRadii.SmallShape,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.updateUserName(nameDraft.trim())
                        showEditNameDialog = false
                    },
                    shape = MScanRadii.PillShape,
                    modifier = Modifier.height(48.dp)
                ) { Text(tr("Save", "រក្សាទុក")) }
            },
            dismissButton = {
                TextButton(
                    onClick = { showEditNameDialog = false },
                    modifier = Modifier.height(48.dp)
                ) { Text(tr("Cancel", "បោះបង់")) }
            }
        )
    }

    if (showRepoConfigDialog) {
        AlertDialog(
            onDismissRequest = { showRepoConfigDialog = false },
            shape = MScanRadii.CardShape,
            title = { Text("GitHub releases repository", style = MaterialTheme.typography.titleLarge) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Checks https://api.github.com/repos/OWNER/REPO/releases directly inside M-Scan.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = ownerDraft,
                        onValueChange = { ownerDraft = it },
                        label = { Text("GitHub owner") },
                        singleLine = true,
                        shape = MScanRadii.SmallShape,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = repoDraft,
                        onValueChange = { repoDraft = it },
                        label = { Text("Repository name") },
                        singleLine = true,
                        shape = MScanRadii.SmallShape,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.updateGitHubRepo(ownerDraft.trim(), repoDraft.trim())
                        showRepoConfigDialog = false
                    },
                    shape = MScanRadii.PillShape,
                    modifier = Modifier.height(48.dp)
                ) { Text(tr("Save", "រក្សាទុក")) }
            },
            dismissButton = {
                TextButton(
                    onClick = { showRepoConfigDialog = false },
                    modifier = Modifier.height(48.dp)
                ) { Text(tr("Cancel", "បោះបង់")) }
            }
        )
    }

    if (showPrivacyDialog) {
        AlertDialog(
            onDismissRequest = { showPrivacyDialog = false },
            shape = MScanRadii.CardShape,
            title = { Text(tr("Privacy and security", "ឯកជនភាព និងសុវត្ថិភាព"), style = MaterialTheme.typography.titleLarge) },
            text = {
                Text(
                    text = tr(
                        "All scans, PDFs, folders, and OCR indexes stay in private on-device storage.\n\n" +
                            "Your Ask AI API key tokens are encrypted with Android Keystore AES-256-GCM and sent only over HTTPS to your chosen AI provider when you ask a question.\n\n" +
                            "External file writes use Android Storage Access Framework with explicit user permission, and APK updates verify file size, SHA-256 checksum, package ID, and signing certificate.",
                        "រាល់ឯកសារស្កេន PDF និងទិន្នន័យ OCR ត្រូវបានរក្សាទុកក្នុងទូរស័ព្ទរបស់អ្នកដោយសុវត្ថិភាព។\n\n" +
                            "API Key របស់អ្នកត្រូវបានបំប្លែងកូដសម្ងាត់ដោយ Android Keystore AES-256-GCM និងផ្ញើតាម HTTPS ទៅកាន់ក្រុមហ៊ុន AI ដែលអ្នកជ្រើសរើសប៉ុណ្ណោះ។"
                    ),
                    style = MaterialTheme.typography.bodyMedium
                )
            },
            confirmButton = {
                Button(
                    onClick = { showPrivacyDialog = false },
                    shape = MScanRadii.PillShape,
                    modifier = Modifier.height(48.dp)
                ) { Text(tr("Done", "រួចរាល់")) }
            }
        )
    }

    if (showLicensesDialog) {
        AlertDialog(
            onDismissRequest = { showLicensesDialog = false },
            shape = MScanRadii.CardShape,
            title = { Text(tr("About M-Scan", "អំពី M-Scan"), style = MaterialTheme.typography.titleLarge) },
            text = {
                Text(
                    text = "M-Scan v${viewModel.installedVersionName} by Mey Astra\nScan. Organize. Understand.\n\n" +
                        "Built with Jetpack Compose, CameraX, Room, DataStore, WorkManager, ML Kit Text Recognition, OkHttp, and Coil.",
                    style = MaterialTheme.typography.bodySmall
                )
            },
            confirmButton = {
                TextButton(
                    onClick = { showLicensesDialog = false },
                    modifier = Modifier.height(48.dp)
                ) { Text(tr("Close", "បិទ")) }
            }
        )
    }
}

@Composable
private fun ProfileStatTile(
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    val ext = LocalMScanColors.current
    Column(
        modifier = modifier
            .clip(androidx.compose.foundation.shape.RoundedCornerShape(18.dp))
            .background(ext.glassSurfaceStrong)
            .padding(vertical = 10.dp, horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun GlassSettingsCard(
    title: String,
    content: @Composable () -> Unit
) {
    GlassSurface(
        shape = MScanRadii.CardShape,
        strong = false,
        shadowElevation = 10.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(18.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(Modifier.height(12.dp))
            content()
        }
    }
}

@Composable
private fun GlassSettingToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String? = null
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp)
            .let { if (testTag != null) it.testTag(testTag) else it },
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(Modifier.width(12.dp))
        MScanSpringSwitch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            labelDescription = title
        )
    }
}

private fun providerTagColor(provider: AiProvider, fallbackAccent: Color): Color = when (provider) {
    AiProvider.GEMINI -> fallbackAccent
    AiProvider.GROQ -> Color(0xFF7C3AED)
    AiProvider.OPENROUTER -> Color(0xFF0284C7)
    AiProvider.OPENAI -> Color(0xFF10A37F)
    AiProvider.CLAUDE -> Color(0xFFD97706)
}
