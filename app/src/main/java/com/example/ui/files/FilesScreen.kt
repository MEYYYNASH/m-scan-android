package com.example.ui.files

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.example.core.database.DocumentEntity
import com.example.core.database.DocumentFileType
import com.example.core.database.FolderWithStats
import com.example.core.database.TagMetadata
import com.example.core.storage.DocumentStorageManager
import com.example.ui.MScanAppViewModel
import com.example.ui.components.DocumentItemCard
import com.example.ui.components.GlassEditTagsDialog
import com.example.ui.components.GlassEmptyState
import com.example.ui.components.GlassErrorCard
import com.example.ui.components.GlassFileMenuPopover
import com.example.ui.components.GlassOfflineBanner
import com.example.ui.components.GlassSkeletonCard
import com.example.ui.components.GlassSurface
import com.example.ui.components.MScanIcons
import com.example.ui.components.StaggeredReveal
import com.example.ui.components.pressScale
import com.example.ui.theme.LocalMScanColors
import com.example.ui.theme.LocalReducedMotion
import com.example.ui.theme.MScanMotion
import com.example.ui.theme.MScanRadii
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class SortOption(val label: String) {
    DATE_DESC("Newest first"),
    NAME_ASC("Name (A to Z)"),
    SIZE_DESC("Largest first")
}

@Composable
fun FilesScreen(
    viewModel: MScanAppViewModel,
    initialFolderId: Long? = null,
    folderSelectionNonce: Int = 0,
    onOpenScanner: () -> Unit,
    onOpenDocument: (Long) -> Unit,
    onOpenOcr: (Long) -> Unit,
    onOpenAi: (Long) -> Unit
) {
    val activeDocs by viewModel.activeDocuments.collectAsStateWithLifecycle()
    val scannedDocs by viewModel.scannedDocuments.collectAsStateWithLifecycle()
    val recentOcrHistory by viewModel.recentOcrHistory.collectAsStateWithLifecycle()
    val trashedDocs by viewModel.deletedDocuments.collectAsStateWithLifecycle()
    val folders by viewModel.foldersWithStats.collectAsStateWithLifecycle()
    val availableTags by viewModel.availableTags.collectAsStateWithLifecycle()
    val isOnline by viewModel.isOnline.collectAsStateWithLifecycle()
    val isLibraryLoaded by viewModel.isLibraryLoaded.collectAsStateWithLifecycle()
    val lastError by viewModel.lastError.collectAsStateWithLifecycle()
    val ext = LocalMScanColors.current
    val context = LocalContext.current

    var selectedFolderId by remember { mutableStateOf(initialFolderId) }
    var showTrash by remember { mutableStateOf(false) }
    var showScansOnly by remember { mutableStateOf(false) }
    var showOcrHistory by remember { mutableStateOf(false) }

    LaunchedEffect(initialFolderId, folderSelectionNonce) {
        if (folderSelectionNonce > 0) {
            selectedFolderId = initialFolderId
            showTrash = false
            showScansOnly = false
            showOcrHistory = false
        }
    }
    var typeFilter by remember { mutableStateOf<DocumentFileType?>(null) }
    var selectedTagFilter by remember { mutableStateOf<String?>(null) }
    var sortOption by remember { mutableStateOf(SortOption.DATE_DESC) }
    var isGridView by remember { mutableStateOf(false) }
    var sortMenuOpen by remember { mutableStateOf(false) }
    var selectionMode by remember { mutableStateOf(false) }
    val selectedIds = remember { mutableStateListOf<Long>() }

    var showFilterSheet by remember { mutableStateOf(false) }
    var showNewFolderDialog by remember { mutableStateOf(false) }
    var newFolderName by remember { mutableStateOf("") }
    var renameDoc by remember { mutableStateOf<DocumentEntity?>(null) }
    var renameInput by remember { mutableStateOf("") }
    var moveDocIds by remember { mutableStateOf<List<Long>?>(null) }
    var editTagsDoc by remember { mutableStateOf<DocumentEntity?>(null) }

    val safImportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments()
    ) { uris: List<Uri> ->
        if (uris.isNotEmpty()) viewModel.importDocuments(uris, selectedFolderId)
    }

    val photoImportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia(maxItems = 20)
    ) { uris: List<Uri> ->
        if (uris.isNotEmpty()) viewModel.importDocuments(uris, selectedFolderId)
    }

    val orderedFolders = remember(folders) {
        folders.sortedBy { f ->
            when {
                f.name.equals("Project Files", ignoreCase = true) -> 0
                f.name.equals("My Scans", ignoreCase = true) -> 1
                else -> 2
            }
        }
    }

    val libraryTagsForFilter = remember(activeDocs, availableTags) {
        val docTags = activeDocs.flatMap { it.tagList }
        TagMetadata.normalizeTagList(docTags + availableTags)
    }

    val displayedDocs = remember(
        activeDocs,
        scannedDocs,
        trashedDocs,
        showTrash,
        showScansOnly,
        selectedFolderId,
        typeFilter,
        selectedTagFilter,
        sortOption
    ) {
        val base = when {
            showTrash -> trashedDocs
            showScansOnly -> scannedDocs.filter { doc ->
                (typeFilter == null || doc.typeEnum == typeFilter) &&
                    TagMetadata.matchesTag(doc.tags, selectedTagFilter)
            }
            else -> activeDocs.filter { doc ->
                (selectedFolderId == null || doc.folderId == selectedFolderId) &&
                    (typeFilter == null || doc.typeEnum == typeFilter) &&
                    TagMetadata.matchesTag(doc.tags, selectedTagFilter)
            }
        }
        when (sortOption) {
            SortOption.DATE_DESC -> base.sortedByDescending { it.updatedAt }
            SortOption.NAME_ASC -> base.sortedBy { it.name.lowercase() }
            SortOption.SIZE_DESC -> base.sortedByDescending { it.fileSizeBytes }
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
        if (!isOnline) {
            Box(modifier = Modifier.padding(horizontal = 20.dp)) {
                GlassOfflineBanner(message = "Offline mode. All local folders and files remain available.")
            }
            Spacer(Modifier.height(8.dp))
        }

        if (lastError != null) {
            Box(modifier = Modifier.padding(horizontal = 20.dp)) {
                GlassErrorCard(
                    title = "Library action failed",
                    message = lastError ?: "Please try again.",
                    fixLabel = "Dismiss",
                    onFix = { viewModel.clearLastError() }
                )
            }
            Spacer(Modifier.height(8.dp))
        }

        // Header with New folder, Import, Grid/List toggle, and Sort
        StaggeredReveal(index = 0) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = when {
                            showTrash -> "Trash"
                            showOcrHistory -> "OCR History"
                            showScansOnly -> "Scanned Docs"
                            else -> "My Library"
                        },
                        style = MaterialTheme.typography.headlineLarge,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    val headerCount = if (showOcrHistory) recentOcrHistory.size else displayedDocs.size
                    Text(
                        text = "$headerCount ${if (headerCount == 1) "item" else "items"}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                IconButton(
                    onClick = { showNewFolderDialog = true },
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("files_create_folder_button")
                ) {
                    Icon(
                        imageVector = MScanIcons.FolderPlus,
                        contentDescription = "New folder",
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(21.dp)
                    )
                }

                IconButton(
                    onClick = { safImportLauncher.launch(arrayOf("application/pdf", "image/*", "text/plain")) },
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("files_import_button")
                ) {
                    Icon(
                        imageVector = MScanIcons.ImportFile,
                        contentDescription = "Import file",
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(21.dp)
                    )
                }

                IconButton(
                    onClick = { isGridView = !isGridView },
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("files_layout_toggle")
                ) {
                    Icon(
                        imageVector = if (isGridView) MScanIcons.ListView else MScanIcons.Grid,
                        contentDescription = if (isGridView) "Switch to list view" else "Switch to grid view",
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(20.dp)
                    )
                }

                Box {
                    IconButton(
                        onClick = { sortMenuOpen = true },
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("files_sort_button")
                    ) {
                        Icon(
                            imageVector = MScanIcons.Sort,
                            contentDescription = "Sort and options",
                            tint = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    DropdownMenu(
                        expanded = sortMenuOpen,
                        onDismissRequest = { sortMenuOpen = false }
                    ) {
                        SortOption.entries.forEach { opt ->
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = opt.label,
                                        fontWeight = if (opt == sortOption) FontWeight.SemiBold else FontWeight.Normal,
                                        color = if (opt == sortOption) ext.actionAccent else MaterialTheme.colorScheme.onSurface
                                    )
                                },
                                onClick = { sortOption = opt; sortMenuOpen = false }
                            )
                        }
                        DropdownMenuItem(
                            text = { Text(if (selectionMode) "Exit multi-select" else "Select multiple") },
                            onClick = {
                                selectionMode = !selectionMode
                                selectedIds.clear()
                                sortMenuOpen = false
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Import photos") },
                            onClick = {
                                sortMenuOpen = false
                                photoImportLauncher.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            }
                        )
                    }
                }
            }
        }

        // Bulk action bar when multi-selecting
        if (selectionMode) {
            GlassSurface(
                shape = MScanRadii.SmallShape,
                fillColor = ext.selectedTint.copy(alpha = if (ext.isDark) 0.28f else 0.85f),
                shadowElevation = 4.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 4.dp)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "${selectedIds.size} selected",
                        style = MaterialTheme.typography.titleSmall,
                        color = if (ext.isDark) MaterialTheme.colorScheme.onSurface else ext.onSelectedTint,
                        modifier = Modifier.weight(1f)
                    )
                    val selectedPdfDocs = activeDocs.filter { it.id in selectedIds && it.typeEnum == DocumentFileType.PDF }
                    if (selectedPdfDocs.size >= 2) {
                        IconButton(
                            onClick = {
                                viewModel.mergePdfDocuments(selectedPdfDocs, "Merged_${System.currentTimeMillis() % 1000}")
                                selectionMode = false
                                selectedIds.clear()
                            },
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(MScanIcons.Merge, contentDescription = "Merge selected PDFs", modifier = Modifier.size(20.dp))
                        }
                    }
                    if (selectedIds.isNotEmpty()) {
                        IconButton(
                            onClick = { moveDocIds = selectedIds.toList() },
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(MScanIcons.Library, contentDescription = "Move selected", modifier = Modifier.size(20.dp))
                        }
                        IconButton(
                            onClick = {
                                viewModel.moveToTrash(selectedIds.toList())
                                selectionMode = false
                                selectedIds.clear()
                            },
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(
                                MScanIcons.Trash,
                                contentDescription = "Move selected to trash",
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                    IconButton(
                        onClick = { selectionMode = false; selectedIds.clear() },
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(MScanIcons.Close, contentDescription = "Cancel selection", modifier = Modifier.size(20.dp))
                    }
                }
            }
        }

        val activeFilterCount = (if (selectedFolderId != null) 1 else 0) +
            (if (typeFilter != null) 1 else 0) +
            (if (selectedTagFilter != null) 1 else 0)

        // Single calm scope bar: Filter trigger + clean segmented views (no 3-row pill clutter)
        LazyRow(
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (!showTrash && !showOcrHistory) {
                item(key = "open_filters") {
                    LibraryFilterChip(
                        label = if (activeFilterCount > 0) "Filters · $activeFilterCount" else "Filter",
                        selected = activeFilterCount > 0,
                        onClick = { showFilterSheet = true },
                        modifier = Modifier.testTag("files_filter_button")
                    )
                }
            }
            item(key = "scope_all") {
                LibraryFilterChip(
                    label = "All",
                    selected = !showTrash && !showScansOnly && !showOcrHistory && selectedFolderId == null,
                    onClick = {
                        showTrash = false
                        showScansOnly = false
                        showOcrHistory = false
                        selectedFolderId = null
                    }
                )
            }
            item(key = "scope_scans") {
                val label = if (scannedDocs.isNotEmpty()) "Scans (${scannedDocs.size})" else "Scans"
                LibraryFilterChip(
                    label = label,
                    selected = showScansOnly,
                    onClick = {
                        showTrash = false
                        showScansOnly = true
                        showOcrHistory = false
                        selectedFolderId = null
                    }
                )
            }
            item(key = "scope_ocr_history") {
                val label = if (recentOcrHistory.isNotEmpty()) "OCR (${recentOcrHistory.size})" else "OCR"
                LibraryFilterChip(
                    label = label,
                    selected = showOcrHistory,
                    onClick = {
                        showTrash = false
                        showScansOnly = false
                        showOcrHistory = true
                        selectedFolderId = null
                    }
                )
            }
            item(key = "scope_trash") {
                val label = if (trashedDocs.isNotEmpty()) "Trash (${trashedDocs.size})" else "Trash"
                LibraryFilterChip(
                    label = label,
                    selected = showTrash,
                    onClick = {
                        showTrash = true
                        showScansOnly = false
                        showOcrHistory = false
                        selectedFolderId = null
                    }
                )
            }
        }

        // Compact active-filter summary strip shown ONLY when user narrows by folder, type, or tag
        if (!showTrash && !showOcrHistory && activeFilterCount > 0) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                selectedFolderId?.let { fId ->
                    val folderName = orderedFolders.firstOrNull { it.id == fId }?.name ?: "Folder"
                    item(key = "active_folder") {
                        LibraryFilterChip(
                            label = "$folderName ×",
                            selected = true,
                            onClick = { selectedFolderId = null }
                        )
                    }
                }
                typeFilter?.let { ft ->
                    item(key = "active_type") {
                        LibraryFilterChip(
                            label = "${ft.label} ×",
                            selected = true,
                            onClick = { typeFilter = null }
                        )
                    }
                }
                selectedTagFilter?.let { tag ->
                    item(key = "active_tag") {
                        LibraryFilterChip(
                            label = "#$tag ×",
                            selected = true,
                            onClick = { selectedTagFilter = null }
                        )
                    }
                }
                item(key = "clear_all_filters") {
                    TextButton(
                        onClick = {
                            selectedFolderId = null
                            typeFilter = null
                            selectedTagFilter = null
                        },
                        modifier = Modifier.height(48.dp)
                    ) {
                        Text("Clear", color = ext.actionAccent, style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }

        Spacer(Modifier.height(8.dp))

        if (!isLibraryLoaded) {
            LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 118.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(4) { GlassSkeletonCard() }
            }
        } else if (showOcrHistory) {
            if (recentOcrHistory.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .padding(horizontal = 20.dp),
                    contentAlignment = Alignment.Center
                ) {
                    GlassEmptyState(
                        icon = MScanIcons.OcrText,
                        title = "No OCR history yet",
                        subtitle = "Scan a page with Auto OCR enabled or extract text from any document to browse your OCR history here.",
                        actionLabel = "Scan document",
                        onAction = onOpenScanner
                    )
                }
            } else {
                val timeFmt = remember { SimpleDateFormat("MMM d, HH:mm", Locale.getDefault()) }
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 118.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(recentOcrHistory, key = { it.id }) { item ->
                        GlassSurface(
                            shape = MScanRadii.CardShape,
                            shadowElevation = 6.dp,
                            modifier = Modifier
                                .fillMaxWidth()
                                .pressScale { onOpenOcr(item.documentId) }
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = item.documentName,
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        text = timeFmt.format(Date(item.createdAt)),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Text(
                                    text = "${item.engineName} • ${item.languageCode.uppercase(Locale.US)} • ${item.characterCount} chars",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = ext.actionAccent
                                )
                                Text(
                                    text = item.extractedText.replace("\n", " "),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 3,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    TextButton(
                                        onClick = { onOpenDocument(item.documentId) },
                                        modifier = Modifier.height(40.dp)
                                    ) {
                                        Text("Open file")
                                    }
                                    TextButton(
                                        onClick = { onOpenOcr(item.documentId) },
                                        modifier = Modifier.height(40.dp)
                                    ) {
                                        Text("Inspect & PDF", color = ext.actionAccent)
                                    }
                                    TextButton(
                                        onClick = { viewModel.deleteOcrHistoryEntry(item.id) },
                                        modifier = Modifier.height(40.dp)
                                    ) {
                                        Text("Delete", color = MaterialTheme.colorScheme.error)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        } else if (displayedDocs.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(horizontal = 20.dp),
                contentAlignment = Alignment.Center
            ) {
                GlassEmptyState(
                    icon = if (showTrash) MScanIcons.Trash else MScanIcons.Library,
                    title = if (showTrash) "Trash is empty" else if (showScansOnly) "No scanned documents yet" else "No files in this view",
                    subtitle = if (showTrash) {
                        "Files you move to trash appear here so you can restore or delete them permanently."
                    } else {
                        "Scan a new document or import PDFs and images to fill your library."
                    },
                    actionLabel = if (showTrash) null else "Scan document",
                    onAction = if (showTrash) null else onOpenScanner
                )
            }
        } else if (showTrash) {
            LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 118.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(displayedDocs, key = { it.id }) { doc ->
                    GlassSurface(
                        shape = MScanRadii.CardShape,
                        shadowElevation = 6.dp,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = doc.name,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${doc.typeEnum.label} • ${DocumentStorageManager.formatBytes(doc.fileSizeBytes)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            IconButton(
                                onClick = { viewModel.restoreFromTrash(doc.id) },
                                modifier = Modifier.size(48.dp)
                            ) {
                                Icon(
                                    imageVector = MScanIcons.Restore,
                                    contentDescription = "Restore document",
                                    tint = ext.actionAccent,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                            IconButton(
                                onClick = { viewModel.permanentlyDelete(doc.id) },
                                modifier = Modifier.size(48.dp)
                            ) {
                                Icon(
                                    imageVector = MScanIcons.Trash,
                                    contentDescription = "Delete permanently",
                                    tint = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                }
            }
        } else if (isGridView) {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 156.dp),
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 118.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                items(displayedDocs, key = { it.id }) { doc ->
                    val isSel = doc.id in selectedIds
                    Box(modifier = Modifier.animateItem()) {
                        GlassGridDocumentCard(
                        document = doc,
                        isSelected = isSel,
                        selectionMode = selectionMode,
                        onClick = {
                            if (selectionMode) {
                                if (isSel) selectedIds.remove(doc.id) else selectedIds.add(doc.id)
                            } else {
                                onOpenDocument(doc.id)
                            }
                        },
                        onFavoriteClick = { viewModel.toggleFavorite(doc) },
                        onRenameClick = { renameDoc = doc; renameInput = doc.name.substringBeforeLast('.') },
                        onEditTagsClick = { editTagsDoc = doc },
                        onShareClick = {
                            val file = File(doc.filePath)
                            if (file.exists()) {
                                context.startActivity(viewModel.storageManager.createShareIntent(file, doc.mimeType))
                            }
                        },
                        onOcrClick = { onOpenOcr(doc.id) },
                        onAiClick = { onOpenAi(doc.id) },
                        onMoveClick = { moveDocIds = listOf(doc.id) },
                        onDuplicateClick = { viewModel.duplicateDocument(doc.id) },
                        onDeleteClick = { viewModel.moveToTrash(listOf(doc.id)) }
                        )
                    }
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 118.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(displayedDocs, key = { it.id }) { doc ->
                    val isSel = doc.id in selectedIds
                    DocumentItemCard(
                        document = doc,
                        modifier = Modifier.animateItem(
                            fadeInSpec = tween(MScanMotion.SaveItemDurationMs),
                            placementSpec = tween(MScanMotion.SaveItemDurationMs)
                        ),
                        isSelected = isSel,
                        selectionMode = selectionMode,
                        onClick = {
                            if (selectionMode) {
                                if (isSel) selectedIds.remove(doc.id) else selectedIds.add(doc.id)
                            } else {
                                onOpenDocument(doc.id)
                            }
                        },
                        onFavoriteClick = { viewModel.toggleFavorite(doc) },
                        onRenameClick = { renameDoc = doc; renameInput = doc.name.substringBeforeLast('.') },
                        onEditTagsClick = { editTagsDoc = doc },
                        onShareClick = {
                            val file = File(doc.filePath)
                            if (file.exists()) {
                                context.startActivity(viewModel.storageManager.createShareIntent(file, doc.mimeType))
                            }
                        },
                        onOcrClick = { onOpenOcr(doc.id) },
                        onAiClick = { onOpenAi(doc.id) },
                        onMoveClick = { moveDocIds = listOf(doc.id) },
                        onDuplicateClick = { viewModel.duplicateDocument(doc.id) },
                        onDeleteClick = { viewModel.moveToTrash(listOf(doc.id)) }
                    )
                }
            }
        }
    }

    if (showNewFolderDialog) {
        AlertDialog(
            onDismissRequest = { showNewFolderDialog = false },
            shape = MScanRadii.CardShape,
            title = { Text("New folder", style = MaterialTheme.typography.titleLarge) },
            text = {
                OutlinedTextField(
                    value = newFolderName,
                    onValueChange = { newFolderName = it },
                    label = { Text("Folder name") },
                    singleLine = true,
                    shape = MScanRadii.SmallShape,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (newFolderName.isNotBlank()) {
                            viewModel.createFolder(newFolderName.trim())
                            newFolderName = ""
                            showNewFolderDialog = false
                        }
                    },
                    shape = MScanRadii.PillShape,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ext.actionAccent,
                        contentColor = ext.onActionAccent
                    ),
                    modifier = Modifier.height(48.dp)
                ) { Text("Create") }
            },
            dismissButton = {
                TextButton(
                    onClick = { showNewFolderDialog = false },
                    modifier = Modifier.height(48.dp)
                ) { Text("Cancel") }
            }
        )
    }

    renameDoc?.let { doc ->
        AlertDialog(
            onDismissRequest = { renameDoc = null },
            shape = MScanRadii.CardShape,
            title = { Text("Rename file", style = MaterialTheme.typography.titleLarge) },
            text = {
                OutlinedTextField(
                    value = renameInput,
                    onValueChange = { renameInput = it },
                    label = { Text("New name") },
                    singleLine = true,
                    shape = MScanRadii.SmallShape,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.renameDocument(doc.id, renameInput.trim())
                        renameDoc = null
                    },
                    shape = MScanRadii.PillShape,
                    modifier = Modifier.height(48.dp)
                ) { Text("Save") }
            },
            dismissButton = {
                TextButton(
                    onClick = { renameDoc = null },
                    modifier = Modifier.height(48.dp)
                ) { Text("Cancel") }
            }
        )
    }

    moveDocIds?.let { ids ->
        AlertDialog(
            onDismissRequest = { moveDocIds = null },
            shape = MScanRadii.CardShape,
            title = { Text("Move to folder", style = MaterialTheme.typography.titleLarge) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(
                        onClick = {
                            ids.forEach { viewModel.moveDocument(it, null) }
                            moveDocIds = null
                            selectionMode = false
                            selectedIds.clear()
                        },
                        modifier = Modifier.fillMaxWidth().height(48.dp)
                    ) { Text("All files") }
                    orderedFolders.forEach { folder ->
                        TextButton(
                            onClick = {
                                ids.forEach { viewModel.moveDocument(it, folder.id) }
                                moveDocIds = null
                                selectionMode = false
                                selectedIds.clear()
                            },
                            modifier = Modifier.fillMaxWidth().height(48.dp)
                        ) { Text(folder.name) }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = { moveDocIds = null },
                    modifier = Modifier.height(48.dp)
                ) { Text("Close") }
            }
        )
    }

    editTagsDoc?.let { doc ->
        GlassEditTagsDialog(
            documentName = doc.name,
            initialTags = doc.tagList,
            availableTags = availableTags,
            onDismiss = { editTagsDoc = null },
            onSaveTags = { updatedTags ->
                viewModel.updateDocumentTags(doc.id, updatedTags)
                editTagsDoc = null
            }
        )
    }
    if (showFilterSheet) {
        LibraryFilterDialog(
            folders = orderedFolders,
            selectedFolderId = selectedFolderId,
            typeFilter = typeFilter,
            availableTags = libraryTagsForFilter,
            selectedTagFilter = selectedTagFilter,
            onSelectFolder = {
                selectedFolderId = it
                showTrash = false
                showScansOnly = false
                showOcrHistory = false
            },
            onSelectType = { typeFilter = it },
            onSelectTag = { selectedTagFilter = it },
            onClearAll = {
                selectedFolderId = null
                typeFilter = null
                selectedTagFilter = null
            },
            onDismiss = { showFilterSheet = false }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LibraryFilterDialog(
    folders: List<FolderWithStats>,
    selectedFolderId: Long?,
    typeFilter: DocumentFileType?,
    availableTags: List<String>,
    selectedTagFilter: String?,
    onSelectFolder: (Long?) -> Unit,
    onSelectType: (DocumentFileType?) -> Unit,
    onSelectTag: (String?) -> Unit,
    onClearAll: () -> Unit,
    onDismiss: () -> Unit
) {
    val ext = LocalMScanColors.current
    Dialog(onDismissRequest = onDismiss) {
        GlassSurface(
            shape = MScanRadii.CardShape,
            strong = true,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("files_filter_dialog")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Filter library", style = MaterialTheme.typography.titleLarge)
                    TextButton(
                        onClick = onClearAll,
                        modifier = Modifier.height(48.dp)
                    ) {
                        Text("Reset", color = ext.actionAccent)
                    }
                }

                Text("Folders", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    LibraryFilterChip(
                        label = "All folders",
                        selected = selectedFolderId == null,
                        onClick = { onSelectFolder(null) }
                    )
                    folders.forEach { folder ->
                        LibraryFilterChip(
                            label = "${folder.name} (${folder.documentCount})",
                            selected = selectedFolderId == folder.id,
                            onClick = { onSelectFolder(folder.id) }
                        )
                    }
                }

                HorizontalDivider(color = ext.glassBorder)

                Text("File type", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    LibraryFilterChip(
                        label = "All types",
                        selected = typeFilter == null,
                        onClick = { onSelectType(null) }
                    )
                    listOf(
                        DocumentFileType.PDF,
                        DocumentFileType.JPG,
                        DocumentFileType.PNG,
                        DocumentFileType.TXT
                    ).forEach { ft ->
                        LibraryFilterChip(
                            label = ft.label,
                            selected = typeFilter == ft,
                            onClick = { onSelectType(if (typeFilter == ft) null else ft) }
                        )
                    }
                }

                HorizontalDivider(color = ext.glassBorder)

                Text("Tags", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.testTag("files_tag_filter_row")
                ) {
                    LibraryFilterChip(
                        label = "All tags",
                        selected = selectedTagFilter == null,
                        onClick = { onSelectTag(null) }
                    )
                    availableTags.forEach { tag ->
                        val isSel = selectedTagFilter.equals(tag, ignoreCase = true)
                        LibraryFilterChip(
                            label = "#$tag",
                            selected = isSel,
                            onClick = { onSelectTag(if (isSel) null else tag) }
                        )
                    }
                }

                Button(
                    onClick = onDismiss,
                    shape = MScanRadii.PillShape,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ext.actionAccent,
                        contentColor = ext.onActionAccent
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                ) {
                    Text("Done", style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
}

@Composable
private fun LibraryFilterChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val ext = LocalMScanColors.current
    Box(
        modifier = modifier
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
                .padding(horizontal = 14.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = if (selected) ext.onSelectedTint else MaterialTheme.colorScheme.onSurface,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun GlassGridDocumentCard(
    document: DocumentEntity,
    isSelected: Boolean,
    selectionMode: Boolean,
    onClick: () -> Unit,
    onFavoriteClick: () -> Unit,
    onRenameClick: () -> Unit,
    onEditTagsClick: () -> Unit,
    onShareClick: () -> Unit,
    onOcrClick: () -> Unit,
    onAiClick: () -> Unit,
    onMoveClick: () -> Unit,
    onDuplicateClick: () -> Unit,
    onDeleteClick: () -> Unit
) {
    val ext = LocalMScanColors.current
    var menuExpanded by remember { mutableStateOf(false) }
    val dateStr = remember(document.updatedAt) {
        SimpleDateFormat("MMM d", Locale.getDefault()).format(Date(document.updatedAt))
    }

    GlassSurface(
        shape = MScanRadii.CardShape,
        fillColor = if (isSelected) ext.selectedTint.copy(alpha = if (ext.isDark) 0.25f else 0.72f) else null,
        borderColor = if (isSelected) ext.actionAccent else null,
        borderWidth = if (isSelected) 1.5.dp else 1.dp,
        shadowElevation = 6.dp,
        modifier = Modifier.pressScale(onClick = onClick)
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(116.dp)
                    .clip(MScanRadii.SmallShape)
                    .background(MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center
            ) {
                val thumb = document.thumbnailPath?.let { File(it) }?.takeIf { it.exists() }
                if (thumb != null) {
                    AsyncImage(
                        model = thumb,
                        contentDescription = document.name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Icon(
                        imageVector = when (document.typeEnum) {
                            DocumentFileType.PDF -> MScanIcons.Pdf
                            DocumentFileType.JPG, DocumentFileType.PNG -> MScanIcons.Image
                            else -> MScanIcons.Document
                        },
                        contentDescription = document.typeEnum.label,
                        tint = ext.actionAccent,
                        modifier = Modifier.size(30.dp)
                    )
                }

                Surface(
                    shape = MScanRadii.SmallShape,
                    color = ext.selectedTint,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(8.dp)
                ) {
                    Text(
                        text = document.typeEnum.label,
                        style = MaterialTheme.typography.labelSmall,
                        color = ext.onSelectedTint,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                    )
                }

                if (selectionMode) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(8.dp)
                            .size(22.dp)
                            .clip(CircleShape)
                            .background(if (isSelected) ext.actionAccent else Color.Black.copy(alpha = 0.45f)),
                        contentAlignment = Alignment.Center
                    ) {
                        if (isSelected) {
                            Icon(MScanIcons.Check, null, tint = ext.onActionAccent, modifier = Modifier.size(13.dp))
                        }
                    }
                }
            }

            Spacer(Modifier.height(10.dp))

            Text(
                text = document.name,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            Text(
                text = "${DocumentStorageManager.formatBytes(document.fileSizeBytes)} • $dateStr",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            val docTags = document.tagList
            if (docTags.isNotEmpty()) {
                Spacer(Modifier.height(4.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    docTags.take(2).forEach { tag ->
                        Surface(
                            shape = MScanRadii.PillShape,
                            color = ext.glassEdge
                        ) {
                            Text(
                                text = "#$tag",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                            )
                        }
                    }
                    if (docTags.size > 2) {
                        Text(
                            text = "+${docTags.size - 2}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onFavoriteClick,
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(
                        imageVector = if (document.isFavorite) MScanIcons.StarFilled else MScanIcons.StarOutline,
                        contentDescription = if (document.isFavorite) "Remove star" else "Star file",
                        tint = if (document.isFavorite) ext.actionAccent else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Box {
                    IconButton(
                        onClick = { menuExpanded = true },
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(
                            imageVector = MScanIcons.MoreVertical,
                            contentDescription = "File menu",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    if (menuExpanded) {
                        GlassFileMenuPopover(
                            onDismiss = { menuExpanded = false },
                            onExtractOcr = { menuExpanded = false; onOcrClick() },
                            onAiSummary = { menuExpanded = false; onAiClick() },
                            onRename = { menuExpanded = false; onRenameClick() },
                            onEditTags = { menuExpanded = false; onEditTagsClick() },
                            onMoveToFolder = { menuExpanded = false; onMoveClick() },
                            onDuplicate = { menuExpanded = false; onDuplicateClick() },
                            onShare = { menuExpanded = false; onShareClick() },
                            onMoveToTrash = { menuExpanded = false; onDeleteClick() }
                        )
                    }
                }
            }
        }
    }
}
