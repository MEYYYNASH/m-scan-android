package com.example.ui.profile

import androidx.compose.foundation.Image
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
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.core.ai.AiModelHealthTracker
import com.example.core.ai.AiProvider
import com.example.core.datastore.QualityPreset
import com.example.core.storage.DocumentStorageManager
import com.example.ui.MScanAppViewModel
import com.example.ui.components.GlassErrorCard
import com.example.ui.components.GlassOfflineBanner
import com.example.ui.components.GlassSurface
import com.example.ui.components.MScanIcons
import com.example.ui.components.MScanSpringSwitch
import com.example.ui.components.StaggeredReveal
import com.example.ui.components.pressScale
import com.example.ui.theme.CustomActionSwatches
import com.example.ui.theme.CustomSelectedSwatches
import com.example.ui.theme.LocalMScanColors
import com.example.ui.theme.MScanLime
import com.example.ui.theme.MScanOrange
import com.example.ui.theme.MScanRadii
import com.example.ui.theme.MScanThemePreset
import com.example.ui.theme.ThemeMode
import com.example.ui.theme.accessibleContentColor
import com.example.ui.theme.contrastRatio
import com.example.ui.theme.parseHexColor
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
    val keyCooldowns by AiModelHealthTracker.keyCooldownSnapshot.collectAsStateWithLifecycle()
    val isOnline by viewModel.isOnline.collectAsStateWithLifecycle()
    val lastError by viewModel.lastError.collectAsStateWithLifecycle()
    val ext = LocalMScanColors.current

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
                GlassOfflineBanner(message = "Offline mode. Update checks and live Ask AI require a network connection.")
            }
        }

        if (lastError != null) {
            item(key = "profile_error") {
                GlassErrorCard(
                    title = "Settings notice",
                    message = lastError ?: "Something went wrong.",
                    fixLabel = "Dismiss",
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
                                contentDescription = "Edit display name",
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
                        ProfileStatTile("Documents", "$totalDocs", Modifier.weight(1f))
                        ProfileStatTile("Pages", "$totalPages", Modifier.weight(1f))
                        ProfileStatTile("Storage", DocumentStorageManager.formatBytes(totalBytes), Modifier.weight(1f))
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

                GlassSettingsCard(title = "AI API keys & auto-rotation") {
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
                                text = "API key vault",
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
                                    hasMultiKeyRotation -> "Auto-rotation ON"
                                    hasApiKey -> "${savedApiKeys.size} key saved"
                                    else -> "Key required for AI"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = if (hasApiKey) ext.verifiedGreen else ext.onSelectedTint,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                    }

                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "Add unlimited backup keys (Gemini, ChatGPT, or Claude) using one clean input. When Key #1 reaches quota, M-Scan rotates automatically to your next key. Keys stay AES-256 encrypted on your device.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Spacer(Modifier.height(12.dp))
                    // Provider selector chips (single input box works for Gemini, ChatGPT, and Claude)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        AiProvider.entries.forEach { provider ->
                            val isSelected = selectedProvider == provider
                            val count = providerCounts[provider] ?: 0
                            val chipAccent = providerTagColor(provider, ext.actionAccent)
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .clip(MScanRadii.PillShape)
                                    .background(if (isSelected) chipAccent else ext.glassEdge)
                                    .border(
                                        1.dp,
                                        if (isSelected) Color.Transparent else ext.glassBorder,
                                        MScanRadii.PillShape
                                    )
                                    .pressScale { selectedProvider = provider }
                                    .testTag("settings_provider_chip_${provider.id}"),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = if (count > 0) "${provider.displayName} ($count)" else provider.displayName,
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium
                                    ),
                                    color = if (isSelected) Color.White else MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1
                                )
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
                        label = { Text("${selectedProvider.displayName} API key") },
                        placeholder = { Text("Paste ${selectedProvider.keyHint} token") },
                        singleLine = true,
                        isError = draftHasSpaces || draftTooShort,
                        supportingText = when {
                            draftHasSpaces -> ({ Text("API keys cannot contain spaces.") })
                            draftTooShort -> ({ Text("This key looks too short — copy the full ${selectedProvider.keyHint} token.") })
                            detectedProvider != null -> ({
                                Text(
                                    text = "Auto-detected: ${detectedProvider.displayName}",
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
                                    Text("Paste", style = MaterialTheme.typography.labelMedium)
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
                                text = "Add ${selectedProvider.displayName} key",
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
                                Text("Clear all", style = MaterialTheme.typography.labelLarge)
                            }
                        }
                    }

                    // Saved keys list (unlimited keys across Gemini, ChatGPT, Claude with live cooldown badges)
                    if (savedApiKeys.isNotEmpty()) {
                        Spacer(Modifier.height(14.dp))
                        Text(
                            text = "Saved keys (${savedApiKeys.size})",
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(Modifier.height(8.dp))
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
                                                        text = "Cooldown",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = MScanOrange
                                                    )
                                                } else if (sameProviderCount >= 2) {
                                                    Text(
                                                        text = if (entry.indexInProvider == 1) "Primary" else "Backup",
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
                                AiProvider.GEMINI -> "How to get a free Gemini API key (3 steps)"
                                AiProvider.OPENAI -> "How to get a ChatGPT (OpenAI) API key (3 steps)"
                                AiProvider.CLAUDE -> "How to get a Claude (Anthropic) API key (3 steps)"
                            }
                            val step2 = when (selectedProvider) {
                                AiProvider.GEMINI -> "2. Sign in with Google, tap \"Create API key\", and copy your key (AIza…). Add multiple keys for auto-rotation."
                                AiProvider.OPENAI -> "2. Sign in to OpenAI Platform, tap \"Create new secret key\", and copy your key (sk-…)."
                                AiProvider.CLAUDE -> "2. Sign in to Anthropic Console, create an API key, and copy your key (sk-ant-…)."
                            }
                            val btnText = when (selectedProvider) {
                                AiProvider.GEMINI -> "Get Free API Key (Google AI Studio)"
                                AiProvider.OPENAI -> "Get ChatGPT API Key (OpenAI)"
                                AiProvider.CLAUDE -> "Get Claude API Key (Anthropic)"
                            }
                            val footerNote = when (selectedProvider) {
                                AiProvider.GEMINI -> "Tip: Google's free tier has per-minute/daily limits — add 2+ keys above to rotate automatically. Avoid uploading sensitive personal IDs on a free-tier key."
                                AiProvider.OPENAI -> "Note: OpenAI API requires prepaid API credits (separate from ChatGPT Plus). ChatGPT models appear automatically in Chat AI."
                                AiProvider.CLAUDE -> "Note: Anthropic API requires prepaid API credits (separate from Claude Pro). Claude models appear automatically in Chat AI."
                            }
                            Text(
                                text = guideTitle,
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "1. Tap the button below to open ${selectedProvider.displayName}'s official API page.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = step2,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = "3. Return to m-scan, tap \"Paste\", then tap \"+ Add ${selectedProvider.displayName} key\".",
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

        // 3. Appearance & 5 Curated Themes + Custom Color Theme
        item(key = "profile_themes") {
            StaggeredReveal(index = 2) {
                GlassSettingsCard(title = "Themes and appearance") {
                    Text(
                        text = "Color mode",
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
                        text = "Color theme (10 curated + custom)",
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
                                Text("Custom accent color", style = MaterialTheme.typography.labelLarge)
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

                                Text("Custom selected tint", style = MaterialTheme.typography.labelLarge)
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
                                        Text("Apply colors", style = MaterialTheme.typography.labelLarge)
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
            StaggeredReveal(index = 3) {
                GlassSettingsCard(title = "App updates") {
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
                            Text("Configure", color = ext.actionAccent)
                        }
                    }

                    GlassSettingToggleRow(
                        title = "Beta releases",
                        subtitle = "Include pre-release GitHub tags when checking",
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
                        Text("Check for updates", style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
        }

        // 5. Scan and PDF quality + preferences
        item(key = "profile_scan_defaults") {
            StaggeredReveal(index = 4) {
                GlassSettingsCard(title = "Scan and PDF quality") {
                    Text(
                        text = "Scan resolution",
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
                        text = "PDF export quality",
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
                        title = "Auto capture",
                        subtitle = "Capture when edges stay steady",
                        checked = prefs.autoCaptureEnabled,
                        onCheckedChange = { viewModel.setAutoCapture(it) }
                    )
                    GlassSettingToggleRow(
                        title = "Auto enhancement",
                        subtitle = "Boost contrast on new scans",
                        checked = prefs.autoEnhanceEnabled,
                        onCheckedChange = { viewModel.setAutoEnhance(it) }
                    )
                    GlassSettingToggleRow(
                        title = "Activity notifications",
                        subtitle = "Library and update notices on Home",
                        checked = prefs.notificationsEnabled,
                        onCheckedChange = { viewModel.setNotificationsEnabled(it) }
                    )
                }
            }
        }

        // 6. Privacy and about
        item(key = "profile_privacy") {
            StaggeredReveal(index = 5) {
                GlassSettingsCard(title = "Privacy and about") {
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
                            Text("Privacy and security", style = MaterialTheme.typography.titleSmall)
                            Text(
                                text = "Local storage, encrypted API key, and verified updates",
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
                            Text("About M-Scan", style = MaterialTheme.typography.titleSmall)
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
            title = { Text("Display name", style = MaterialTheme.typography.titleLarge) },
            text = {
                OutlinedTextField(
                    value = nameDraft,
                    onValueChange = { nameDraft = it },
                    label = { Text("Your name") },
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
                ) { Text("Save") }
            },
            dismissButton = {
                TextButton(
                    onClick = { showEditNameDialog = false },
                    modifier = Modifier.height(48.dp)
                ) { Text("Cancel") }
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
                ) { Text("Save") }
            },
            dismissButton = {
                TextButton(
                    onClick = { showRepoConfigDialog = false },
                    modifier = Modifier.height(48.dp)
                ) { Text("Cancel") }
            }
        )
    }

    if (showPrivacyDialog) {
        AlertDialog(
            onDismissRequest = { showPrivacyDialog = false },
            shape = MScanRadii.CardShape,
            title = { Text("Privacy and security", style = MaterialTheme.typography.titleLarge) },
            text = {
                Text(
                    text = "All scans, PDFs, folders, and OCR indexes stay in private on-device storage.\n\n" +
                        "Your Ask AI API key token is encrypted with Android Keystore AES-256-GCM and sent only over HTTPS to Gemini when you ask a question.\n\n" +
                        "External file writes use Android Storage Access Framework with explicit user permission, and APK updates verify file size, SHA-256 checksum, package ID, and signing certificate.",
                    style = MaterialTheme.typography.bodyMedium
                )
            },
            confirmButton = {
                Button(
                    onClick = { showPrivacyDialog = false },
                    shape = MScanRadii.PillShape,
                    modifier = Modifier.height(48.dp)
                ) { Text("Done") }
            }
        )
    }

    if (showLicensesDialog) {
        AlertDialog(
            onDismissRequest = { showLicensesDialog = false },
            shape = MScanRadii.CardShape,
            title = { Text("About M-Scan", style = MaterialTheme.typography.titleLarge) },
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
                ) { Text("Close") }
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
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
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
    AiProvider.OPENAI -> Color(0xFF10A37F)
    AiProvider.CLAUDE -> Color(0xFFD97706)
}

