package com.example.ui.files

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.example.core.database.DocumentEntity
import com.example.core.database.FolderWithStats
import com.example.ui.components.GlassSurface
import com.example.ui.components.MScanIcons
import com.example.ui.theme.LibraryType
import com.example.ui.theme.LocalLibraryColors
import com.example.ui.theme.MScanRadii

@Composable
internal fun NewFolderDialog(
    folderName: String,
    onFolderNameChange: (String) -> Unit,
    onDismiss: () -> Unit,
    onCreate: () -> Unit
) {
    val lib = LocalLibraryColors.current
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = MScanRadii.LibraryCardShape,
        containerColor = lib.pop,
        title = { Text("New folder", style = LibraryType.name, color = lib.ink) },
        text = {
            OutlinedTextField(
                value = folderName,
                onValueChange = onFolderNameChange,
                label = { Text("Folder name") },
                singleLine = true,
                shape = MScanRadii.LibraryThumbShape,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("new_folder_input")
            )
        },
        confirmButton = {
            Button(
                onClick = onCreate,
                enabled = folderName.isNotBlank(),
                shape = MScanRadii.PillShape,
                colors = ButtonDefaults.buttonColors(containerColor = lib.acc)
            ) {
                Text("Create")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel", color = lib.sub) }
        }
    )
}

@Composable
internal fun RenameDocumentDialog(
    value: String,
    onValueChange: (String) -> Unit,
    onDismiss: () -> Unit,
    onSave: () -> Unit
) {
    val lib = LocalLibraryColors.current
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = MScanRadii.LibraryCardShape,
        containerColor = lib.pop,
        title = { Text("Rename file", style = LibraryType.name, color = lib.ink) },
        text = {
            OutlinedTextField(
                value = value,
                onValueChange = onValueChange,
                label = { Text("File name") },
                singleLine = true,
                shape = MScanRadii.LibraryThumbShape,
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            Button(
                onClick = onSave,
                enabled = value.isNotBlank(),
                shape = MScanRadii.PillShape,
                colors = ButtonDefaults.buttonColors(containerColor = lib.acc)
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel", color = lib.sub) }
        }
    )
}

@Composable
internal fun MoveToFolderDialog(
    folders: List<FolderWithStats>,
    onSelectFolder: (Long?) -> Unit,
    onDismiss: () -> Unit
) {
    val lib = LocalLibraryColors.current
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = MScanRadii.LibraryCardShape,
        containerColor = lib.pop,
        title = { Text("Move to folder", style = LibraryType.name, color = lib.ink) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FolderPickerRow(
                    title = "All documents (Unfiled)",
                    count = null,
                    selected = false,
                    onClick = { onSelectFolder(null) }
                )
                folders.forEach { folder ->
                    FolderPickerRow(
                        title = folder.name,
                        count = folder.documentCount,
                        selected = false,
                        onClick = { onSelectFolder(folder.id) }
                    )
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel", color = lib.sub) }
        }
    )
}

@Composable
internal fun FolderBrowseDialog(
    folders: List<FolderWithStats>,
    selectedFolderId: Long?,
    trashCount: Int,
    showingTrash: Boolean,
    onSelectAll: () -> Unit,
    onSelectFolder: (Long) -> Unit,
    onSelectTrash: () -> Unit,
    onCreateNewFolder: () -> Unit,
    onDismiss: () -> Unit
) {
    val lib = LocalLibraryColors.current
    Dialog(onDismissRequest = onDismiss) {
        GlassSurface(
            shape = MScanRadii.LibraryCardShape,
            strong = true,
            fillColor = lib.pop,
            borderColor = lib.line,
            shadowElevation = 20.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Folders & Trash", style = LibraryType.name, color = lib.ink)
                    IconButton(onClick = onDismiss, modifier = Modifier.size(48.dp)) {
                        Icon(MScanIcons.Close, contentDescription = "Close", tint = lib.sub)
                    }
                }

                FolderPickerRow(
                    title = "My Library (All files)",
                    count = null,
                    selected = selectedFolderId == null && !showingTrash,
                    onClick = { onSelectAll(); onDismiss() }
                )

                folders.forEach { folder ->
                    FolderPickerRow(
                        title = folder.name,
                        count = folder.documentCount,
                        selected = selectedFolderId == folder.id && !showingTrash,
                        onClick = { onSelectFolder(folder.id); onDismiss() }
                    )
                }

                HorizontalDivider(color = lib.line)

                FolderPickerRow(
                    title = "Trash",
                    count = trashCount,
                    selected = showingTrash,
                    isTrash = true,
                    onClick = { onSelectTrash(); onDismiss() }
                )

                Spacer(Modifier.height(4.dp))
                Button(
                    onClick = { onDismiss(); onCreateNewFolder() },
                    shape = MScanRadii.PillShape,
                    colors = ButtonDefaults.buttonColors(containerColor = lib.acc),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                ) {
                    Icon(MScanIcons.FolderPlus, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Create folder")
                }
            }
        }
    }
}

@Composable
private fun FolderPickerRow(
    title: String,
    count: Int?,
    selected: Boolean,
    isTrash: Boolean = false,
    onClick: () -> Unit
) {
    val lib = LocalLibraryColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .clip(MScanRadii.LibraryThumbShape)
            .background(if (selected) lib.accT else lib.bg2)
            .border(
                width = 1.dp,
                color = if (selected) lib.acc else lib.line,
                shape = MScanRadii.LibraryThumbShape
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.weight(1f)
        ) {
            Icon(
                imageVector = if (isTrash) MScanIcons.Trash else MScanIcons.Library,
                contentDescription = null,
                tint = if (selected) lib.acc else lib.sub,
                modifier = Modifier.size(18.dp)
            )
            Spacer(Modifier.width(10.dp))
            Text(
                text = title,
                style = LibraryType.menuItem,
                color = if (selected) lib.accD else lib.ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (count != null) {
            Text(
                text = "$count",
                style = LibraryType.tag,
                color = if (selected) lib.accD else lib.sub
            )
        }
    }
}

@Composable
internal fun TrashDocumentRow(
    document: DocumentEntity,
    onRestore: () -> Unit,
    onDeleteForever: () -> Unit,
    modifier: Modifier = Modifier
) {
    val lib = LocalLibraryColors.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(MScanRadii.LibraryCardShape)
            .background(lib.card)
            .border(1.dp, lib.line, MScanRadii.LibraryCardShape)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = MScanIcons.Trash,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.error,
            modifier = Modifier.size(20.dp)
        )
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = document.name,
                style = LibraryType.name,
                color = lib.ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = document.typeEnum.label,
                style = LibraryType.subtitle,
                color = lib.sub
            )
        }
        TextButton(onClick = onRestore) {
            Text("Restore", color = lib.acc)
        }
        TextButton(onClick = onDeleteForever) {
            Text("Delete", color = MaterialTheme.colorScheme.error)
        }
    }
}
