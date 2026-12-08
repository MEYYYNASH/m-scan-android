package com.example.ui.search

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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.database.DocumentEntity
import com.example.core.database.DocumentFileType
import com.example.core.database.TagMetadata
import com.example.ui.MScanAppViewModel
import com.example.ui.components.DocumentItemCard
import com.example.ui.components.GlassEditTagsDialog
import com.example.ui.components.GlassEmptyState
import com.example.ui.components.GlassErrorCard
import com.example.ui.components.GlassOfflineBanner
import com.example.ui.components.GlassSkeletonCard
import com.example.ui.components.GlassSurface
import com.example.ui.components.MScanIcons
import com.example.ui.components.StaggeredReveal
import com.example.ui.components.pressScale
import com.example.ui.theme.LocalMScanColors
import com.example.ui.theme.MScanRadii
import java.io.File

@Composable
fun SearchScreen(
    viewModel: MScanAppViewModel,
    onOpenDocument: (Long) -> Unit,
    onOpenOcr: (Long) -> Unit,
    onOpenAi: (Long) -> Unit
) {
    val query by viewModel.searchQuery.collectAsStateWithLifecycle()
    val rawResults by viewModel.searchResults.collectAsStateWithLifecycle()
    val activeDocs by viewModel.activeDocuments.collectAsStateWithLifecycle()
    val availableTags by viewModel.availableTags.collectAsStateWithLifecycle()
    val recentSearches by viewModel.recentSearches.collectAsStateWithLifecycle()
    val isOnline by viewModel.isOnline.collectAsStateWithLifecycle()
    val isLibraryLoaded by viewModel.isLibraryLoaded.collectAsStateWithLifecycle()
    val lastError by viewModel.lastError.collectAsStateWithLifecycle()
    val ext = LocalMScanColors.current
    val context = LocalContext.current

    var typeFilter by remember { mutableStateOf<DocumentFileType?>(null) }
    var tagFilter by remember { mutableStateOf<String?>(null) }
    var editTagsTarget by remember { mutableStateOf<DocumentEntity?>(null) }

    val searchTags = remember(activeDocs, availableTags) {
        TagMetadata.normalizeTagList(activeDocs.flatMap { it.tagList } + availableTags)
    }

    val filteredResults = remember(rawResults, activeDocs, query, typeFilter, tagFilter) {
        val base = if (query.isBlank() && tagFilter != null) activeDocs else rawResults
        base.filter { doc ->
            (typeFilter == null || doc.typeEnum == typeFilter) &&
                TagMetadata.matchesTag(doc.tags, tagFilter)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Transparent)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(top = 14.dp)
    ) {
        Column(modifier = Modifier.padding(horizontal = 20.dp)) {
            if (!isOnline) {
                GlassOfflineBanner(
                    message = "Searching your offline document index and extracted OCR text."
                )
                Spacer(Modifier.height(10.dp))
            }

            if (lastError != null) {
                GlassErrorCard(
                    title = "Search issue",
                    message = lastError ?: "Unable to complete action.",
                    fixLabel = "Dismiss",
                    onFix = { viewModel.clearLastError() }
                )
                Spacer(Modifier.height(10.dp))
            }

            StaggeredReveal(index = 0) {
                Column {
                    Text(
                        text = "Search",
                        style = MaterialTheme.typography.headlineLarge,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = "File names, tags, folders and OCR text",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Spacer(Modifier.height(14.dp))

            // Glass search field (pill shape)
            StaggeredReveal(index = 1) {
                GlassSurface(
                    shape = MScanRadii.PillShape,
                    strong = false,
                    shadowElevation = 10.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(start = 18.dp, end = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = MScanIcons.Search,
                            contentDescription = "Search",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(Modifier.width(10.dp))
                        Box(
                            modifier = Modifier.weight(1f),
                            contentAlignment = Alignment.CenterStart
                        ) {
                            if (query.isEmpty()) {
                                Text(
                                    text = "Search documents or OCR keywords",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            BasicTextField(
                                value = query,
                                onValueChange = { viewModel.setSearchQuery(it) },
                                singleLine = true,
                                textStyle = MaterialTheme.typography.bodyMedium.copy(
                                    color = MaterialTheme.colorScheme.onSurface
                                ),
                                cursorBrush = SolidColor(ext.actionAccent),
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                keyboardActions = KeyboardActions(onSearch = { viewModel.submitSearch(query) }),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("search_input_field")
                            )
                        }
                        if (query.isNotEmpty()) {
                            IconButton(
                                onClick = { viewModel.setSearchQuery("") },
                                modifier = Modifier.size(48.dp)
                            ) {
                                Icon(
                                    imageVector = MScanIcons.Close,
                                    contentDescription = "Clear search",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(10.dp))

        // Single calm compact filter bar (File Type dropdown + Metadata Tag dropdown + Clear)
        var typeMenuOpen by remember { mutableStateOf(false) }
        var tagMenuOpen by remember { mutableStateOf(false) }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box {
                SearchFilterTile(
                    label = typeFilter?.let { "Type: ${it.label} ▾" } ?: "All types ▾",
                    selected = typeFilter != null,
                    onClick = { typeMenuOpen = true }
                )
                DropdownMenu(
                    expanded = typeMenuOpen,
                    onDismissRequest = { typeMenuOpen = false }
                ) {
                    DropdownMenuItem(
                        text = { Text("All types") },
                        onClick = { typeFilter = null; typeMenuOpen = false }
                    )
                    listOf(
                        DocumentFileType.PDF,
                        DocumentFileType.JPG,
                        DocumentFileType.PNG,
                        DocumentFileType.TXT
                    ).forEach { ft ->
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = ft.label,
                                    color = if (typeFilter == ft) ext.actionAccent else MaterialTheme.colorScheme.onSurface
                                )
                            },
                            onClick = { typeFilter = ft; typeMenuOpen = false }
                        )
                    }
                }
            }

            Box(modifier = Modifier.testTag("search_tag_filter_row")) {
                SearchFilterTile(
                    label = tagFilter?.let { "#$it ▾" } ?: "All tags ▾",
                    selected = tagFilter != null,
                    onClick = { tagMenuOpen = true }
                )
                DropdownMenu(
                    expanded = tagMenuOpen,
                    onDismissRequest = { tagMenuOpen = false }
                ) {
                    DropdownMenuItem(
                        text = { Text("All tags") },
                        onClick = { tagFilter = null; tagMenuOpen = false }
                    )
                    searchTags.forEach { tag ->
                        val isSel = tagFilter.equals(tag, ignoreCase = true)
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = "#$tag",
                                    color = if (isSel) ext.actionAccent else MaterialTheme.colorScheme.onSurface
                                )
                            },
                            onClick = { tagFilter = tag; tagMenuOpen = false }
                        )
                    }
                }
            }

            if (typeFilter != null || tagFilter != null) {
                TextButton(
                    onClick = {
                        typeFilter = null
                        tagFilter = null
                    },
                    modifier = Modifier.height(48.dp)
                ) {
                    Text("Reset", color = ext.actionAccent)
                }
            }
        }

        Spacer(Modifier.height(10.dp))

        if (!isLibraryLoaded) {
            LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 118.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(3) { GlassSkeletonCard() }
            }
        } else if (query.isBlank() && tagFilter == null) {
            LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 118.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                item(key = "suggested_searches") {
                    StaggeredReveal(index = 2) {
                        Column {
                            Text(
                                text = "Try searching for",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(Modifier.height(10.dp))
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(listOf("Invoice", "Contract", "Receipt", "Proposal", "Notes")) { suggestion ->
                                    SearchFilterTile(
                                        label = suggestion,
                                        selected = false,
                                        onClick = { viewModel.submitSearch(suggestion) }
                                    )
                                }
                            }
                        }
                    }
                }

                if (recentSearches.isNotEmpty()) {
                    item(key = "recent_header") {
                        Spacer(Modifier.height(6.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Recent searches",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onBackground
                            )
                            TextButton(
                                onClick = { viewModel.clearSearchHistory() },
                                modifier = Modifier.height(48.dp)
                            ) {
                                Text("Clear all", color = ext.actionAccent)
                            }
                        }
                    }
                    items(recentSearches, key = { it.query }) { item ->
                        GlassSurface(
                            shape = MScanRadii.SmallShape,
                            shadowElevation = 4.dp,
                            modifier = Modifier
                                .fillMaxWidth()
                                .pressScale { viewModel.submitSearch(item.query) }
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 14.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = MScanIcons.History,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(10.dp))
                                Text(
                                    text = item.query,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.weight(1f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                IconButton(
                                    onClick = { viewModel.removeSearchHistory(item.query) },
                                    modifier = Modifier.size(48.dp)
                                ) {
                                    Icon(
                                        imageVector = MScanIcons.Close,
                                        contentDescription = "Remove search",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        } else if (filteredResults.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(horizontal = 20.dp),
                contentAlignment = Alignment.Center
            ) {
                GlassEmptyState(
                    icon = MScanIcons.Search,
                    title = "No matching documents",
                    subtitle = "Try another keyword, switch file type filters, or run OCR on scanned files so their text is indexed.",
                    actionLabel = "Clear search",
                    onAction = {
                        viewModel.setSearchQuery("")
                        typeFilter = null
                        tagFilter = null
                    }
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 118.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item(key = "result_count") {
                    val scopeLabel = buildString {
                        if (query.isNotBlank()) append(" for \"$query\"")
                        if (!tagFilter.isNullOrBlank()) append(" in #$tagFilter")
                    }
                    Text(
                        text = "${filteredResults.size} ${if (filteredResults.size == 1) "result" else "results"}$scopeLabel",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                items(filteredResults, key = { it.id }) { doc ->
                    Column(
                        modifier = Modifier.animateItem(),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        DocumentItemCard(
                            document = doc,
                            onClick = {
                                viewModel.submitSearch(query)
                                onOpenDocument(doc.id)
                            },
                            onFavoriteClick = { viewModel.toggleFavorite(doc) },
                            onRenameClick = { onOpenDocument(doc.id) },
                            onEditTagsClick = { editTagsTarget = doc },
                            onShareClick = {
                                val file = File(doc.filePath)
                                if (file.exists()) {
                                    context.startActivity(viewModel.storageManager.createShareIntent(file, doc.mimeType))
                                }
                            },
                            onOcrClick = { onOpenOcr(doc.id) },
                            onAiClick = { onOpenAi(doc.id) },
                            onMoveClick = { onOpenDocument(doc.id) },
                            onDuplicateClick = { viewModel.duplicateDocument(doc.id) },
                            onDeleteClick = { viewModel.moveToTrash(listOf(doc.id)) }
                        )

                        // Highlighted OCR text snippet
                        val matchIdx = if (query.isNotBlank()) doc.ocrText.indexOf(query, ignoreCase = true) else -1
                        if (matchIdx >= 0) {
                            val start = (matchIdx - 32).coerceAtLeast(0)
                            val end = (matchIdx + query.length + 72).coerceAtMost(doc.ocrText.length)
                            val rawSnippet = doc.ocrText.substring(start, end).replace("\n", " ")
                            val relStart = (matchIdx - start).coerceIn(0, rawSnippet.length)
                            val relEnd = (relStart + query.length).coerceIn(relStart, rawSnippet.length)

                            val annotated = buildAnnotatedString {
                                if (start > 0) append("...")
                                append(rawSnippet.substring(0, relStart))
                                withStyle(
                                    SpanStyle(
                                        background = ext.selectedTint,
                                        color = ext.onSelectedTint,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                ) {
                                    append(rawSnippet.substring(relStart, relEnd))
                                }
                                append(rawSnippet.substring(relEnd))
                                if (end < doc.ocrText.length) append("...")
                            }

                            GlassSurface(
                                shape = MScanRadii.SmallShape,
                                shadowElevation = 2.dp,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.Top
                                ) {
                                    Icon(
                                        imageVector = MScanIcons.OcrText,
                                        contentDescription = "OCR match",
                                        tint = ext.actionAccent,
                                        modifier = Modifier
                                            .padding(top = 2.dp)
                                            .size(16.dp)
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        text = annotated,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    editTagsTarget?.let { target ->
        GlassEditTagsDialog(
            documentName = target.name,
            initialTags = target.tagList,
            availableTags = availableTags,
            onDismiss = { editTagsTarget = null },
            onSaveTags = { updatedTags ->
                viewModel.updateDocumentTags(target.id, updatedTags)
                editTagsTarget = null
            }
        )
    }
}

@Composable
private fun SearchFilterTile(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    val ext = LocalMScanColors.current
    Box(
        modifier = Modifier
            .height(48.dp)
            .pressScale(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .height(38.dp)
                .clip(MScanRadii.PillShape)
                .background(if (selected) ext.selectedTint else ext.glassSurface)
                .border(
                    width = 1.dp,
                    color = if (selected) ext.actionAccent.copy(alpha = 0.45f) else ext.glassBorder,
                    shape = MScanRadii.PillShape
                )
                .padding(horizontal = 16.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = if (selected) ext.onSelectedTint else MaterialTheme.colorScheme.onSurface
            )
        }
    }
}
