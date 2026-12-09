package com.example.ui.assistant

import android.content.Intent
import android.net.Uri
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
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
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.ai.AiProgressMath
import com.example.ui.MScanAppViewModel
import com.example.ui.components.GlassEmptyState
import com.example.ui.components.GlassErrorCard
import com.example.ui.components.GlassSurface
import com.example.ui.components.MScanIcons
import com.example.ui.components.pressScale
import com.example.ui.theme.LocalMScanColors
import com.example.ui.theme.LocalReducedMotion
import com.example.ui.theme.MScanRadii

private val RESEARCH_STEPS = listOf(
    "Submit research brief",
    "Plan & explore web sources",
    "Verify & synthesize findings",
    "Cited report ready"
)

@Composable
fun DeepResearchTab(
    viewModel: MScanAppViewModel,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    val state by viewModel.deepResearchState.collectAsStateWithLifecycle()
    val hasApiKey by viewModel.hasApiKey.collectAsStateWithLifecycle()
    val isOnline by viewModel.isOnline.collectAsStateWithLifecycle()
    val activeDocs by viewModel.activeDocuments.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val ext = LocalMScanColors.current

    var queryInput by rememberSaveable { mutableStateOf(state.query) }

    val quickTopics = remember(activeDocs) {
        buildList {
            activeDocs.firstOrNull()?.let { doc ->
                add("Research background and regulations related to ${doc.name.substringBeforeLast('.')}")
            }
            add("Compare Cambodia e-invoicing and digital tax rules in 2026")
            add("Best practices for long-term PDF/A document archiving")
        }
    }

    LazyColumn(
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 6.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (!hasApiKey) {
            item(key = "research_key_notice") {
                GlassSurface(
                    shape = MScanRadii.CardShape,
                    strong = false,
                    borderColor = ext.glassBorder,
                    borderWidth = 1.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(MScanIcons.Globe, null, tint = ext.actionAccent, modifier = Modifier.size(20.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Search-Grounded Gemini ready",
                                style = MaterialTheme.typography.titleSmall
                            )
                            Text(
                                text = "Runs automatically via Firebase AI Logic with Google Search. Add an API key in Settings to prioritize the deep-research agent when quota allows.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }

        // Research brief input card
        item(key = "research_input_card") {
            GlassSurface(
                shape = MScanRadii.CardShape,
                strong = true,
                shadowElevation = 10.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text("Research topic or question", style = MaterialTheme.typography.titleMedium)
                    OutlinedTextField(
                        value = queryInput,
                        onValueChange = { queryInput = it },
                        enabled = !state.isRunning,
                        minLines = 3,
                        maxLines = 6,
                        placeholder = {
                            Text("Ask an in-depth question to research across the web...")
                        },
                        shape = MScanRadii.SmallShape,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("research_query_input")
                    )

                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(quickTopics) { topic ->
                            Box(
                                modifier = Modifier
                                    .height(42.dp)
                                    .clip(MScanRadii.PillShape)
                                    .background(ext.glassEdge)
                                    .pressScale(enabled = !state.isRunning) { queryInput = topic }
                                    .padding(horizontal = 14.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = topic,
                                    style = MaterialTheme.typography.bodySmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Button(
                            onClick = { viewModel.startDeepResearch(queryInput) },
                            enabled = isOnline && !state.isRunning && queryInput.isNotBlank(),
                            shape = MScanRadii.PillShape,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = ext.actionAccent,
                                contentColor = ext.onActionAccent
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .height(50.dp)
                                .testTag("research_start_btn")
                        ) {
                            Icon(MScanIcons.Globe, null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(if (state.isRunning) "Researching..." else "Run Deep Research")
                        }
                        if (state.isRunning) {
                            OutlinedButton(
                                onClick = { viewModel.cancelDeepResearch() },
                                shape = MScanRadii.PillShape,
                                modifier = Modifier
                                    .height(50.dp)
                                    .testTag("research_cancel_btn")
                            ) {
                                Text("Cancel")
                            }
                        }
                    }
                }
            }
        }

        // Live progress timeline while running
        if (state.isRunning) {
            item(key = "research_progress_timeline") {
                val reducedMotion = LocalReducedMotion.current
                val animatedFraction by animateFloatAsState(
                    targetValue = AiProgressMath.clampFraction(state.progressFraction),
                    animationSpec = if (reducedMotion) tween(0) else tween(240),
                    label = "research_progress_fraction"
                )
                val percentInt = AiProgressMath.toPercent(animatedFraction)
                GlassSurface(
                    shape = MScanRadii.CardShape,
                    strong = true,
                    borderColor = ext.actionAccent.copy(alpha = 0.50f),
                    borderWidth = 1.2.dp,
                    shadowElevation = 10.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("research_progress_card")
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                modifier = Modifier.weight(1f),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(34.dp)
                                        .clip(MScanRadii.SmallShape)
                                        .background(ext.selectedTint),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = MScanIcons.Globe,
                                        contentDescription = null,
                                        tint = ext.onSelectedTint,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                                Text(
                                    text = "Autonomous research",
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold)
                                )
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = "${state.elapsedSeconds}s",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Surface(
                                    shape = MScanRadii.PillShape,
                                    color = ext.actionAccent
                                ) {
                                    Text(
                                        text = "$percentInt%",
                                        style = MaterialTheme.typography.labelLarge.copy(
                                            fontWeight = FontWeight.Bold,
                                            fontFeatureSettings = "tnum"
                                        ),
                                        color = ext.onActionAccent,
                                        modifier = Modifier
                                            .padding(horizontal = 12.dp, vertical = 4.dp)
                                            .testTag("research_progress_percent")
                                    )
                                }
                            }
                        }

                        LinearProgressIndicator(
                            progress = { animatedFraction },
                            color = ext.actionAccent,
                            trackColor = ext.glassEdge,
                            strokeCap = StrokeCap.Round,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(9.dp)
                                .clip(MScanRadii.PillShape)
                        )

                        Text(
                            text = state.phaseLabel.ifBlank { "Analyzing sources..." },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        RESEARCH_STEPS.forEachIndexed { idx, stepLabel ->
                            val completed = idx < state.phaseIndex
                            val current = idx == state.phaseIndex
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(22.dp)
                                        .clip(CircleShape)
                                        .background(
                                            when {
                                                completed -> ext.verifiedGreen
                                                current -> ext.actionAccent
                                                else -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f)
                                            }
                                        ),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (completed) {
                                        Icon(
                                            MScanIcons.Check,
                                            null,
                                            tint = ext.onActionAccent,
                                            modifier = Modifier.size(13.dp)
                                        )
                                    }
                                }
                                Text(
                                    text = stepLabel,
                                    style = MaterialTheme.typography.bodySmall.copy(
                                        fontWeight = if (current) FontWeight.SemiBold else FontWeight.Normal
                                    ),
                                    color = if (current || completed) {
                                        MaterialTheme.colorScheme.onSurface
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }

        state.error?.let { err ->
            item(key = "research_error") {
                val needsSettings = err.contains("App Check", ignoreCase = true) ||
                    err.contains("API key", ignoreCase = true)
                GlassErrorCard(
                    title = "Deep Research failed",
                    message = err,
                    fixLabel = "Retry",
                    onFix = { viewModel.startDeepResearch(queryInput) },
                    secondaryLabel = if (needsSettings) "Open Settings" else null,
                    onSecondary = if (needsSettings) onOpenSettings else null
                )
            }
        }

        // Cited research report viewer
        state.result?.let { report ->
            item(key = "research_report_card") {
                GlassSurface(
                    shape = MScanRadii.CardShape,
                    strong = true,
                    shadowElevation = 10.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Deep Research report", style = MaterialTheme.typography.titleMedium)
                                Text(
                                    text = "${report.engineLabel} · ${report.durationSeconds}s · ${report.citations.size} cited source(s)",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(CircleShape)
                                    .background(ext.glassEdge)
                                    .pressScale {
                                        clipboard.setText(AnnotatedString(report.reportText))
                                        viewModel.postStatusMessage("Copied research report")
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(MScanIcons.Duplicate, "Copy report", modifier = Modifier.size(18.dp))
                            }
                        }

                        SelectionContainer {
                            Text(
                                text = report.reportText,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }

                        if (report.citations.isNotEmpty()) {
                            Text(
                                text = "Sources & citations",
                                style = MaterialTheme.typography.titleSmall
                            )
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(report.citations, key = { it.url }) { citation ->
                                    Box(
                                        modifier = Modifier
                                            .height(44.dp)
                                            .clip(RoundedCornerShape(14.dp))
                                            .background(ext.selectedTint.copy(alpha = 0.72f))
                                            .border(1.dp, ext.glassBorder, RoundedCornerShape(14.dp))
                                            .pressScale {
                                                runCatching {
                                                    context.startActivity(
                                                        Intent(Intent.ACTION_VIEW, Uri.parse(citation.url))
                                                    )
                                                }
                                            }
                                            .padding(horizontal = 12.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Icon(
                                                MScanIcons.ArrowUpRight,
                                                contentDescription = "Open source",
                                                tint = ext.onSelectedTint,
                                                modifier = Modifier.size(15.dp)
                                            )
                                            Text(
                                                text = citation.title.take(32),
                                                style = MaterialTheme.typography.labelMedium,
                                                color = ext.onSelectedTint,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        Button(
                            onClick = {
                                val fullDoc = buildString {
                                    appendLine("Research Question: ${report.query}")
                                    appendLine()
                                    appendLine(report.reportText)
                                    if (report.citations.isNotEmpty()) {
                                        appendLine()
                                        appendLine("Sources:")
                                        report.citations.forEachIndexed { i, c ->
                                            appendLine("${i + 1}. ${c.title} - ${c.url}")
                                        }
                                    }
                                }
                                viewModel.saveAiTextToLibrary("Deep_Research_Report", fullDoc)
                            },
                            shape = MScanRadii.PillShape,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.onBackground,
                                contentColor = MaterialTheme.colorScheme.background
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(50.dp)
                                .testTag("research_save_report_btn")
                        ) {
                            Icon(MScanIcons.Save, null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Save report to My Scans")
                        }
                    }
                }
            }
        } ?: if (!state.isRunning) {
            item(key = "research_empty_state") {
                GlassEmptyState(
                    icon = MScanIcons.Globe,
                    title = "Autonomous web research",
                    subtitle = "Plans multi-step searches, reads web sources, and compiles a cited report you can save directly to M-Scan."
                )
            }
        } else Unit
    }
}
