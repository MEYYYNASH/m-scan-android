package com.example.ui.files

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckBox
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.MergeType
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.RestoreFromTrash
import androidx.compose.material.icons.filled.Sort
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material.icons.automirrored.filled.ViewList
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.example.core.database.DocumentEntity
import com.example.core.database.DocumentFileType
import com.example.core.storage.DocumentStorageManager
import com.example.ui.MScanAppViewModel
import com.example.ui.components.DocumentItemCard
import java.io.File

private enum class SortOption(val label: String) {
    DATE_DESC("Newest First"),
    NAME_ASC("Name (A–Z)"),
    SIZE_DESC("Largest First")
}

@Composable
fun FilesScreen(
    viewModel: MScanAppViewModel,
    initialFolderId: Long? = null,
    onOpenDocument: (Long) -> Unit,
    onOpenOcr: (Long) -> Unit,
    onOpenAi: (Long) -> Unit
) {
    val activeDocs by viewModel.activeDocuments.collectAsStateWithLifecycle()
    val trashedDocs by viewModel.deletedDocuments.collectAsStateWithLifecycle()
    val folders by viewModel.foldersWithStats.collectAsStateWithLifecycle()
    val context = LocalContext.current

    var selectedFolderId by remember(initialFolderId) { mutableStateOf(initialFolderId) }
    var showTrash by remember { mutableStateOf(false) }
    var typeFilter by remember { mutableStateOf<DocumentFileType?>(null) }
    var sortOption by remember { mutableStateOf(SortOption.DATE_DESC) }
    var isGridView by remember { mutableStateOf(false) }
    var sortMenuOpen by remember { mutableStateOf(false) }
    var selectionMode by remember { mutableStateOf(false) }
    val selectedIds = remember { mutableStateListOf<Long>() }

    var showNewFolderDialog by remember { mutableStateOf(false) }
    var newFolderName by remember { mutableStateOf("") }
    var renameDoc by remember { mutableStateOf<DocumentEntity?>(null) }
    var renameInput by remember { mutableStateOf("") }
    var moveDocIds by remember { mutableStateOf<List<Long>?>(null) }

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

    val displayedDocs = remember(activeDocs, trashedDocs, showTrash, selectedFolderId, typeFilter, sortOption) {
        val base = if (showTrash) {
            trashedDocs
        } else {
            activeDocs.filter { doc ->
                (selectedFolderId == null || doc.folderId == selectedFolderId) &&
                    (typeFilter == null || doc.typeEnum == typeFilter)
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
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
    ) {
        // Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (showTrash) "Recently Deleted" else "My Library",
                    style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.ExtraBold)
                )
                Text(
                    text = "${displayedDocs.size} item(s)",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            IconButton(
                onClick = { showNewFolderDialog = true },
                modifier = Modifier.testTag("files_create_folder_button")
            ) {
                Icon(Icons.Filled.CreateNewFolder, "Create Folder")
            }
            IconButton(
                onClick = { safImportLauncher.launch(arrayOf("application/pdf", "image/*", "text/plain")) },
                modifier = Modifier.testTag("files_import_button")
            ) {
                Icon(Icons.Filled.UploadFile, "Import Documents")
            }
            IconButton(onClick = { isGridView = !isGridView }) {
                Icon(
                    if (isGridView) Icons.AutoMirrored.Filled.ViewList else Icons.Filled.GridView,
                    "Toggle Layout"
                )
            }
            Box {
                IconButton(onClick = { sortMenuOpen = true }) {
                    Icon(Icons.Filled.Sort, "Sort")
                }
                DropdownMenu(expanded = sortMenuOpen, onDismissRequest = { sortMenuOpen = false }) {
                    SortOption.entries.forEach { opt ->
                        DropdownMenuItem(
                            text = {
                                Text(
                                    opt.label,
                                    fontWeight = if (opt == sortOption) FontWeight.Bold else FontWeight.Normal
                                )
                            },
                            onClick = { sortOption = opt; sortMenuOpen = false }
                        )
                    }
                    DropdownMenuItem(
                        text = { Text(if (selectionMode) "Exit Multi-Select" else "Multi-Select") },
                        onClick = {
                            selectionMode = !selectionMode
                            selectedIds.clear()
                            sortMenuOpen = false
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Import Photos (Photo Picker)") },
                        onClick = {
                            sortMenuOpen = false
                            photoImportLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                        }
                    )
                }
            }
        }

        // Bulk action bar when multi-selecting
        if (selectionMode) {
            Surface(
                color = MaterialTheme.colorScheme.primaryContainer,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp)
                    .clip(RoundedCornerShape(16.dp))
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "${selectedIds.size} selected",
                        style = MaterialTheme.typography.titleSmall,
                        modifier = Modifier.weight(1f)
                    )
                    val selectedPdfDocs = activeDocs.filter { it.id in selectedIds && it.typeEnum == DocumentFileType.PDF }
                    if (selectedPdfDocs.size >= 2) {
                        IconButton(onClick = {
                            viewModel.mergePdfDocuments(selectedPdfDocs, "Merged_${System.currentTimeMillis() % 1000}")
                            selectionMode = false
                            selectedIds.clear()
                        }) {
                            Icon(Icons.Filled.MergeType, "Merge Selected PDFs")
                        }
                    }
                    if (selectedIds.isNotEmpty()) {
                        IconButton(onClick = { moveDocIds = selectedIds.toList() }) {
                            Icon(Icons.Filled.Folder, "Move Selected")
                        }
                        IconButton(onClick = {
                            viewModel.moveToTrash(selectedIds.toList())
                            selectionMode = false
                            selectedIds.clear()
                        }) {
                            Icon(Icons.Filled.Delete, "Delete Selected", tint = MaterialTheme.colorScheme.error)
                        }
                    }
                    IconButton(onClick = { selectionMode = false; selectedIds.clear() }) {
                        Icon(Icons.Filled.Close, "Cancel Selection")
                    }
                }
            }
        }

        // Folder + Trash Chips
        LazyRow(
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            item {
                FilterChip(
                    selected = !showTrash && selectedFolderId == null,
                    onClick = { showTrash = false; selectedFolderId = null },
                    label = { Text("All Files") }
                )
            }
            items(folders, key = { it.id }) { folder ->
                FilterChip(
                    selected = !showTrash && selectedFolderId == folder.id,
                    onClick = { showTrash = false; selectedFolderId = folder.id },
                    label = { Text("${folder.name} (${folder.documentCount})") }
                )
            }
            item {
                FilterChip(
                    selected = showTrash,
                    onClick = { showTrash = true; selectedFolderId = null },
                    label = { Text("Trash (${trashedDocs.size})") }
                )
            }
        }

        // File Category Filter Chips
        if (!showTrash) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                item {
                    FilterChip(
                        selected = typeFilter == null,
                        onClick = { typeFilter = null },
                        label = { Text("All Types") }
                    )
                }
                listOf(
                    DocumentFileType.PDF,
                    DocumentFileType.JPG,
                    DocumentFileType.PNG,
                    DocumentFileType.TXT
                ).forEach { ft ->
                    item {
                        FilterChip(
                            selected = typeFilter == ft,
                            onClick = { typeFilter = if (typeFilter == ft) null else ft },
                            label = { Text(ft.label) }
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(6.dp))

        if (displayedDocs.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(32.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        imageVector = if (showTrash) Icons.Filled.Delete else Icons.Filled.Folder,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                        modifier = Modifier.size(54.dp)
                    )
                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = if (showTrash) "Trash is empty" else "No files here yet",
                        style = MaterialTheme.typography.titleMedium
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = if (showTrash) {
                            "Deleted files appear here so you can restore them anytime."
                        } else {
                            "Use the Scan button or tap Import above to add PDFs and images."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else if (showTrash) {
            LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 112.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(displayedDocs, key = { it.id }) { doc ->
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(doc.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    "${doc.typeEnum.label} • ${DocumentStorageManager.formatBytes(doc.fileSizeBytes)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            IconButton(onClick = { viewModel.restoreFromTrash(doc.id) }) {
                                Icon(Icons.Filled.RestoreFromTrash, "Restore", tint = MaterialTheme.colorScheme.primary)
                            }
                            IconButton(onClick = { viewModel.permanentlyDelete(doc.id) }) {
                                Icon(Icons.Filled.DeleteForever, "Delete Forever", tint = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                }
            }
        } else if (isGridView) {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 152.dp),
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 112.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                items(displayedDocs, key = { it.id }) { doc ->
                    val isSel = doc.id in selectedIds
                    Card(
                        shape = RoundedCornerShape(20.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(
                            if (isSel) 2.dp else 1.dp,
                            if (isSel) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)
                        ),
                        modifier = Modifier.clickable {
                            if (selectionMode) {
                                if (isSel) selectedIds.remove(doc.id) else selectedIds.add(doc.id)
                            } else {
                                onOpenDocument(doc.id)
                            }
                        }
                    ) {
                        Column(modifier = Modifier.padding(10.dp)) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(128.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(MaterialTheme.colorScheme.surfaceVariant),
                                contentAlignment = Alignment.Center
                            ) {
                                val thumb = doc.thumbnailPath?.let { File(it) }?.takeIf { it.exists() }
                                if (thumb != null) {
                                    AsyncImage(
                                        model = thumb,
                                        contentDescription = doc.name,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                } else {
                                    Icon(
                                        imageVector = when (doc.typeEnum) {
                                            DocumentFileType.PDF -> Icons.Filled.PictureAsPdf
                                            DocumentFileType.JPG, DocumentFileType.PNG -> Icons.Filled.Image
                                            else -> Icons.Filled.Description
                                        },
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(34.dp)
                                    )
                                }
                                if (selectionMode && isSel) {
                                    Icon(
                                        Icons.Filled.CheckBox,
                                        null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.align(Alignment.TopEnd).padding(6.dp)
                                    )
                                }
                            }
                            Spacer(Modifier.height(8.dp))
                            Text(
                                doc.name,
                                style = MaterialTheme.typography.titleSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                "${doc.typeEnum.label} • ${DocumentStorageManager.formatBytes(doc.fileSizeBytes)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 112.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(displayedDocs, key = { it.id }) { doc ->
                    val isSel = doc.id in selectedIds
                    DocumentItemCard(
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
            title = { Text("Create Folder") },
            text = {
                OutlinedTextField(
                    value = newFolderName,
                    onValueChange = { newFolderName = it },
                    label = { Text("Folder name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(onClick = {
                    if (newFolderName.isNotBlank()) {
                        viewModel.createFolder(newFolderName)
                        newFolderName = ""
                        showNewFolderDialog = false
                    }
                }) { Text("Create") }
            },
            dismissButton = {
                TextButton(onClick = { showNewFolderDialog = false }) { Text("Cancel") }
            }
        )
    }

    renameDoc?.let { doc ->
        AlertDialog(
            onDismissRequest = { renameDoc = null },
            title = { Text("Rename File") },
            text = {
                OutlinedTextField(
                    value = renameInput,
                    onValueChange = { renameInput = it },
                    label = { Text("New name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(onClick = {
                    viewModel.renameDocument(doc.id, renameInput)
                    renameDoc = null
                }) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { renameDoc = null }) { Text("Cancel") }
            }
        )
    }

    moveDocIds?.let { ids ->
        AlertDialog(
            onDismissRequest = { moveDocIds = null },
            title = { Text("Move ${ids.size} Document(s)") },
            text = {
                Column {
                    TextButton(
                        onClick = {
                            ids.forEach { viewModel.moveDocument(it, null) }
                            moveDocIds = null
                            selectionMode = false
                            selectedIds.clear()
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("All Files (Root)") }
                    folders.forEach { folder ->
                        TextButton(
                            onClick = {
                                ids.forEach { viewModel.moveDocument(it, folder.id) }
                                moveDocIds = null
                                selectionMode = false
                                selectedIds.clear()
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) { Text(folder.name) }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { moveDocIds = null }) { Text("Close") }
            }
        )
    }
}
