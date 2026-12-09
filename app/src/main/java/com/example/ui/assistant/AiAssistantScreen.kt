package com.example.ui.assistant

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.MScanAppViewModel
import com.example.ui.components.GlassOfflineBanner
import com.example.ui.components.GlassSurface
import com.example.ui.components.MScanIcons
import com.example.ui.components.pressScale
import com.example.ui.theme.LocalMScanColors
import com.example.ui.theme.MScanRadii

enum class AiHubTab(
    val routeKey: String,
    val label: String,
    val icon: ImageVector,
    val testTag: String
) {
    DOCS("docs", "Docs & Files", MScanIcons.Document, "ai_tab_docs"),
    TRANSLATE("translate", "Live Translate", MScanIcons.Translate, "ai_tab_translate"),
    TRANSCRIBE("transcribe", "Transcribe", MScanIcons.AudioWave, "ai_tab_transcribe"),
    RESEARCH("research", "Deep Research", MScanIcons.Globe, "ai_tab_research");

    companion object {
        fun fromKey(key: String?): AiHubTab =
            entries.firstOrNull { it.routeKey.equals(key, ignoreCase = true) } ?: DOCS
    }
}

@Composable
fun AiAssistantScreen(
    viewModel: MScanAppViewModel,
    initialDocumentId: Long?,
    initialTabKey: String = "docs",
    onBack: () -> Unit,
    onOpenOcr: (Long) -> Unit,
    onOpenSettings: () -> Unit
) {
    val activeDocs by viewModel.activeDocuments.collectAsStateWithLifecycle()
    val isOnline by viewModel.isOnline.collectAsStateWithLifecycle()
    val ext = LocalMScanColors.current

    var activeTabName by rememberSaveable(initialTabKey) {
        mutableStateOf(AiHubTab.fromKey(initialTabKey).name)
    }
    val activeTab = remember(activeTabName) {
        runCatching { AiHubTab.valueOf(activeTabName) }.getOrDefault(AiHubTab.DOCS)
    }

    var selectedDocId by remember(initialDocumentId, activeDocs) {
        mutableStateOf(initialDocumentId ?: activeDocs.firstOrNull()?.id)
    }

    val headerGradient = remember(ext.actionAccent, ext.isDark) {
        Brush.verticalGradient(
            colors = listOf(
                ext.actionAccent.copy(alpha = if (ext.isDark) 0.11f else 0.06f),
                Color.Transparent
            )
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Transparent)
            .navigationBarsPadding()
            .imePadding()
    ) {
        // Unified AI Hub header + mode pill switcher
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(headerGradient)
                .statusBarsPadding()
                .padding(top = 10.dp, bottom = 10.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                GlassSurface(
                    shape = MScanRadii.PillShape,
                    strong = false,
                    shadowElevation = 6.dp,
                    modifier = Modifier
                        .size(48.dp)
                        .pressScale(onClick = onBack)
                        .testTag("ai_hub_back_btn")
                ) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = MScanIcons.ArrowBack,
                            contentDescription = "Back",
                            tint = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(21.dp)
                        )
                    }
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "AI Hub",
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = when (activeTab) {
                            AiHubTab.DOCS -> "Gemini AI · PDF & Office analyzer"
                            AiHubTab.TRANSLATE -> "Live captions, translation & AI voice reply"
                            AiHubTab.TRANSCRIBE -> "Real-time Khmer & English captions + AI reply"
                            AiHubTab.RESEARCH -> "Deep Research & Search-Grounded Gemini"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // Glass mode pill bar
            LazyRow(
                contentPadding = PaddingValues(horizontal = 18.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(AiHubTab.entries, key = { it.name }) { tab ->
                    val selected = tab == activeTab
                    GlassSurface(
                        shape = MScanRadii.PillShape,
                        strong = !selected,
                        fillColor = if (selected) ext.actionAccent else null,
                        borderColor = if (selected) Color.White.copy(alpha = 0.25f) else null,
                        shadowElevation = if (selected) 8.dp else 4.dp,
                        modifier = Modifier
                            .height(48.dp)
                            .pressScale { activeTabName = tab.name }
                            .testTag(tab.testTag)
                    ) {
                        Box(
                            modifier = Modifier
                                .height(48.dp)
                                .padding(horizontal = 16.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(7.dp)
                            ) {
                                Icon(
                                    imageVector = tab.icon,
                                    contentDescription = tab.label,
                                    tint = if (selected) ext.onActionAccent else MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = tab.label,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = if (selected) ext.onActionAccent else MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                }
            }
        }

        if (!isOnline) {
            Box(modifier = Modifier.padding(horizontal = 18.dp, vertical = 4.dp)) {
                GlassOfflineBanner(
                    message = "You are offline. Connect to the internet to run Gemini AI tools."
                )
            }
        }

        when (activeTab) {
            AiHubTab.DOCS -> AiDocsTab(
                viewModel = viewModel,
                selectedDocId = selectedDocId,
                onSelectDocId = { selectedDocId = it },
                onOpenOcr = onOpenOcr,
                onOpenSettings = onOpenSettings,
                modifier = Modifier.weight(1f)
            )
            AiHubTab.TRANSLATE -> LiveTranslateTab(
                viewModel = viewModel,
                onOpenSettings = onOpenSettings,
                modifier = Modifier.weight(1f)
            )
            AiHubTab.TRANSCRIBE -> TranscribeAudioTab(
                viewModel = viewModel,
                onAskAiWithSavedDocument = { savedDocId ->
                    selectedDocId = savedDocId
                    viewModel.clearUploadedFileAnalysis()
                    activeTabName = AiHubTab.DOCS.name
                },
                onOpenSettings = onOpenSettings,
                modifier = Modifier.weight(1f)
            )
            AiHubTab.RESEARCH -> DeepResearchTab(
                viewModel = viewModel,
                onOpenSettings = onOpenSettings,
                modifier = Modifier.weight(1f)
            )
        }
    }
}
