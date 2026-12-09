package com.example.ui.files

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.database.DocumentEntity
import com.example.core.database.DocumentFileType
import com.example.ui.MScanAppViewModel
import com.example.ui.components.GlassEditTagsDialog
import com.example.ui.components.GlassErrorCard
import com.example.ui.components.GlassOfflineBanner
import com.example.ui.components.GlassSkeletonCard
import com.example.ui.components.MScanIcons
import com.example.ui.components.pressScale
import com.example.ui.theme.LibraryType
import com.example.ui.theme.LocalLibraryColors
import com.example.ui.theme.LocalReducedMotion
import com.example.ui.theme.MScanRadii
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

enum class LibraryFilterTab(val label: String) {
    ALL("All"),
    PDF("PDF"),
    IMAGES("Images"),
    STARRED("Starred")
}

private val SortIconEase = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)

@Composable
fun FilesScreen(
    viewModel: MScanAppViewModel,
    initialFolderId: Long? = null,
    folderSelectionNonce: Int = 0,
    isTabActive: Boolean = true,
    onSelectionModeChange: (Boolean) -> Unit = {},
    onOpenScanner: () -> Unit,
    onOpenDocument: (Long) -> Unit,
    onOpenOcr: (Long) -> Unit,
    onOpenAi: (Long) -> Unit
) {
    val activeDocs by viewModel.activeDocuments.collectAsStateWithLifecycle()
    val trashedDocs by viewModel.deletedDocuments.collectAsStateWithLifecycle()
    val folders by viewModel.foldersWithStats.collectAsStateWithLifecycle()
    val availableTags by viewModel.availableTags.collectAsStateWithLifecycle()
    val preferences by viewModel.preferences.collectAsStateWithLifecycle()
    val isOnline by viewModel.isOnline.collectAsStateWithLifecycle()
    val isLibraryLoaded by viewModel.isLibraryLoaded.collectAsStateWithLifecycle()
    val lastError by viewModel.lastError.collectAsStateWithLifecycle()

    val lib = LocalLibraryColors.current
    val reducedMotion = LocalReducedMotion.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    // Persisted sort & list/grid preferences from DataStore
    val sortOption = remember(preferences.librarySortOption) {
        LibrarySortOption.fromStored(preferences.librarySortOption)
    }
    val isGridView = preferences.libraryGridView

    var activeFilter by remember { mutableStateOf(LibraryFilterTab.ALL) }
    var selectedFolderId by remember { mutableStateOf(initialFolderId) }
    var showTrash by remember { mutableStateOf(false) }

    LaunchedEffect(initialFolderId, folderSelectionNonce) {
        if (folderSelectionNonce > 0) {
            selectedFolderId = initialFolderId
            showTrash = false
            activeFilter = LibraryFilterTab.ALL
        }
    }

    var sortMenuOpen by remember { mutableStateOf(false) }
    var selectionMode by remember { mutableStateOf(false) }
    val selectedIds = remember { mutableStateListOf<Long>() }
    val deletingIds = remember { mutableStateListOf<Long>() }

    // One-time staggered rise-in on first load only
    var hasFinishedInitialLoad by remember { mutableStateOf(false) }

    var showFolderBrowser by remember { mutableStateOf(false) }
    var showNewFolderDialog by remember { mutableStateOf(false) }
    var newFolderName by remember { mutableStateOf("") }
    var renameDoc by remember { mutableStateOf<DocumentEntity?>(null) }
    var renameInput by remember { mutableStateOf("") }
    var moveDocIds by remember { mutableStateOf<List<Long>?>(null) }
    var editTagsDoc by remember { mutableStateOf<DocumentEntity?>(null) }

    // Notify host so floating bottom nav slides down in select mode
    LaunchedEffect(selectionMode) {
        onSelectionModeChange(selectionMode)
    }
    DisposableEffect(Unit) {
        onDispose { onSelectionModeChange(false) }
    }

    // Back closes sort menu first, then exits select mode
    BackHandler(enabled = isTabActive && (sortMenuOpen || selectionMode || showTrash || selectedFolderId != null)) {
        when {
            sortMenuOpen -> sortMenuOpen = false
            selectionMode -> {
                selectionMode = false
                selectedIds.clear()
            }
            showTrash -> showTrash = false
            selectedFolderId != null -> selectedFolderId = null
        }
    }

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

    val filteredDocs = remember(activeDocs, selectedFolderId, activeFilter, sortOption) {
        val scoped = activeDocs.filter { doc ->
            val folderMatch = selectedFolderId == null || doc.folderId == selectedFolderId
            val chipMatch = when (activeFilter) {
                LibraryFilterTab.ALL -> true
                LibraryFilterTab.PDF -> doc.typeEnum == DocumentFileType.PDF
                LibraryFilterTab.IMAGES -> doc.typeEnum == DocumentFileType.JPG || doc.typeEnum == DocumentFileType.PNG
                LibraryFilterTab.STARRED -> doc.isFavorite
            }
            folderMatch && chipMatch
        }
        LibrarySortOption.sortDocuments(scoped, sortOption)
    }

    LaunchedEffect(isLibraryLoaded, filteredDocs.isNotEmpty()) {
        if (isLibraryLoaded && filteredDocs.isNotEmpty() && !hasFinishedInitialLoad) {
            delay(480L)
            hasFinishedInitialLoad = true
        }
    }

    val selectedPdfDocs = remember(activeDocs, selectedIds.toList()) {
        activeDocs.filter { it.id in selectedIds && it.typeEnum == DocumentFileType.PDF }
    }

    fun triggerAnimatedDelete(ids: List<Long>) {
        if (ids.isEmpty()) return
        scope.launch {
            deletingIds.addAll(ids)
            if (!reducedMotion) delay(220L)
            viewModel.moveToTrash(ids)
            selectedIds.removeAll(ids.toSet())
            deletingIds.removeAll(ids.toSet())
            if (selectedIds.isEmpty()) selectionMode = false
        }
    }

    val activeFolderName = remember(folders, selectedFolderId) {
        folders.firstOrNull { it.id == selectedFolderId }?.name
    }
    val headerTitle = when {
        showTrash -> "Trash"
        activeFolderName != null -> activeFolderName
        else -> "My Library"
    }
    val itemCount = if (showTrash) trashedDocs.size else filteredDocs.size
    val subtitleText = if (showTrash) {
        "$itemCount ${if (itemCount == 1) "item" else "items"} in trash"
    } else {
        "$itemCount ${if (itemCount == 1) "item" else "items"} · ${sortOption.label}"
    }

    val sortIconRotation by animateFloatAsState(
        targetValue = if (sortMenuOpen) 180f else 0f,
        animationSpec = tween(if (reducedMotion) 0 else 240, easing = SortIconEase),
        label = "sort_icon_rotation"
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(lib.bg1, lib.bg2)))
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
        ) {
            // Top Header: Title + Subtitle + 4 circular icon buttons
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 20.dp, end = 16.dp, top = 14.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = headerTitle,
                        style = LibraryType.title,
                        color = lib.ink,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.testTag("library_title")
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = subtitleText,
                        style = LibraryType.subtitle,
                        color = lib.sub,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.testTag("library_subtitle")
                    )
                }

                // 4 header icon buttons (New Folder, Import, Grid/List, Sort)
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    HeaderCircleIconButton(
                        icon = MScanIcons.FolderPlus,
                        contentDescription = "New folder",
                        onClick = { showNewFolderDialog = true },
                        modifier = Modifier.testTag("files_new_folder_button")
                    )
                    HeaderCircleIconButton(
                        icon = MScanIcons.ImportFile,
                        contentDescription = "Import documents",
                        onClick = { safImportLauncher.launch(arrayOf("application/pdf", "image/*", "text/plain")) },
                        modifier = Modifier.testTag("files_import_button")
                    )
                    HeaderCircleIconButton(
                        icon = if (isGridView) MScanIcons.ListView else MScanIcons.Grid,
                        contentDescription = if (isGridView) "Switch to list view" else "Switch to grid view",
                        onClick = { viewModel.setLibraryGridView(!isGridView) },
                        modifier = Modifier.testTag("files_view_toggle")
                    )
                    Box {
                        HeaderCircleIconButton(
                            icon = MScanIcons.Sort,
                            contentDescription = "Sort and library actions",
                            active = sortMenuOpen,
                            iconRotationDeg = sortIconRotation,
                            onClick = { sortMenuOpen = !sortMenuOpen },
                            modifier = Modifier.testTag("files_sort_button")
                        )
                        if (sortMenuOpen) {
                            LibrarySortPopover(
                                currentSort = sortOption,
                                onSelectSort = { opt ->
                                    viewModel.setLibrarySortOption(opt.name)
                                    sortMenuOpen = false
                                },
                                onSelectItems = {
                                    sortMenuOpen = false
                                    showTrash = false
                                    selectionMode = true
                                    selectedIds.clear()
                                },
                                onImportPhotos = {
                                    sortMenuOpen = false
                                    photoImportLauncher.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                    )
                                },
                                onDismiss = { sortMenuOpen = false }
                            )
                        }
                    }
                }
            }

            if (!isOnline) {
                GlassOfflineBanner(
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp)
                )
            }

            lastError?.let { err ->
                GlassErrorCard(
                    title = "Library notice",
                    message = err,
                    fixLabel = "Dismiss",
                    onFix = { viewModel.clearLastError() },
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp)
                )
            }

            // Filter chips row: All, PDF, Images, Starred (+ compact Folders/Trash pill preserving existing navigation)
            LazyRow(
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.testTag("library_filter_chips")
            ) {
                items(LibraryFilterTab.entries, key = { it.name }) { tab ->
                    val isSelected = !showTrash && activeFilter == tab
                    LibraryPillChip(
                        label = tab.label,
                        selected = isSelected,
                        onClick = {
                            showTrash = false
                            activeFilter = tab
                        },
                        modifier = Modifier.testTag("library_chip_${tab.name.lowercase()}")
                    )
                }

                if (folders.isNotEmpty() || trashedDocs.isNotEmpty() || selectedFolderId != null || showTrash) {
                    item(key = "folders_chip") {
                        val chipLabel = when {
                            showTrash -> "Trash (${trashedDocs.size})"
                            activeFolderName != null -> activeFolderName
                            else -> "Folders"
                        }
                        LibraryPillChip(
                            label = chipLabel,
                            selected = selectedFolderId != null || showTrash,
                            leadingIcon = if (showTrash) MScanIcons.Trash else MScanIcons.Library,
                            onClick = { showFolderBrowser = true },
                            modifier = Modifier.testTag("library_chip_folders")
                        )
                    }
                }
            }

            // Main content area
            when {
                !isLibraryLoaded -> {
                    Column(
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        repeat(4) { GlassSkeletonCard() }
                    }
                }

                showTrash -> {
                    if (trashedDocs.isEmpty()) {
                        LibraryEmptyState(
                            title = "Trash is empty",
                            message = "Deleted documents stay here until you restore or remove them.",
                            primaryLabel = "Back to library",
                            onPrimaryClick = { showTrash = false }
                        )
                    } else {
                        LazyColumn(
                            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 6.dp, bottom = 128.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.fillMaxSize()
                        ) {
                            item(key = "trash_header") {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.End
                                ) {
                                    TextButton(onClick = {
                                        trashedDocs.forEach { viewModel.permanentlyDelete(it.id) }
                                    }) {
                                        Text("Empty trash", color = Color(0xFFEF4444))
                                    }
                                }
                            }
                            items(trashedDocs, key = { it.id }) { doc ->
                                TrashDocumentRow(
                                    document = doc,
                                    onRestore = { viewModel.restoreFromTrash(doc.id) },
                                    onDeleteForever = { viewModel.permanentlyDelete(doc.id) },
                                    modifier = Modifier.animateItem()
                                )
                            }
                        }
                    }
                }

                filteredDocs.isEmpty() -> {
                    val emptyCopy = when (activeFilter) {
                        LibraryFilterTab.ALL -> "No documents yet" to "Scan a page or import PDFs and photos to build your library."
                        LibraryFilterTab.PDF -> "No PDFs found" to "Scanned multi-page documents and imported PDFs will appear here."
                        LibraryFilterTab.IMAGES -> "No images found" to "Import photos or scan an image to see them in this filter."
                        LibraryFilterTab.STARRED -> "No starred items" to "Tap the star on any document to keep it pinned here."
                    }
                    LibraryEmptyState(
                        title = emptyCopy.first,
                        message = emptyCopy.second,
                        primaryLabel = if (activeFilter == LibraryFilterTab.ALL) "Scan document" else "Show all files",
                        onPrimaryClick = {
                            if (activeFilter == LibraryFilterTab.ALL) onOpenScanner()
                            else {
                                activeFilter = LibraryFilterTab.ALL
                                selectedFolderId = null
                            }
                        }
                    )
                }

                isGridView -> {
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(2),
                        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 6.dp, bottom = 128.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("library_grid")
                    ) {
                        itemsIndexed(filteredDocs, key = { _, doc -> doc.id }) { index, doc ->
                            val isSelected = doc.id in selectedIds
                            LibraryCardMotionWrapper(
                                index = index,
                                animateFirstLoad = !hasFinishedInitialLoad,
                                isDeleting = doc.id in deletingIds,
                                modifier = Modifier.animateItem()
                            ) {
                                LibraryGridFileCard(
                                    document = doc,
                                    isSelected = isSelected,
                                    selectionMode = selectionMode,
                                    onClick = {
                                        if (selectionMode) {
                                            if (isSelected) selectedIds.remove(doc.id) else selectedIds.add(doc.id)
                                        } else {
                                            onOpenDocument(doc.id)
                                        }
                                    },
                                    onLongClick = {
                                        if (!selectionMode) {
                                            selectionMode = true
                                            selectedIds.clear()
                                            selectedIds.add(doc.id)
                                        }
                                    },
                                    onFavoriteClick = { viewModel.toggleFavorite(doc) },
                                    onRenameClick = { renameDoc = doc; renameInput = doc.name },
                                    onEditTagsClick = { editTagsDoc = doc },
                                    onShareClick = {
                                        val file = java.io.File(doc.filePath)
                                        if (file.exists()) {
                                            context.startActivity(viewModel.storageManager.createShareIntent(file, doc.mimeType))
                                        }
                                    },
                                    onOcrClick = { onOpenOcr(doc.id) },
                                    onAiClick = { onOpenAi(doc.id) },
                                    onMoveClick = { moveDocIds = listOf(doc.id) },
                                    onDuplicateClick = { viewModel.duplicateDocument(doc.id) },
                                    onDeleteClick = { triggerAnimatedDelete(listOf(doc.id)) }
                                )
                            }
                        }
                    }
                }

                else -> {
                    LazyColumn(
                        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 6.dp, bottom = 128.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("library_list")
                    ) {
                        itemsIndexed(filteredDocs, key = { _, doc -> doc.id }) { index, doc ->
                            val isSelected = doc.id in selectedIds
                            LibraryCardMotionWrapper(
                                index = index,
                                animateFirstLoad = !hasFinishedInitialLoad,
                                isDeleting = doc.id in deletingIds,
                                modifier = Modifier.animateItem()
                            ) {
                                LibraryListFileCard(
                                    document = doc,
                                    isSelected = isSelected,
                                    selectionMode = selectionMode,
                                    onClick = {
                                        if (selectionMode) {
                                            if (isSelected) selectedIds.remove(doc.id) else selectedIds.add(doc.id)
                                        } else {
                                            onOpenDocument(doc.id)
                                        }
                                    },
                                    onLongClick = {
                                        if (!selectionMode) {
                                            selectionMode = true
                                            selectedIds.clear()
                                            selectedIds.add(doc.id)
                                        }
                                    },
                                    onFavoriteClick = { viewModel.toggleFavorite(doc) },
                                    onRenameClick = { renameDoc = doc; renameInput = doc.name },
                                    onEditTagsClick = { editTagsDoc = doc },
                                    onShareClick = {
                                        val file = java.io.File(doc.filePath)
                                        if (file.exists()) {
                                            context.startActivity(viewModel.storageManager.createShareIntent(file, doc.mimeType))
                                        }
                                    },
                                    onOcrClick = { onOpenOcr(doc.id) },
                                    onAiClick = { onOpenAi(doc.id) },
                                    onMoveClick = { moveDocIds = listOf(doc.id) },
                                    onDuplicateClick = { viewModel.duplicateDocument(doc.id) },
                                    onDeleteClick = { triggerAnimatedDelete(listOf(doc.id)) }
                                )
                            }
                        }
                    }
                }
            }
        }

        // Dark floating selection bar sliding up while bottom nav slides down
        LibrarySelectionBar(
            visible = selectionMode,
            selectedCount = selectedIds.size,
            canMergePdf = selectedPdfDocs.size >= 2,
            onCancel = {
                selectionMode = false
                selectedIds.clear()
            },
            onDelete = {
                triggerAnimatedDelete(selectedIds.toList())
            },
            onMove = {
                if (selectedIds.isNotEmpty()) moveDocIds = selectedIds.toList()
            },
            onMergePdf = {
                if (selectedPdfDocs.size >= 2) {
                    viewModel.mergePdfDocuments(selectedPdfDocs, "Merged_${System.currentTimeMillis() % 10000}")
                    selectionMode = false
                    selectedIds.clear()
                }
            },
            modifier = Modifier.align(Alignment.BottomCenter)
        )
    }

    // Dialogs
    if (showFolderBrowser) {
        FolderBrowseDialog(
            folders = folders,
            selectedFolderId = selectedFolderId,
            trashCount = trashedDocs.size,
            showingTrash = showTrash,
            onSelectAll = { selectedFolderId = null; showTrash = false },
            onSelectFolder = { id -> selectedFolderId = id; showTrash = false },
            onSelectTrash = { showTrash = true },
            onCreateNewFolder = { showNewFolderDialog = true },
            onDismiss = { showFolderBrowser = false }
        )
    }

    if (showNewFolderDialog) {
        NewFolderDialog(
            folderName = newFolderName,
            onFolderNameChange = { newFolderName = it },
            onDismiss = { showNewFolderDialog = false },
            onCreate = {
                viewModel.createFolder(newFolderName)
                newFolderName = ""
                showNewFolderDialog = false
            }
        )
    }

    renameDoc?.let { target ->
        RenameDocumentDialog(
            value = renameInput,
            onValueChange = { renameInput = it },
            onDismiss = { renameDoc = null },
            onSave = {
                viewModel.renameDocument(target.id, renameInput)
                renameDoc = null
            }
        )
    }

    moveDocIds?.let { ids ->
        MoveToFolderDialog(
            folders = folders,
            onSelectFolder = { folderId ->
                ids.forEach { id -> viewModel.moveDocument(id, folderId) }
                moveDocIds = null
                selectionMode = false
                selectedIds.clear()
            },
            onDismiss = { moveDocIds = null }
        )
    }

    editTagsDoc?.let { target ->
        GlassEditTagsDialog(
            documentName = target.name,
            initialTags = target.tagList,
            availableTags = availableTags,
            onDismiss = { editTagsDoc = null },
            onSaveTags = { tags ->
                viewModel.updateDocumentTags(target.id, tags)
                editTagsDoc = null
            }
        )
    }
}

@Composable
private fun HeaderCircleIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    active: Boolean = false,
    iconRotationDeg: Float = 0f
) {
    val lib = LocalLibraryColors.current
    Box(
        modifier = modifier
            .size(44.dp)
            .clip(CircleShape)
            .background(if (active) lib.accT else lib.card)
            .border(1.dp, if (active) lib.acc else lib.line, CircleShape)
            .pressScale(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = if (active) lib.acc else lib.ink,
            modifier = Modifier
                .size(20.dp)
                .graphicsLayer { rotationZ = iconRotationDeg }
        )
    }
}

@Composable
private fun LibraryPillChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    leadingIcon: ImageVector? = null
) {
    val lib = LocalLibraryColors.current
    val reducedMotion = LocalReducedMotion.current
    val bg by animateColorAsState(
        targetValue = if (selected) lib.acc else lib.card,
        animationSpec = tween(if (reducedMotion) 0 else 180),
        label = "chip_bg"
    )
    val fg by animateColorAsState(
        targetValue = if (selected) Color.White else lib.ink,
        animationSpec = tween(if (reducedMotion) 0 else 180),
        label = "chip_fg"
    )
    val borderColor by animateColorAsState(
        targetValue = if (selected) lib.acc else lib.line,
        animationSpec = tween(if (reducedMotion) 0 else 180),
        label = "chip_border"
    )

    Box(
        modifier = modifier
            .height(48.dp)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Row(
            modifier = Modifier
                .height(38.dp)
                .clip(MScanRadii.PillShape)
                .background(bg)
                .border(1.dp, borderColor, MScanRadii.PillShape)
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (leadingIcon != null) {
                Icon(
                    imageVector = leadingIcon,
                    contentDescription = null,
                    tint = fg,
                    modifier = Modifier.size(15.dp)
                )
            }
            Text(
                text = label,
                style = LibraryType.chip,
                color = fg,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun LibraryEmptyState(
    title: String,
    message: String,
    primaryLabel: String,
    onPrimaryClick: () -> Unit
) {
    val lib = LocalLibraryColors.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 32.dp, vertical = 56.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            modifier = Modifier
                .size(64.dp)
                .clip(CircleShape)
                .background(lib.accT),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = MScanIcons.Library,
                contentDescription = null,
                tint = lib.acc,
                modifier = Modifier.size(28.dp)
            )
        }
        Spacer(Modifier.height(4.dp))
        Text(
            text = title,
            style = LibraryType.name,
            color = lib.ink,
            textAlign = TextAlign.Center
        )
        Text(
            text = message,
            style = LibraryType.subtitle,
            color = lib.sub,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(8.dp))
        Button(
            onClick = onPrimaryClick,
            shape = MScanRadii.PillShape,
            colors = ButtonDefaults.buttonColors(containerColor = lib.acc),
            modifier = Modifier.height(48.dp)
        ) {
            Text(primaryLabel, style = LibraryType.chip, color = Color.White)
        }
    }
}
