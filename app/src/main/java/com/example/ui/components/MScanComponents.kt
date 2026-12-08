package com.example.ui.components

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import android.graphics.Paint
import android.graphics.Path as AndroidPath
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.SystemUpdateAlt
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import coil.compose.AsyncImage
import com.example.R
import com.example.core.database.DocumentEntity
import com.example.core.database.DocumentFileType
import com.example.core.database.FolderWithStats
import com.example.core.storage.DocumentStorageManager
import com.example.core.updater.ApkVerificationReport
import com.example.core.updater.ResolvedReleaseUpdate
import com.example.core.updater.UpdateUiState
import com.example.core.updater.VerificationCheckItem
import com.example.core.updater.VerificationStepStatus
import com.example.ui.SuccessEvent
import com.example.ui.theme.LocalMScanColors
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun MScanLogoPill(modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surface,
        shadowElevation = 2.dp
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Image(
                painter = painterResource(id = R.drawable.img_mscan_icon),
                contentDescription = "M-Scan Logo",
                modifier = Modifier
                    .size(24.dp)
                    .clip(RoundedCornerShape(6.dp))
            )
            Text(
                text = "M-Scan",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.ExtraBold),
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

/**
 * Signature orange folder-tab hero card inspired by the reference design.
 */
@Composable
fun OrangeFolderHeroCard(
    folders: List<FolderWithStats>,
    onFolderClick: (FolderWithStats) -> Unit,
    onCreateFolderClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val ext = LocalMScanColors.current
    val folderColor = ext.orangeHero

    Box(
        modifier = modifier
            .fillMaxWidth()
            .drawBehind {
                val w = size.width
                val h = size.height
                val tabWidth = w * 0.54f
                val tabHeight = 32.dp.toPx()
                val r = 24.dp.toPx()

                val path = Path().apply {
                    moveTo(0f, r)
                    quadraticTo(0f, 0f, r, 0f)
                    lineTo(tabWidth - r, 0f)
                    quadraticTo(tabWidth, 0f, tabWidth + 10.dp.toPx(), tabHeight * 0.65f)
                    quadraticTo(tabWidth + 18.dp.toPx(), tabHeight, tabWidth + 32.dp.toPx(), tabHeight)
                    lineTo(w - r, tabHeight)
                    quadraticTo(w, tabHeight, w, tabHeight + r)
                    lineTo(w, h - r)
                    quadraticTo(w, h, w - r, h)
                    lineTo(r, h)
                    quadraticTo(0f, h, 0f, h - r)
                    close()
                }
                drawPath(path = path, color = folderColor)
            }
            .padding(start = 18.dp, end = 18.dp, top = 12.dp, bottom = 18.dp)
    ) {
        Column {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Recent files & folders",
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = ext.onOrangeHero
                )
                TextButton(
                    onClick = onCreateFolderClick,
                    modifier = Modifier.testTag("home_add_folder_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.Add,
                        contentDescription = "New folder",
                        tint = ext.onOrangeHero,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text("Folder", color = ext.onOrangeHero, style = MaterialTheme.typography.labelMedium)
                }
            }

            Spacer(Modifier.height(10.dp))

            if (folders.isEmpty()) {
                Text(
                    text = "No folders yet. Tap + Folder to organize your scans.",
                    color = ext.onOrangeHero.copy(alpha = 0.9f),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(vertical = 8.dp)
                )
            } else {
                folders.take(3).forEachIndexed { idx, folder ->
                    if (idx > 0) Spacer(Modifier.height(10.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .clickable { onFolderClick(folder) }
                            .padding(vertical = 6.dp, horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(Color.White),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Folder,
                                contentDescription = folder.name,
                                tint = Color(0xFF202020),
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = folder.name,
                                style = MaterialTheme.typography.titleMedium,
                                color = ext.onOrangeHero,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${folder.documentCount} file(s)",
                                style = MaterialTheme.typography.bodySmall,
                                color = ext.onOrangeHero.copy(alpha = 0.85f)
                            )
                        }
                        Text(
                            text = DocumentStorageManager.formatBytes(folder.totalSizeBytes),
                            style = MaterialTheme.typography.labelLarge,
                            color = ext.onOrangeHero
                        )
                    }
                }
            }
        }
    }
}

enum class BottomNavTab(
    val route: String,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
) {
    HOME("home", "Home", Icons.Filled.Home, Icons.Outlined.Home),
    SEARCH("search", "Search", Icons.Filled.Search, Icons.Outlined.Search),
    SCAN("scanner", "Scan", Icons.Filled.Add, Icons.Filled.Add),
    FILES("files", "Files", Icons.Filled.Folder, Icons.Outlined.Folder),
    PROFILE("profile", "Profile", Icons.Filled.Person, Icons.Outlined.Person)
}

/**
 * Floating dark charcoal pill navigation bar with active circular highlight and
 * elevated orange circular center Scan button — strictly respecting navigation bar insets.
 */
@Composable
fun MScanFloatingBottomBar(
    currentRoute: String?,
    onTabSelected: (BottomNavTab) -> Unit,
    modifier: Modifier = Modifier
) {
    val ext = LocalMScanColors.current

    Box(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 20.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            modifier = Modifier
                .widthIn(max = 460.dp)
                .fillMaxWidth()
                .height(68.dp)
                .shadow(14.dp, CircleShape, clip = false),
            shape = CircleShape,
            color = ext.navPillBackground
        ) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                BottomNavTab.entries.forEach { tab ->
                    val isSelected = currentRoute == tab.route
                    if (tab == BottomNavTab.SCAN) {
                        Box(
                            modifier = Modifier
                                .size(54.dp)
                                .clip(CircleShape)
                                .background(ext.orangeHero)
                                .clickable { onTabSelected(tab) }
                                .testTag("nav_tab_scan"),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Add,
                                contentDescription = "Scan Document",
                                tint = Color.White,
                                modifier = Modifier.size(28.dp)
                            )
                        }
                    } else {
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .background(if (isSelected) ext.navPillActiveCircle else Color.Transparent)
                                .clickable { onTabSelected(tab) }
                                .testTag("nav_tab_${tab.route}"),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (isSelected) tab.selectedIcon else tab.unselectedIcon,
                                contentDescription = tab.label,
                                tint = if (isSelected) ext.navPillActiveIcon else ext.navPillInactiveIcon,
                                modifier = Modifier.size(23.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun DocumentItemCard(
    document: DocumentEntity,
    isSelected: Boolean = false,
    selectionMode: Boolean = false,
    onClick: () -> Unit,
    onFavoriteClick: () -> Unit,
    onRenameClick: () -> Unit,
    onShareClick: () -> Unit,
    onOcrClick: () -> Unit,
    onAiClick: () -> Unit,
    onMoveClick: () -> Unit,
    onDuplicateClick: () -> Unit,
    onDeleteClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val dateStr = remember(document.updatedAt) {
        SimpleDateFormat("MMM d, yyyy", Locale.getDefault()).format(Date(document.updatedAt))
    }

    Card(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .testTag("doc_card_${document.id}"),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (isSelected) {
                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
            } else {
                MaterialTheme.colorScheme.surface
            }
        ),
        border = BorderStroke(
            width = if (isSelected) 1.5.dp else 1.dp,
            color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Thumbnail / File Icon
            Box(
                modifier = Modifier
                    .size(54.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center
            ) {
                val thumbFile = document.thumbnailPath?.let { File(it) }?.takeIf { it.exists() }
                if (thumbFile != null) {
                    AsyncImage(
                        model = thumbFile,
                        contentDescription = document.name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Icon(
                        imageVector = when (document.typeEnum) {
                            DocumentFileType.PDF -> Icons.Filled.PictureAsPdf
                            DocumentFileType.JPG, DocumentFileType.PNG -> Icons.Filled.Image
                            else -> Icons.Filled.Description
                        },
                        contentDescription = document.typeEnum.label,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(26.dp)
                    )
                }
                if (selectionMode) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(3.dp)
                            .size(18.dp)
                            .clip(CircleShape)
                            .background(if (isSelected) MaterialTheme.colorScheme.primary else Color.Black.copy(alpha = 0.4f)),
                        contentAlignment = Alignment.Center
                    ) {
                        if (isSelected) {
                            Icon(Icons.Default.Check, null, tint = Color.White, modifier = Modifier.size(12.dp))
                        }
                    }
                }
            }

            Spacer(Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = document.name,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(3.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer
                    ) {
                        Text(
                            text = document.typeEnum.label,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                    Text(
                        text = "${DocumentStorageManager.formatBytes(document.fileSizeBytes)} • $dateStr",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (document.ocrText.isNotBlank()) {
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = "OCR indexed • ${document.pageCount}p",
                        style = MaterialTheme.typography.labelSmall,
                        color = LocalMScanColors.current.verifiedGreen
                    )
                }
            }

            IconButton(onClick = onFavoriteClick) {
                Icon(
                    imageVector = if (document.isFavorite) Icons.Filled.Star else Icons.Outlined.StarBorder,
                    contentDescription = "Favorite",
                    tint = if (document.isFavorite) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Box {
                IconButton(onClick = { menuExpanded = true }) {
                    Icon(
                        imageVector = Icons.Default.MoreVert,
                        contentDescription = "More actions",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                    DropdownMenuItem(
                        text = { Text("Extract OCR Text") },
                        onClick = { menuExpanded = false; onOcrClick() }
                    )
                    DropdownMenuItem(
                        text = { Text("AI Summary & Ask AI") },
                        onClick = { menuExpanded = false; onAiClick() }
                    )
                    DropdownMenuItem(
                        text = { Text("Rename") },
                        onClick = { menuExpanded = false; onRenameClick() }
                    )
                    DropdownMenuItem(
                        text = { Text("Move to Folder") },
                        onClick = { menuExpanded = false; onMoveClick() }
                    )
                    DropdownMenuItem(
                        text = { Text("Duplicate") },
                        onClick = { menuExpanded = false; onDuplicateClick() }
                    )
                    DropdownMenuItem(
                        text = { Text("Share") },
                        onClick = { menuExpanded = false; onShareClick() }
                    )
                    DropdownMenuItem(
                        text = { Text("Move to Trash", color = MaterialTheme.colorScheme.error) },
                        onClick = { menuExpanded = false; onDeleteClick() }
                    )
                }
            }
        }
    }
}

/**
 * Polished success modal matching the reference scalloped lime checkmark badge + dark pill Done button.
 */
@Composable
fun MScanSuccessDialog(
    event: SuccessEvent,
    onDismiss: () -> Unit,
    onOpenDocument: ((Long) -> Unit)? = null
) {
    val ext = LocalMScanColors.current
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(28.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 28.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // Scalloped lime badge
                Box(
                    modifier = Modifier.size(76.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val cx = size.width / 2f
                        val cy = size.height / 2f
                        val outerR = size.minDimension * 0.48f
                        val innerR = size.minDimension * 0.40f
                        val lobes = 10
                        val path = Path()
                        for (i in 0 until lobes * 2) {
                            val angle = (i * Math.PI / lobes).toFloat()
                            val r = if (i % 2 == 0) outerR else innerR
                            val x = cx + r * cos(angle)
                            val y = cy + r * sin(angle)
                            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                        }
                        path.close()
                        drawPath(path, color = ext.limeAccent)
                    }
                    Icon(
                        imageVector = Icons.Default.Check,
                        contentDescription = "Success",
                        tint = ext.onLimeAccent,
                        modifier = Modifier.size(34.dp)
                    )
                }

                Spacer(Modifier.height(18.dp))
                Text(
                    text = event.title,
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = event.message,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(22.dp))

                if (event.documentId != null && onOpenDocument != null) {
                    OutlinedButton(
                        onClick = {
                            onDismiss()
                            onOpenDocument(event.documentId)
                        },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                    ) {
                        Text("Open Document")
                    }
                    Spacer(Modifier.height(8.dp))
                }

                Button(
                    onClick = onDismiss,
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.onBackground,
                        contentColor = MaterialTheme.colorScheme.background
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("success_dialog_done_button")
                ) {
                    Text("Done", style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
}

/**
 * In-App GitHub Release Update Dialog featuring the exact 4-step pre-install verification checklist
 * requested by the user (File size, SHA-256 checksum, Package ID + version, Signing certificate match).
 */
@Composable
fun UpdateVerificationDialog(
    state: UpdateUiState,
    installedVersion: String,
    githubRepoDisplay: String,
    onCheckAgain: () -> Unit,
    onDownload: (ResolvedReleaseUpdate) -> Unit,
    onInstallApk: (File) -> Unit,
    onDismiss: () -> Unit
) {
    val ext = LocalMScanColors.current
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(28.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 8.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(22.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.img_mscan_icon),
                        contentDescription = "M-Scan",
                        modifier = Modifier
                            .size(42.dp)
                            .clip(RoundedCornerShape(12.dp))
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text("M-Scan Updater", style = MaterialTheme.typography.titleLarge)
                        Text(
                            text = githubRepoDisplay,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = "Close")
                    }
                }

                Spacer(Modifier.height(16.dp))

                when (state) {
                    is UpdateUiState.Idle, is UpdateUiState.Checking -> {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 20.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(26.dp), strokeWidth = 2.5.dp)
                            Spacer(Modifier.width(14.dp))
                            Text("Checking GitHub Releases…", style = MaterialTheme.typography.bodyLarge)
                        }
                    }

                    is UpdateUiState.UpToDate -> {
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = ext.limeSoftHeader,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(16.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    Icons.Filled.CheckCircle,
                                    contentDescription = null,
                                    tint = ext.verifiedGreen,
                                    modifier = Modifier.size(28.dp)
                                )
                                Spacer(Modifier.width(12.dp))
                                Column {
                                    Text(
                                        "You're up to date.",
                                        style = MaterialTheme.typography.titleMedium,
                                        color = MaterialTheme.colorScheme.onBackground
                                    )
                                    Text(
                                        "Installed version: v${state.installedVersion}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.height(16.dp))
                        Button(
                            onClick = onDismiss,
                            shape = CircleShape,
                            modifier = Modifier.fillMaxWidth().height(48.dp)
                        ) {
                            Text("Close")
                        }
                    }

                    is UpdateUiState.Error -> {
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = MaterialTheme.colorScheme.error.copy(alpha = 0.1f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Filled.Error, null, tint = MaterialTheme.colorScheme.error)
                                Spacer(Modifier.width(10.dp))
                                Text(
                                    text = state.message,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                        Spacer(Modifier.height(16.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedButton(
                                onClick = onDismiss,
                                shape = CircleShape,
                                modifier = Modifier.weight(1f).height(48.dp)
                            ) { Text("Later") }
                            Button(
                                onClick = onCheckAgain,
                                shape = CircleShape,
                                modifier = Modifier.weight(1f).height(48.dp)
                            ) { Text("Retry") }
                        }
                    }

                    is UpdateUiState.Available -> {
                        ReleaseMetadataCard(
                            installedVersion = state.installedVersion,
                            release = state.release
                        )
                        Spacer(Modifier.height(14.dp))
                        Text(
                            text = "Pre-install verification checks will run automatically after download:",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(8.dp))
                        VerificationChecklistRows(
                            items = listOf(
                                VerificationCheckItem("size", "File size verified", status = VerificationStepStatus.PENDING),
                                VerificationCheckItem("sha", "SHA-256 matches release checksum", status = VerificationStepStatus.PENDING),
                                VerificationCheckItem("pkg", "Package: com.meyastra.mscan ${state.release.tagName}", status = VerificationStepStatus.PENDING),
                                VerificationCheckItem("sig", "Signing certificate matches installed app", status = VerificationStepStatus.PENDING)
                            )
                        )
                        Spacer(Modifier.height(18.dp))
                        Button(
                            onClick = { onDownload(state.release) },
                            shape = CircleShape,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(52.dp)
                                .testTag("update_download_button")
                        ) {
                            Icon(Icons.Default.SystemUpdateAlt, null, modifier = Modifier.size(20.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Download Update (${DocumentStorageManager.formatBytes(state.release.apkAsset.size)})")
                        }
                        Spacer(Modifier.height(8.dp))
                        TextButton(
                            onClick = onDismiss,
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("Later") }
                    }

                    is UpdateUiState.Downloading -> {
                        ReleaseMetadataCard(state.installedVersion, state.release)
                        Spacer(Modifier.height(16.dp))
                        Text(
                            text = "Downloading ${state.release.apkAsset.name}… ${(state.progress * 100).toInt()}%",
                            style = MaterialTheme.typography.titleSmall
                        )
                        Spacer(Modifier.height(8.dp))
                        LinearProgressIndicator(
                            progress = { state.progress },
                            modifier = Modifier.fillMaxWidth().height(8.dp).clip(CircleShape)
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "${DocumentStorageManager.formatBytes(state.downloadedBytes)} / ${DocumentStorageManager.formatBytes(state.totalBytes)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    is UpdateUiState.Verifying -> {
                        ReleaseMetadataCard(state.installedVersion, state.release)
                        Spacer(Modifier.height(16.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(12.dp))
                            Text("Verifying APK integrity & signing key…", style = MaterialTheme.typography.titleSmall)
                        }
                    }

                    is UpdateUiState.ReadyToInstall -> {
                        ReleaseMetadataCard(state.installedVersion, state.release)
                        Spacer(Modifier.height(14.dp))
                        VerificationChecklistRows(items = state.report.allItems)
                        Spacer(Modifier.height(18.dp))
                        Button(
                            onClick = { onInstallApk(state.apkFile) },
                            shape = CircleShape,
                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(54.dp)
                                .testTag("update_install_button")
                        ) {
                            Icon(Icons.Default.SystemUpdateAlt, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text("Install update", style = MaterialTheme.typography.titleMedium)
                        }
                        Spacer(Modifier.height(6.dp))
                        TextButton(
                            onClick = onDismiss,
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("Later") }
                    }

                    is UpdateUiState.VerificationFailed -> {
                        ReleaseMetadataCard(state.installedVersion, state.release)
                        Spacer(Modifier.height(14.dp))
                        VerificationChecklistRows(items = state.report.allItems)
                        Spacer(Modifier.height(12.dp))
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.error.copy(alpha = 0.1f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = state.report.failureSummary ?: "Verification failed. Installation blocked for security.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                        Spacer(Modifier.height(14.dp))
                        OutlinedButton(
                            onClick = onDismiss,
                            shape = CircleShape,
                            modifier = Modifier.fillMaxWidth().height(48.dp)
                        ) { Text("Close") }
                    }
                }
            }
        }
    }
}

@Composable
private fun ReleaseMetadataCard(
    installedVersion: String,
    release: ResolvedReleaseUpdate
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = LocalMScanColors.current.cardSubtleSurface,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("Installed: v$installedVersion", style = MaterialTheme.typography.labelMedium)
                Text(
                    "Latest: ${release.tagName}",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            if (release.publishedAt.isNotBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(
                    "Released ${release.publishedAt} • ${DocumentStorageManager.formatBytes(release.apkAsset.size)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(Modifier.height(8.dp))
            Text(
                text = release.releaseNotes,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 5,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun VerificationChecklistRows(
    items: List<VerificationCheckItem>,
    modifier: Modifier = Modifier
) {
    val ext = LocalMScanColors.current
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        items.forEach { item ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                when (item.status) {
                    VerificationStepStatus.VERIFIED -> Icon(
                        imageVector = Icons.Outlined.CheckCircle,
                        contentDescription = "Verified",
                        tint = ext.verifiedGreen,
                        modifier = Modifier.size(22.dp)
                    )
                    VerificationStepStatus.FAILED -> Icon(
                        imageVector = Icons.Filled.Error,
                        contentDescription = "Failed",
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(22.dp)
                    )
                    VerificationStepStatus.CHECKING -> CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        strokeWidth = 2.dp
                    )
                    VerificationStepStatus.PENDING -> Icon(
                        imageVector = Icons.Outlined.CheckCircle,
                        contentDescription = "Pending",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f),
                        modifier = Modifier.size(22.dp)
                    )
                }
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = item.label,
                        style = MaterialTheme.typography.bodyMedium.copy(
                            fontWeight = if (item.status == VerificationStepStatus.VERIFIED) FontWeight.SemiBold else FontWeight.Normal
                        ),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    if (item.detail.isNotBlank()) {
                        Text(
                            text = item.detail,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (item.status == VerificationStepStatus.FAILED) {
                                MaterialTheme.colorScheme.error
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

/**
 * Interactive finger-drawn E-Signature pad outputting a crisp transparent PNG Bitmap.
 */
@Composable
fun SignaturePadDialog(
    onDismiss: () -> Unit,
    onSignatureSaved: (Bitmap) -> Unit
) {
    val strokes = remember { mutableStateListOf<List<Offset>>() }
    var currentStroke by remember { mutableStateOf<List<Offset>>(emptyList()) }
    var canvasWidthPx by remember { mutableStateOf(600f) }
    var canvasHeightPx by remember { mutableStateOf(280f) }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surface
        ) {
            Column(modifier = Modifier.padding(20.dp)) {
                Text("Draw E-Signature", style = MaterialTheme.typography.titleLarge)
                Spacer(Modifier.height(4.dp))
                Text(
                    "Sign inside the box below. It will be placed cleanly onto your PDF.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(14.dp))

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(190.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color.White)
                        .border(1.5.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(16.dp))
                        .pointerInput(Unit) {
                            detectDragGestures(
                                onDragStart = { offset ->
                                    currentStroke = listOf(offset)
                                },
                                onDrag = { change, _ ->
                                    change.consume()
                                    currentStroke = currentStroke + change.position
                                },
                                onDragEnd = {
                                    if (currentStroke.isNotEmpty()) {
                                        strokes.add(currentStroke)
                                        currentStroke = emptyList()
                                    }
                                }
                            )
                        }
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        canvasWidthPx = size.width
                        canvasHeightPx = size.height
                        val allStrokes = strokes + listOf(currentStroke)
                        allStrokes.forEach { pts ->
                            if (pts.size > 1) {
                                val path = Path().apply {
                                    moveTo(pts.first().x, pts.first().y)
                                    pts.drop(1).forEach { lineTo(it.x, it.y) }
                                }
                                drawPath(
                                    path = path,
                                    color = Color(0xFF141414),
                                    style = Stroke(width = 6f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                                )
                            }
                        }
                    }
                }

                Spacer(Modifier.height(14.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = { strokes.clear(); currentStroke = emptyList() },
                        modifier = Modifier.weight(1f)
                    ) { Text("Clear") }

                    Button(
                        onClick = {
                            val bmp = Bitmap.createBitmap(
                                canvasWidthPx.toInt().coerceAtLeast(320),
                                canvasHeightPx.toInt().coerceAtLeast(160),
                                Bitmap.Config.ARGB_8888
                            )
                            val canvas = Canvas(bmp)
                            canvas.drawColor(AndroidColor.TRANSPARENT)
                            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                                color = AndroidColor.parseColor("#141414")
                                style = Paint.Style.STROKE
                                strokeWidth = 7f
                                strokeCap = Paint.Cap.ROUND
                                strokeJoin = Paint.Join.ROUND
                            }
                            strokes.forEach { pts ->
                                if (pts.size > 1) {
                                    val path = AndroidPath().apply {
                                        moveTo(pts.first().x, pts.first().y)
                                        pts.drop(1).forEach { lineTo(it.x, it.y) }
                                    }
                                    canvas.drawPath(path, paint)
                                }
                            }
                            onSignatureSaved(bmp)
                        },
                        enabled = strokes.isNotEmpty(),
                        modifier = Modifier.weight(1f)
                    ) { Text("Use Signature") }
                }
            }
        }
    }
}
